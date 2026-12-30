/**
 * ## Example 32: Quoted and bare values
 *
 * Quotes in the feature decide what the generated expression accepts:
 *
 * | Written in the feature       | Expression | Accepts                               |
 * |------------------------------|------------|---------------------------------------|
 * | always `"value"` or `"<x>"`  | `{string}` | any text between quotes, with spaces  |
 * | always bare `<x>`            | `{word}`   | one word                              |
 * | quoted here and bare there   | `{}`       | either one; the quotes are stripped   |
 *
 * `the shelter has ...` is written both ways, so it is one function matched by `{}`.
 * A bare value with a space matches nothing: write `"<sign>"`, not `<sign>`.
 */
package io.mcol.behave.examples.ex32_quoting

import io.mcol.behave.annotations.BehaveFeature
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@BehaveFeature("features/32_quoting.feature")
class QuotingSteps : QuotingStepsSpec {

    val animals = mutableListOf<String>()
    private val kennels = mutableMapOf<String, String>()

    // `the shelter has {}`
    override suspend fun theShelterHas(string: String) {
        animals += string
    }

    // `I adopt {string}`
    override suspend fun iAdopt(string: String) {
        assertTrue(animals.remove(string), "$string is not in the shelter")
    }

    override suspend fun theShelterIsEmpty() {
        assertTrue(animals.isEmpty())
    }

    // `I put {word} in kennel {word}`: named after the outline's variables
    override suspend fun iPutInKennel(name: String, kennel: String) {
        kennels[kennel] = name
    }

    // `the sign on kennel {word} says {string}`: the sign has spaces, so the feature quotes it
    override suspend fun theSignOnKennelSays(kennel: String, sign: String) {
        assertEquals(kennels[kennel], sign.substringBefore(","))
    }
}
