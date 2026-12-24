package io.github.xororz.localdream.utils

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WildcardsTest {
    private fun many(text: String, n: Int = 400): Set<String> {
        val r = Random(42)
        return (0 until n).map { Wildcards.resolve(text, r) }.toSet()
    }

    @Test
    fun picksOneOptionPerResolve() {
        assertEquals(setOf("red hair", "blond hair", "black hair"), many("{red|blond|black} hair"))
    }

    @Test
    fun plainBracesAndUnbalancedStayText() {
        assertEquals("{masterpiece}, best", Wildcards.resolve("{masterpiece}, best"))
        assertEquals("a {b", Wildcards.resolve("a {b"))
        assertEquals("a } b", Wildcards.resolve("a } b"))
        assertFalse(Wildcards.hasWildcards("(cat:1.2), {solo}"))
        assertTrue(Wildcards.hasWildcards("{cat|dog}"))
    }

    @Test
    fun emptyOptionNestingAndEscapes() {
        assertEquals(setOf("girl, ", "girl, hat"), many("girl, {|hat}"))
        assertEquals(setOf("a", "b", "c"), many("{a|{b|c}}"))
        assertEquals("{a|b}", Wildcards.resolve("""\{a|b\}"""))
    }

    @Test
    fun weightsSkewTheChoice() {
        val r = Random(7)
        val picks = (0 until 2000).map { Wildcards.resolve("{9::a|1::b}", r) }
        val a = picks.count { it == "a" }
        assertTrue("a=$a", a in 1650..1950)
        assertEquals(setOf("a", "b"), picks.toSet())
    }

    @Test
    fun longestTakesTheLongestOptionOfEachGroup() {
        val options = (1..50).joinToString("|") { "option$it" }
        assertEquals("1girl, option10, very long hat", Wildcards.longest("1girl, {$options}, {|3::very long hat|cap}"))
        assertEquals("plain {text}", Wildcards.longest("plain {text}"))
        assertEquals("ccc", Wildcards.longest("{a|{bb|ccc}}"))
    }

    @Test
    fun keepsPromptWeightSyntaxIntact() {
        assertEquals("(red dress:1.3), [blurry]", Wildcards.resolve("(red dress:1.3), [blurry]"))
    }

    @Test
    fun countPicksDifferentOptions() {
        assertEquals(setOf("a, b", "a, c", "b, a", "b, c", "c, a", "c, b"), many("{2\$\$a|b|c}"))
        assertEquals(setOf("a and b", "b and a"), many("{2\$\$ and \$\$a|b}"))
        // More than there are: all of them, once each.
        assertEquals(setOf("a, b", "b, a"), many("{5\$\$a|b}"))
    }

    @Test
    fun countRanges() {
        fun sizes(text: String) = many(text).map { it.split(", ").size }.toSet()
        assertEquals(setOf(1, 2, 3), sizes("{1-3\$\$a|b|c|d}"))
        assertEquals(setOf(2, 3, 4), sizes("{2-\$\$a|b|c|d}"))
        assertEquals(setOf(1, 2), sizes("{-2\$\$a|b|c|d}"))
        assertTrue("" in many("{0-1\$\$a|b}"))
    }

    @Test
    fun countWithWeightsAndNesting() {
        assertEquals(setOf("a, b", "b, a"), many("{2\$\$1::a|1::b|0::c}"))
        assertEquals(setOf("x+a", "x+b", "a+x", "b+x"), many("{2\$\$+\$\${a|b}|x}"))
        // A "$$" after the first option belongs to that option.
        assertEquals(setOf("a, b\$\$c", "b\$\$c, a"), many("{2\$\$a|b\$\$c}"))
    }

    @Test
    fun dollarsWithoutACountStayText() {
        assertEquals("{\$\$}", Wildcards.resolve("{\$\$}"))
        assertEquals("{cost \$\$5}", Wildcards.resolve("{cost \$\$5}"))
    }

    @Test
    fun longestTakesTheLongestOptionsOfACount() {
        assertEquals("cccc, bbb", Wildcards.longest("{1-2\$\$a|bbb|cccc}"))
        assertEquals("ccc, bb, a", Wildcards.longest("{2-\$\$a|bb|ccc}"))
    }
}
