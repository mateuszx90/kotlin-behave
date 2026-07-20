package io.mcol.behave.benchmarks

import io.mcol.behave.gherkin.ValueValidation
import kotlin.time.Duration
import org.openjdk.jmh.annotations.*
import java.util.concurrent.TimeUnit

enum class TestStatus {
    ACTIVE, INACTIVE, PENDING, ARCHIVED, DELETED
}

@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@State(Scope.Thread)
@Fork(1)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
open class TypeValidationBenchmarks {

    private val validStatuses = listOf("ACTIVE", "INACTIVE", "PENDING", "ARCHIVED", "DELETED")

    @Benchmark
    fun validateEnumValid() {
        ValueValidation.enumProblem("ACTIVE", "Status", validStatuses)
    }

    @Benchmark
    fun validateEnumInvalid() {
        ValueValidation.enumProblem("UNKNOWN", "Status", validStatuses)
    }

    @Benchmark
    fun validateEnumCaseInsensitive() {
        ValueValidation.enumProblem("active", "Status", validStatuses)
    }

    @Benchmark
    fun convertEnumValid() {
        ValueValidation.toEnum("ACTIVE", TestStatus.entries.toTypedArray(), "TestStatus")
    }

    @Benchmark
    fun convertEnumCaseInsensitive() {
        ValueValidation.toEnum("active", TestStatus.entries.toTypedArray(), "TestStatus")
    }

    @Benchmark
    fun validateDurationMilliseconds() {
        ValueValidation.durationProblem("1500ms")
    }

    @Benchmark
    fun validateDurationSeconds() {
        ValueValidation.durationProblem("2.5s")
    }

    @Benchmark
    fun validateDurationMinutes() {
        ValueValidation.durationProblem("5m")
    }

    @Benchmark
    fun validateDurationHours() {
        ValueValidation.durationProblem("1.5h")
    }

    @Benchmark
    fun validateDurationComplex() {
        ValueValidation.durationProblem("1h30m45s")
    }

    @Benchmark
    fun validateDurationInvalid() {
        ValueValidation.durationProblem("invalid")
    }

    @Benchmark
    fun convertDurationMilliseconds() {
        ValueValidation.toDuration("1500ms")
    }

    @Benchmark
    fun convertDurationSeconds() {
        ValueValidation.toDuration("2.5s")
    }

    @Benchmark
    fun convertDurationComplex() {
        ValueValidation.toDuration("1h30m45s")
    }

    @Benchmark
    fun validateIntegerRangeValid() {
        ValueValidation.numericRangeProblem("42", "Int")
    }

    @Benchmark
    fun validateIntegerRangeNegative() {
        ValueValidation.numericRangeProblem("-42", "Int")
    }

    @Benchmark
    fun validateIntegerRangeOverflow() {
        ValueValidation.numericRangeProblem("9999999999", "Int")
    }

    @Benchmark
    fun validateIntegerRangeMaxValue() {
        ValueValidation.numericRangeProblem("2147483647", "Int")
    }

    @Benchmark
    fun validateLongRangeValid() {
        ValueValidation.numericRangeProblem("9223372036854775807", "Long")
    }

    @Benchmark
    fun validateLongRangeOverflow() {
        ValueValidation.numericRangeProblem("99999999999999999999", "Long")
    }

    @Benchmark
    fun validateDoubleRangeValid() {
        ValueValidation.numericRangeProblem("3.14159", "Double")
    }

    @Benchmark
    fun validateDoubleRangeNegative() {
        ValueValidation.numericRangeProblem("-273.15", "Double")
    }

    @Benchmark
    fun validateMultipleEnumsSequence() {
        repeat(10) {
            ValueValidation.enumProblem("ACTIVE", "Status", validStatuses)
        }
    }

    @Benchmark
    fun convertMultipleDurationsSequence() {
        repeat(10) {
            ValueValidation.toDuration("2.5s")
        }
    }

    @Benchmark
    fun validateMultipleNumericSequence() {
        repeat(10) {
            ValueValidation.numericRangeProblem("42", "Int")
        }
    }
}
