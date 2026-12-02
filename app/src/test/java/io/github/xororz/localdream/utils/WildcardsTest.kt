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
}
