/**
 * ## Example 31: Number formats in outline columns
 *
 * An Examples column is typed by the same rule the runtime matcher uses, so a typed parameter
 * always arrives as the Kotlin type its signature promises:
 *
 * | Column values                          | Placeholder | Kotlin type |
 * |----------------------------------------|-------------|-------------|
 * | `.5`, `+1.5`, `-2.5E-1`, `1e3`         | `{double}`  | `Double`    |
 * | `+5`, `+7` (no Cucumber `{int}`)       | `{double}`  | `Double`    |
 * | `NaN`, `Infinity`, `5d`                | `{word}`    | `String`    |
 *
 * A decimal comma (`1,5`) is plain text.
 */
package io.mcol.behave.examples.ex31_number_formats

import io.mcol.behave.annotations.BehaveFeature
import kotlin.test.assertEquals

@BehaveFeature("features/31_number_formats.feature")
class NumberFormatsSteps : NumberFormatsStepsSpec {

    private var amount = 0.0
    private var label = ""
    private var note = ""

    override suspend fun iReadTheAmount(amount: Double) {
        this.amount = amount
    }

    override suspend fun theAmountIs(expected: Double) = assertEquals(expected, amount)

    override suspend fun iReadTheSignedAmount(signed: Double) {
        amount = signed
    }

    override suspend fun theSignedAmountIs(expected: Double) = assertEquals(expected, amount)

    override suspend fun iReadTheLabel(label: String) {
        this.label = label
    }

    override suspend fun theLabelIs(label: String) = assertEquals(label, this.label)

    override suspend fun iReadTheNote15() {
        note = "1,5"
    }

    override suspend fun theNoteIs(string: String) = assertEquals(string, note)
}
