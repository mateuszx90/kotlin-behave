package io.mcol.behave.examples

import io.mcol.behave.annotations.StepsMixin
import kotlin.math.pow

/**
 * Shared calculator steps used across multiple feature files.
 * Demonstrates reusable steps via @StepsMixin.
 */
@StepsMixin
interface SharedCalculatorSteps {
    val calculator: Calculator

    suspend fun iHaveACalculator() {
        calculator.reset()
    }

    suspend fun iAddAnd(a: Int, b: Int) {
        calculator.add(a, b)
    }

    suspend fun iAddDoubleAnd(a: Double, b: Double) {
        calculator.addDouble(a, b)
    }

    suspend fun iSubtractFrom(a: Int, b: Int) {
        calculator.subtract(a, b)
    }

    suspend fun iMultiplyBy(a: Int, b: Int) {
        calculator.multiply(a, b)
    }

    suspend fun iDivideBy(a: Int, b: Int) {
        calculator.divide(a, b)
    }

    suspend fun iRaiseTo(base: Int, exponent: Int) {
        calculator.power(base, exponent)
    }

    suspend fun theResultShouldBe(expected: Int) {
        require(calculator.result.toInt() == expected) {
            "Expected $expected but got ${calculator.result}"
        }
    }

    suspend fun theResultShouldBeDouble(expected: Double) {
        val tolerance = 0.0001
        require((calculator.result - expected).let { if (it < 0) -it else it } < tolerance) {
            "Expected $expected but got ${calculator.result}"
        }
    }

    suspend fun theResultShouldBeGreaterThan(threshold: Int) {
        require(calculator.result > threshold) {
            "Expected result > $threshold but got ${calculator.result}"
        }
    }

    suspend fun theResultShouldBeLessThan(threshold: Int) {
        require(calculator.result < threshold) {
            "Expected result < $threshold but got ${calculator.result}"
        }
    }
}

/**
 * Calculator domain object for different numeric types.
 */
data class Calculator(
    var result: Double = 0.0,
    var lastOperand: Double? = null,
    var lastOperation: String? = null,
) {
    fun reset() {
        result = 0.0
        lastOperand = null
        lastOperation = null
    }

    fun add(a: Int, b: Int) {
        result = (a + b).toDouble()
    }

    fun addDouble(a: Double, b: Double) {
        result = a + b
    }

    fun subtract(a: Int, b: Int) {
        result = (a - b).toDouble()
    }

    fun multiply(a: Int, b: Int) {
        result = (a * b).toDouble()
    }

    fun divide(a: Int, b: Int) {
        require(b != 0) { "Division by zero" }
        result = a.toDouble() / b
    }

    fun power(base: Int, exponent: Int) {
        result = base.toDouble().pow(exponent.toDouble())
    }
}

/**
 * Shared string validation steps for length and content checking.
 */
@StepsMixin
interface SharedStringSteps {
    val stringValue: StringValidator

    suspend fun iHaveAStringValue(value: String) {
        stringValue.setValue(value)
    }

    suspend fun iCheckTheLength() {
        stringValue.checkLength()
    }

    suspend fun iCheckForSubstring(substring: String) {
        stringValue.checkForSubstring(substring)
    }

    suspend fun iConvertToUppercase() {
        stringValue.toUppercase()
    }

    suspend fun iConvertToLowercase() {
        stringValue.toLowercase()
    }

    suspend fun iReverseTheString() {
        stringValue.reverse()
    }

    suspend fun theLengthShouldBe(expected: Int) {
        require(stringValue.length == expected) {
            "Expected length $expected but got ${stringValue.length}"
        }
    }

    suspend fun theStringShouldBe(expected: String) {
        require(stringValue.currentValue == expected) {
            "Expected '$expected' but got '${stringValue.currentValue}'"
        }
    }

    suspend fun theStringShouldContain(substring: String) {
        require(stringValue.currentValue.contains(substring)) {
            "Expected to contain '$substring' but got '${stringValue.currentValue}'"
        }
    }

    suspend fun theStringShouldStartWith(prefix: String) {
        require(stringValue.currentValue.startsWith(prefix)) {
            "Expected to start with '$prefix' but got '${stringValue.currentValue}'"
        }
    }

    suspend fun theStringShouldEndWith(suffix: String) {
        require(stringValue.currentValue.endsWith(suffix)) {
            "Expected to end with '$suffix' but got '${stringValue.currentValue}'"
        }
    }
}

/**
 * String validation domain object supporting type transformations.
 */
data class StringValidator(
    var currentValue: String = "",
    var length: Int = 0,
) {
    fun setValue(value: String) {
        currentValue = value
        length = value.length
    }

    fun checkLength() {
        length = currentValue.length
    }

    fun checkForSubstring(substring: String): Boolean = currentValue.contains(substring)

    fun toUppercase() {
        currentValue = currentValue.uppercase()
    }

    fun toLowercase() {
        currentValue = currentValue.lowercase()
    }

    fun reverse() {
        currentValue = currentValue.reversed()
    }
}

/**
 * Shared list/collection steps for data validation across multiple scenarios.
 */
@StepsMixin
interface SharedListSteps {
    val collection: ListValidator

    suspend fun iHaveAnEmptyList() {
        collection.items.clear()
    }

    suspend fun iAddItemsToTheList(vararg items: String) {
        collection.addItems(*items)
    }

    suspend fun iAddTheItem(item: String) {
        collection.addItem(item)
    }

    suspend fun iRemoveTheItem(item: String) {
        collection.removeItem(item)
    }

    suspend fun iSortTheList() {
        collection.sort()
    }

    suspend fun iReverseTheList() {
        collection.reverse()
    }

    suspend fun iFilterByPrefix(prefix: String) {
        collection.filterBy { it.startsWith(prefix) }
    }

    suspend fun theListShouldHaveItems(expectedCount: Int) {
        require(collection.items.size == expectedCount) {
            "Expected $expectedCount items but got ${collection.items.size}"
        }
    }

    suspend fun theListShouldContain(item: String) {
        require(collection.items.contains(item)) {
            "Expected list to contain '$item' but got ${collection.items}"
        }
    }

    suspend fun theListShouldNotContain(item: String) {
        require(!collection.items.contains(item)) {
            "Expected list to not contain '$item' but got ${collection.items}"
        }
    }

    suspend fun theFirstItemShouldBe(expected: String) {
        require(collection.items.firstOrNull() == expected) {
            "Expected first item to be '$expected' but got '${collection.items.firstOrNull()}'"
        }
    }

    suspend fun theLastItemShouldBe(expected: String) {
        require(collection.items.lastOrNull() == expected) {
            "Expected last item to be '$expected' but got '${collection.items.lastOrNull()}'"
        }
    }
}

/**
 * List validation domain object supporting multiple item types and operations.
 */
data class ListValidator(
    val items: MutableList<String> = mutableListOf(),
) {
    fun addItem(item: String) {
        items.add(item)
    }

    fun addItems(vararg values: String) {
        items.addAll(values)
    }

    fun removeItem(item: String) {
        items.remove(item)
    }

    fun sort() {
        items.sort()
    }

    fun reverse() {
        items.reverse()
    }

    fun filterBy(predicate: (String) -> Boolean) {
        items.retainAll { predicate(it) }
    }
}
