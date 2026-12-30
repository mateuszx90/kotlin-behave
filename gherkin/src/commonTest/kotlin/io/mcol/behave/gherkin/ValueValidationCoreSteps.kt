package io.mcol.behave.gherkin

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration

class ValueValidationCoreSteps : ValueValidationCoreStepsSpec {

    private var enumName: String = ""
    private var enumConstants: List<String> = emptyList()
    private var testValue: String = ""
    private var validationError: String? = null
    private var resolvedEnumValue: String? = null
    private var durationValue: Duration? = null
    private var intValue: Int? = null
    private var longValue: Long? = null
    private var validationSucceeded: Boolean = false

    override suspend fun enumWithConstants(name: String, vararg constants: String) {
        enumName = name
        enumConstants = constants.toList()
        validationError = null
        validationSucceeded = false
    }

    override suspend fun whenIValidateAsEnum(value: String) {
        testValue = value
        validationError = ValueValidation.enumProblem(value, enumName, enumConstants)
        validationSucceeded = validationError == null

        if (validationSucceeded) {
            resolvedEnumValue = enumConstants.first { it.equals(value, ignoreCase = true) }
        }
    }

    override suspend fun validationSucceeds() {
        assertTrue(validationSucceeded, "Expected validation to succeed but got error: $validationError")
    }

    override suspend fun resolvedValueIs(expected: String) {
        assertEquals(expected, resolvedEnumValue)
    }

    override suspend fun validationFails() {
        assertFalse(validationSucceeded, "Expected validation to fail but it succeeded")
        assertTrue(validationError != null, "Expected error message but got none")
    }

    override suspend fun errorContains(text: String) {
        assertTrue(validationError?.contains(text) == true, "Error '$validationError' should contain '$text'")
    }

    override suspend fun durationValue(value: String) {
        testValue = value
        validationError = null
        validationSucceeded = false
    }

    override suspend fun whenIValidateAsDuration() {
        validationError = ValueValidation.durationProblem(testValue)
        validationSucceeded = validationError == null

        if (validationSucceeded) {
            durationValue = Duration.parse(testValue)
        }
    }

    override suspend fun durationIsMilliseconds(expectedMs: Long) {
        val actualMs = durationValue?.inWholeMilliseconds ?: 0
        assertEquals(expectedMs, actualMs)
    }

    override suspend fun integerValue(value: String) {
        testValue = value
        validationError = null
        validationSucceeded = false
    }

    override suspend fun whenIValidateAsIntType() {
        validationError = ValueValidation.numericRangeProblem(testValue, "Int")
        validationSucceeded = validationError == null

        if (validationSucceeded) {
            intValue = testValue.toInt()
        }
    }

    override suspend fun valueEqualsInt(expected: Int) {
        assertEquals(expected, intValue)
    }

    override suspend fun longValue(value: String) {
        testValue = value
        validationError = null
        validationSucceeded = false
    }

    override suspend fun whenIValidateAsLongType() {
        validationError = ValueValidation.numericRangeProblem(testValue, "Long")
        validationSucceeded = validationError == null

        if (validationSucceeded) {
            longValue = testValue.toLong()
        }
    }

    override suspend fun errorMentions(text: String) {
        assertTrue(validationError?.contains(text) == true, "Error should mention '$text'")
    }

    override suspend fun errorListsAvailableConstants() {
        assertTrue(validationError != null, "Should have error with constants")
        // Error should list the constants (they're included in the enumProblem message)
        assertTrue(validationError!!.contains("expected one of"), "Error should mention available constants")
    }
}

interface ValueValidationCoreStepsSpec {
    suspend fun enumWithConstants(name: String, vararg constants: String)
    suspend fun whenIValidateAsEnum(value: String)
    suspend fun validationSucceeds()
    suspend fun resolvedValueIs(expected: String)
    suspend fun validationFails()
    suspend fun errorContains(text: String)
    suspend fun durationValue(value: String)
    suspend fun whenIValidateAsDuration()
    suspend fun durationIsMilliseconds(expectedMs: Long)
    suspend fun integerValue(value: String)
    suspend fun whenIValidateAsIntType()
    suspend fun valueEqualsInt(expected: Int)
    suspend fun longValue(value: String)
    suspend fun whenIValidateAsLongType()
    suspend fun errorMentions(text: String)
    suspend fun errorListsAvailableConstants()
}
