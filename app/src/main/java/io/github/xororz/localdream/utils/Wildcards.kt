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
 * - `\{` and `\}` stay literal braces (the backslash is dropped).
 *
 * Resolution happens on the app side when a job is queued / an image starts,
 * so the history and the PNG metadata get the final prompt.
 */
object Wildcards {
    private val weightPrefix = Regex("""^\s*(\d+(?:\.\d+)?)::""")

    fun hasWildcards(text: String): Boolean = resolve(text, Random(0)) != text

    /**
     * The longest prompt the wildcards can produce: every group takes its
     * longest option (by length once resolved). Used for the token counter,
     * which would otherwise count every option of every group.
     */
    fun longest(text: String): String = resolveWith(text) { options ->
        options.map { stripWeight(it) }.maxByOrNull { longest(it).length } ?: ""
    }

    fun resolve(text: String, random: Random = Random.Default): String =
        resolveWith(text) { options -> pick(options, random) }

    private fun resolveWith(text: String, choose: (List<String>) -> String): String {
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
                    val options = if (end > 0) splitTopLevel(text.substring(i + 1, end)) else null
                    if (end < 0 || options == null || options.size < 2) {
                        // Not a wildcard: keep the brace and carry on inside it.
                        out.append(c)
                        i++
                    } else {
                        out.append(resolveWith(choose(options), choose))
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

    private fun pick(options: List<String>, random: Random): String {
        val weighted = options.map { option ->
            val m = weightPrefix.find(option)
            if (m != null) {
                (m.groupValues[1].toDoubleOrNull() ?: 1.0) to option.substring(m.range.last + 1)
            } else {
                1.0 to option
            }
        }
        val total = weighted.sumOf { it.first }
        if (total <= 0.0) return weighted.first().second
        var r = random.nextDouble() * total
        for ((w, option) in weighted) {
            r -= w
            if (r < 0) return option
        }
        return weighted.last().second
    }
}
