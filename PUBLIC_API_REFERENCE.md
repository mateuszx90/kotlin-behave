# Kotlin-Behave Public API Reference

## Overview

Kotlin-Behave is a Kotlin Multiplatform BDD framework built on Gherkin specifications. This document defines the complete public API surface for v0.1.0+.

## Core Module (`io.mcol.kotlin-behave:core`)

### Step DSL Functions

```kotlin
// Step definition keywords
suspend fun Given(text: String): Unit
suspend fun When(text: String): Unit
suspend fun Then(text: String): Unit
suspend fun And(text: String): Unit
suspend fun But(text: String): Unit
```

**Usage:**
```kotlin
@BehaveFeature("features/login.feature")
class LoginSteps : LoginStepsSpec {
    override suspend fun userIsOnLoginPage() {
        Given("user is on login page")
    }
}
```

### Runner API

```kotlin
data class ScenarioResult(
    val name: String,
    val passed: Boolean,
    val pending: Boolean,
    val skipped: Boolean,
    val error: Throwable? = null,
    val failedStep: String? = null,
    val duration: Long = 0
)

data class RunResult(
    val featureName: String,
    val scenarios: List<ScenarioResult>,
    val duration: Long = 0
) {
    val hasFailures: Boolean
    val failedCount: Int
    val passedCount: Int
    val pendingCount: Int
    val skippedCount: Int
}

class GherkinRunner<C> {
    suspend fun run(vararg features: String, context: C): RunResult
}

object FeatureRegistry {
    fun register(feature: Feature)
    fun getFeatures(): List<Feature>
}
```

**Usage:**
```kotlin
val runner = GherkinRunner<MyContext>()
val result = runner.run("features/login.feature", context = MyContext())
if (result.hasFailures) {
    println("${result.failedCount} scenarios failed")
}
```

### Gherkin Module (`io.mcol.kotlin-behave:gherkin`)

#### Value Validation

```kotlin
object ValueValidation {
    // Enum validation
    fun enumProblem(value: String, enumName: String, constants: Collection<String>): String?
    fun <T : Enum<T>> toEnum(value: String, constants: Array<T>, enumName: String): T

    // Duration validation
    fun durationProblem(value: String): String?
    fun toDuration(value: String): Duration

    // Numeric range validation
    fun numericRangeProblem(value: String, kotlinType: String): String?
}
```

**Usage:**
```kotlin
// Validate enum value at compile-time or runtime
val problem = ValueValidation.enumProblem("active", "Status", listOf("ACTIVE", "INACTIVE"))
if (problem != null) {
    println("Validation error: $problem")
}

// Parse duration safely
val duration = ValueValidation.toDuration("2.5s")  // 2500ms

// Check numeric range
val intProblem = ValueValidation.numericRangeProblem("9999999999", "Int")
```

#### Gherkin Types

```kotlin
// Table representation
data class GherkinTable(
    val headers: List<String>,
    val rows: List<List<String>>
)

// Keyword enumerations
enum class Keyword {
    FEATURE, RULE, BACKGROUND, SCENARIO, SCENARIO_OUTLINE,
    EXAMPLES, GIVEN, WHEN, THEN, AND, BUT
}

// Tag representation
data class Tag(val name: String)
```

### Kotest Module (`io.mcol.kotlin-behave:kotest`)

```kotlin
// FreeSpec integration
suspend fun <C> FreeSpec.gherkin(
    featurePath: String,
    stepDefinitions: StepDefinitions,
    contextFactory: suspend () -> C,
    timeout: Long = 30_000
): Unit
```

**Usage:**
```kotlin
class LoginGherkinTest : FreeSpec({
    gherkin(
        "features/login.feature",
        generatedLoginSteps,
        { LoginContext() },
        timeout = 30_000
    )
})
```

### KSP Module (`io.mcol.kotlin-behave:ksp`)

```kotlin
// KSP processor annotation
@Retention(AnnotationRetention.SOURCE)
@Target(AnnotationTarget.CLASS)
annotation class BehaveFeature(val value: String)
```

**Usage:**
```kotlin
@BehaveFeature("features/login.feature")
class LoginSteps : LoginStepsSpec {
    // KSP generates LoginStepsSpec interface
    // Implementation provides step definitions
}
```

### Annotations Module (`io.mcol.kotlin-behave:annotations`)

```kotlin
// Feature registration
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.CLASS)
annotation class BehaveFeature(val value: String)

// Step sharing patterns
@Retention(AnnotationRetention.SOURCE)
@Target(AnnotationTarget.CLASS)
annotation class StepsMixin

@Retention(AnnotationRetention.SOURCE)
@Target(AnnotationTarget.FUNCTION)
annotation class DivergentStep
```

### Gradle Plugin (`io.mcol.kotlin-behave:gradle-plugin`)

```groovy
plugins {
    id "io.mcol.kotlin-behave" version "0.1.0"
}

behave {
    // Feature files directory
    featureDir = "src/test/resources/features"
    
    // Step definitions directory
    stepsDir = "src/test/kotlin"
    
    // Tag filter for test execution
    tags = "@smoke and not @wip"
    
    // Parallel execution
    parallel = true
    
    // Report format
    reportFormat = "html"
}
```

## Shared Step Patterns

### @StepsMixin for Code Reuse

```kotlin
@StepsMixin
interface SharedCalculatorSteps {
    val calculator: Calculator

    suspend fun iAddAnd(a: Int, b: Int) {
        calculator.add(a, b)
    }

    suspend fun theResultShouldBe(expected: Int) {
        require(calculator.result.toInt() == expected)
    }
}

@BehaveFeature("features/calculator.feature")
class CalculatorSteps : CalculatorStepsSpec, SharedCalculatorSteps {
    override val calculator = Calculator()
}
```

### @DivergentStep for Different Implementations

```kotlin
class WebAuthSteps : WebAuthStepsSpec, SharedAuthSteps {
    @DivergentStep
    override suspend fun theUserIsLoggedIn() {
        auth.loginViaWeb()
    }
}

class MobileAuthSteps : MobileAuthStepsSpec, SharedAuthSteps {
    @DivergentStep
    override suspend fun theUserIsLoggedIn() {
        auth.loginViaMobile()
    }
}
```

## Type Conversion

Gherkin automatically converts placeholder parameters to Kotlin types:

```gherkin
Scenario: Calculate sum
  Given I have <a> and <b>
  When I add them
  Then the result is <sum>
  
  Examples:
    | a  | b  | sum |
    | 10 | 20 | 30  |
    | -5 | 15 | 10  |
```

**Automatic conversions:**
- `Int`: `"42"` → `42`
- `Double`: `"3.14"` → `3.14`
- `Boolean`: `"true"` → `true`
- `Long`: `"9223372036854775807"` → Long value
- `Duration`: `"2.5s"` → 2.5 second duration
- `Enum`: `"ACTIVE"` → matching enum constant

## Feature Execution

```kotlin
suspend fun loadFeature(path: String): Feature

suspend fun <C> gherkin(
    featurePath: String,
    steps: StepDefinitions,
    contextFactory: suspend () -> C,
    timeout: Long = 30_000
): RunResult
```

## Error Handling

All validation functions throw `IllegalArgumentException` with descriptive messages:

```kotlin
try {
    ValueValidation.toDuration("invalid")
} catch (e: IllegalArgumentException) {
    println(e.message) // "'invalid' is not a valid Duration (expected e.g. \"1500ms\", \"2s\", \"1.5h\")"
}
```

## Deprecation Policy

- **Minor versions (0.x.y)**: Public API may change, but deprecation warnings are provided with at least one release notice.
- **Major versions (1.y.z)**: Public API is stable. Breaking changes only on major version bumps with 6-month notice in release notes.

## Examples

See the `examples/` directory for comprehensive usage patterns:
- Basic steps (`01_basic_steps.feature`)
- Parameter handling (`02_string_parameters.feature`, `03_number_parameters.feature`)
- Scenario outlines (`05_scenario_outline.feature`)
- Data tables (`06_data_tables.feature`)
- Tags and filtering (`12_tags.feature`)
- Hooks and lifecycle (`13_hooks.feature`)
- Shared steps (`16_recipes_shared.feature`)

## Support Matrix

| Platform | Version | Status |
|----------|---------|--------|
| Kotlin | 1.9+ | ✅ Stable |
| JVM | 11+ | ✅ Stable |
| Multiplatform | KMP | ✅ Stable |
| Kotest | 5.7+ | ✅ Stable |
| Gradle | 8.0+ | ✅ Stable |

## Related Documentation

- [PUBLISHING.md](./PUBLISHING.md) — Maven Central setup and CI/CD
- [CHANGELOG.md](./CHANGELOG.md) — Version history and breaking changes
- [Dokka HTML](./docs/) — Generated API documentation
- [Examples](./examples/) — Working code examples
