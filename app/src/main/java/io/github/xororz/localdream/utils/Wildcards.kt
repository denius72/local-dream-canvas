package io.github.xororz.localdream.utils

import kotlin.random.Random

/**
 * Prompt wildcards (fork; Settings → Local Dream Modifiers): `{a|b|c}` picks
 * one option per generated image, the same syntax as Dynamic Prompts.
 *
 * - Only a group with a top-level `|` is a wildcard; `{word}` and unbalanced
 *   braces stay plain text, as they always were.
 * - Options may be empty (`{|hat}` = maybe a hat) and groups may nest
 *   (`{a|{b|c}}`; the chosen option is resolved again).
 * - `{2::a|b}`: a numeric prefix with `::` weights an option (default 1).
 * - `{2$$a|b|c}` draws two different options, `{1-3$$a|b|c}` one to three,
 *   `{2-$$a|b|c}` two up to all of them. They are joined with ", ", or with
 *   the text between a second `$$`: `{2$$ and $$a|b|c}`.
 * - `\{` and `\}` stay literal braces (the backslash is dropped).
 *
 * Resolution happens on the app side when a job is queued / an image starts,
 * so the history and the PNG metadata get the final prompt.
 */
object Wildcards {
    private val weightPrefix = Regex("""^\s*(\d+(?:\.\d+)?)::""")

    // "2$$", "1-3$$", "2-$$" (no maximum), "-3$$" (from one).
    private val countPrefix = Regex("""^\s*(\d*)\s*(-?)\s*(\d*)\s*\$\$""")

    private class Group(val options: List<String>, val min: Int, val max: Int, val separator: String)

    fun hasWildcards(text: String): Boolean = resolve(text, Random(0)) != text

    /**
     * The longest prompt the wildcards can produce: every group takes its
     * longest options (by length once resolved). Used for the token counter,
     * which would otherwise count every option of every group.
     */
    fun longest(text: String): String = resolveWith(text) { group ->
        group.options.map { stripWeight(it) }
            .sortedByDescending { longest(it).length }
            .take(group.max.coerceIn(0, group.options.size))
    }

    fun resolve(text: String, random: Random = Random.Default): String =
        resolveWith(text) { group -> pick(group, random) }

    private fun resolveWith(text: String, choose: (Group) -> List<String>): String {
        val out = StringBuilder()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '\\' && i + 1 < text.length && (text[i + 1] == '{' || text[i + 1] == '}') -> {
                    out.append(text[i + 1])
                    i += 2
                }

                c == '{' -> {
                    val end = matchingBrace(text, i)
                    val group = if (end > 0) parseGroup(text.substring(i + 1, end)) else null
                    if (group == null) {
                        // Not a wildcard: keep the brace and carry on inside it.
                        out.append(c)
                        i++
                    } else {
                        choose(group).joinTo(out, group.separator) { resolveWith(it, choose) }
                        i = end + 1
                    }
                }

                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return out.toString()
    }

    // The group inside a pair of braces; null when it is plain text.
    private fun parseGroup(body: String): Group? {
        val m = countPrefix.find(body)
        if (m != null) {
            val (from, dash, to) = m.destructured
            // A bare "$$", or "2 3$$" without the dash, is not a count.
            if ((from.isNotEmpty() || dash.isNotEmpty()) && (dash.isNotEmpty() || to.isEmpty())) {
                var rest = body.substring(m.range.last + 1)
                var separator = ", "
                // A second "$$" before the first option ends a custom separator.
                val sep = indexOfTopLevel(rest, "$$")
                val bar = indexOfTopLevel(rest, "|")
                if (sep >= 0 && (bar < 0 || sep < bar)) {
                    separator = rest.substring(0, sep)
                    rest = rest.substring(sep + 2)
                }
                val options = splitTopLevel(rest)
                val min = from.toIntOrNull() ?: 1
                val max = if (dash.isEmpty()) min else to.toIntOrNull() ?: options.size
                return Group(options, min, max, separator)
            }
        }
        val options = splitTopLevel(body)
        return if (options.size < 2) null else Group(options, 1, 1, "")
    }

    // First [token] outside nested groups and escapes; -1 when there is none.
    private fun indexOfTopLevel(text: String, token: String): Int {
        var depth = 0
        var i = 0
        while (i < text.length) {
            when {
                text[i] == '\\' -> i++
                text[i] == '{' -> depth++
                text[i] == '}' -> depth--
                depth == 0 && text.startsWith(token, i) -> return i
            }
            i++
        }
        return -1
    }

    // Index of the brace closing the one at [open], honouring nesting and
    // escapes; -1 when unbalanced.
    private fun matchingBrace(text: String, open: Int): Int {
        var depth = 0
        var i = open
        while (i < text.length) {
            when (text[i]) {
                '\\' -> i++
                '{' -> depth++
                '}' -> if (--depth == 0) return i
            }
            i++
        }
        return -1
    }

    // Splits a group body on the `|` that are not inside a nested group.
    private fun splitTopLevel(body: String): List<String> {
        val parts = mutableListOf<String>()
        var depth = 0
        var start = 0
        var i = 0
        while (i < body.length) {
            when (body[i]) {
                '\\' -> i++
                '{' -> depth++
                '}' -> depth--
                '|' -> if (depth == 0) {
                    parts += body.substring(start, i)
                    start = i + 1
                }
            }
            i++
        }
        parts += body.substring(start)
        return parts
    }

    private fun stripWeight(option: String): String =
        weightPrefix.find(option)?.let { option.substring(it.range.last + 1) } ?: option

    // Draws without repeating: every drawn option leaves the pool.
    private fun pick(group: Group, random: Random): List<String> {
        val pool = group.options.mapTo(mutableListOf()) { option ->
            val m = weightPrefix.find(option)
            if (m != null) {
                (m.groupValues[1].toDoubleOrNull() ?: 1.0) to option.substring(m.range.last + 1)
            } else {
                1.0 to option
            }
        }
        val max = group.max.coerceIn(0, pool.size)
        val min = group.min.coerceIn(0, max)
        val count = if (min == max) max else min + random.nextInt(max - min + 1)
        return List(count) { pool.removeAt(drawIndex(pool, random)).second }
    }

    private fun drawIndex(pool: List<Pair<Double, String>>, random: Random): Int {
        val total = pool.sumOf { it.first }
        if (total <= 0.0) return 0
        var r = random.nextDouble() * total
        pool.forEachIndexed { i, (weight, _) ->
            r -= weight
            if (r < 0) return i
        }
        return pool.lastIndex
    }
}
