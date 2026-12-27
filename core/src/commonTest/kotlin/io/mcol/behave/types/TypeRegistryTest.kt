package io.mcol.behave.types

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class TypeRegistryTest {
    // region expression compilation -----------------------------------------

    @Test
    fun `compiles expression with no placeholders to literal regex`() {
        val compiled = TypeRegistry().compile("I have words")
        assertNotNull(compiled.regex.matchEntire("I have words"))
        assertNull(compiled.regex.matchEntire("I have cats"))
    }

    @Test
    fun `compiles int placeholder`() {
        val compiled = TypeRegistry().compile("I have {int} words")
        val match = compiled.regex.matchEntire("I have 5 words")
        assertNotNull(match)
        assertEquals(5, compiled.convert(match!!)[0])
    }

    @Test
    fun `double placeholder follows the Cucumber float spellings`() {
        val compiled = TypeRegistry().compile("amount {double}")
        for ((text, value) in listOf(".5" to 0.5, "+1.5" to 1.5, "-2.5E-1" to -0.25, "1e3" to 1000.0, "5." to 5.0, "7" to 7.0)) {
            val match = compiled.regex.matchEntire("amount $text")
            assertNotNull(match, "amount $text")
            assertEquals(value, compiled.convert(match!!)[0])
        }
        for (text in listOf("1e", ".", "+", "1.5.2", "1,5", "NaN", "5d")) {
            assertNull(compiled.regex.matchEntire("amount $text"), "amount $text")
        }
    }

    @Test
    fun `converters follow the placeholders left to right whatever their pattern lengths`() {
        val compiled = TypeRegistry().compile("count {int} ratio {double} enabled {boolean} big {long} label {word}")
        val match = compiled.regex.matchEntire("count 1 ratio 1.5 enabled true big 10000000000 label alpha")
        assertNotNull(match)
        assertEquals(listOf<Any>(1, 1.5, true, 10000000000L, "alpha"), compiled.convert(match!!))
    }

    @Test
    fun `int placeholder takes no plus sign and no fraction`() {
        val compiled = TypeRegistry().compile("n is {int}")
        assertNull(compiled.regex.matchEntire("n is +5"))
        assertNull(compiled.regex.matchEntire("n is 1.5"))
        assertNotNull(compiled.regex.matchEntire("n is -5"))
    }

    @Test
    fun `compiles int placeholder with negative value`() {
        val compiled = TypeRegistry().compile("offset is {int}")
        val match = compiled.regex.matchEntire("offset is -3")
        assertNotNull(match)
        assertEquals(-3, compiled.convert(match!!)[0])
    }

    @Test
    fun `compiles long placeholder`() {
        val compiled = TypeRegistry().compile("id is {long}")
        val match = compiled.regex.matchEntire("id is 9999999999")
        assertNotNull(match)
        assertEquals(9999999999L, compiled.convert(match!!)[0])
    }

    @Test
    fun `compiles float placeholder`() {
        val compiled = TypeRegistry().compile("ratio is {float}")
        val match = compiled.regex.matchEntire("ratio is 3.14")
        assertNotNull(match)
        assertEquals(3.14f, compiled.convert(match!!)[0])
    }

    @Test
    fun `compiles string placeholder and strips quotes`() {
        val compiled = TypeRegistry().compile("language is {string}")
        val match = compiled.regex.matchEntire("""language is "German"""")
        assertNotNull(match)
        assertEquals("German", compiled.convert(match!!)[0])
    }

    @Test
    fun `compiles word placeholder`() {
        val compiled = TypeRegistry().compile("status is {word}")
        val match = compiled.regex.matchEntire("status is active")
        assertNotNull(match)
        assertEquals("active", compiled.convert(match!!)[0])
    }

    @Test
    fun `compiles multiple placeholders`() {
        val compiled = TypeRegistry().compile("have {int} words and {string} lang")
        val match = compiled.regex.matchEntire("""have 5 words and "en" lang""")
        assertNotNull(match)
        val values = compiled.convert(match!!)
        assertEquals(5, values[0])
        assertEquals("en", values[1])
    }

    @Test
    fun `compiles string before int — converters follow text order not definition order`() {
        val compiled = TypeRegistry().compile("the collection {string} has {int} words")
        val match = compiled.regex.matchEntire("""the collection "Animals" has 2 words""")
        assertNotNull(match)
        val values = compiled.convert(match!!)
        assertEquals("Animals", values[0])
        assertEquals(2, values[1])
    }

    @Test
    fun `compiles string before double — converters follow text order`() {
        val compiled = TypeRegistry().compile("item {string} costs {double}")
        val match = compiled.regex.matchEntire("""item "Apple" costs 1.99""")
        assertNotNull(match)
        val values = compiled.convert(match!!)
        assertEquals("Apple", values[0])
        assertEquals(1.99, values[1])
    }

    @Test
    fun `compiles word between two ints — converters follow text order`() {
        val compiled = TypeRegistry().compile("{int} {word} items cost {int} dollars")
        val match = compiled.regex.matchEntire("3 fancy items cost 15 dollars")
        assertNotNull(match)
        val values = compiled.convert(match!!)
        assertEquals(3, values[0])
        assertEquals("fancy", values[1])
        assertEquals(15, values[2])
    }

    @Test
    fun `raw regex capture groups return String`() {
        val compiled = TypeRegistry().compile("""have (\d+) words""")
        val match = compiled.regex.matchEntire("have 5 words")
        assertNotNull(match)
        assertEquals("5", compiled.convert(match!!)[0])
    }

    // endregion

    @Test
    fun `compiles the anonymous placeholder to a quoted string or a bare word and strips the quotes`() {
        val compiled = TypeRegistry().compile("user type {}")

        val quoted = compiled.regex.matchEntire("user type \"a b\"")
        assertNotNull(quoted)
        assertEquals(listOf<Any>("a b"), compiled.convert(quoted))

        val bare = compiled.regex.matchEntire("user type a")
        assertNotNull(bare)
        assertEquals(listOf<Any>("a"), compiled.convert(bare))

        assertNull(compiled.regex.matchEntire("user type a b"), "two bare words are not one value")
    }
}
