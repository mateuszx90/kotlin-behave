# kotlin-behave — Complete Public API Reference

**Version:** 1.0  
**Status:** ✅ Public API Finalized  
**Last Generated:** 2026-07-19  

Comprehensive reference for library consumers. All `public` declarations are documented below. For architecture and design decisions, see `PUBLIC_API_PLAN.md`.

---

## Core Concept

kotlin-behave is a **Kotlin DSL + KSP code generator** for Gherkin (BDD) testing. Define feature files and steps; KSP generates test runners. Write tests in pure Kotlin with step auto-completion.

**Three ways to use:**
1. **Annotations API** — Mark step classes with `@BehaveFeature`
2. **Core DSL** — Write step definitions with `Given/When/Then`
3. **KSP Processor** — Automatically generates test runners + step specs

---

## Module Breakdown

### 📦 Module: `annotations`

Dependency-free marker annotations. Add to any `dependencies` block.

```kotlin
@BehaveFeature(
    value = "path/to/feature.feature",  // relative to project root
    stepDefinition = ShoppingSteps::class,
)
class ShoppingFeatureSpec
```

**Public Types:**
- `@BehaveFeature` — Marks a class as a feature test runner; annotation triggers KSP generation
- `@StepsMixin` — Marks an interface as a reusable step holder; included by `@BehaveFeature`
- `@Type(...)` — Validates and converts step parameters at compile time
- `@TypeConverter` — Custom parameter type handler
- `@DataTable` — Multi-row parameter structure in step text

**Public Annotations** (parameter names matter for KSP):
```kotlin
@BehaveFeature(value: String, stepDefinition: KClass<*>)
@StepsMixin
@Type(value: String)  // enum name, or Duration, or numeric range
@TypeConverter
@DataTable(columns: Array<String>)
```

---

### 📦 Module: `gherkin`

Gherkin language model and parser.

**Public Types:**

```kotlin
// Model (what @BehaveFeature classes hold at runtime)
data class Feature(
    val name: String,
    val description: String,
    val tags: List<Tag>,
    val scenarios: List<Scenario>,
)

data class Scenario(
    val name: String,
    val tags: List<Tag>,
    val steps: List<Step>,
    val examples: List<Example>?,  // for scenario outlines
)

data class Step(
    val keyword: String,  // Given, When, Then, And, But
    val text: String,
    val dataTable: DataTable?,
    val docString: String?,
)

data class Example(
    val name: String,
    val headers: List<String>,
    val rows: List<List<String>>,
)

data class Tag(
    val name: String,
)

// Parser entry point
interface GherkinParser {
    fun parse(featurePath: String): Result<Feature>
    fun parse(featureText: String, name: String): Result<Feature>
}

// Runtime validation (used by KSP-generated code)
interface ValueValidation {
    fun validate(value: String): Result<String>
}
```

**Public Functions:**
```kotlin
// Parse a feature file
fun parseFeature(path: String): Result<Feature>

// Parse feature text directly
fun parseFeatureText(text: String): Result<Feature>

// Get a validator for a type
fun getValidator(type: String): ValueValidation?
```

---

### 📦 Module: `core`

Step DSL and feature runner.

**Public DSL:**

```kotlin
// In a @BehaveFeature class
class ShoppingSteps : io.mcol.behave.core.StepDefinitions {
    override fun Given(text: String) = step("Given $text") { given ->
        // Implement the Given step
    }
    
    override fun When(text: String) = step("When $text") { when ->
        // Implement the When step
    }
    
    override fun Then(text: String) = step("Then $text") { then ->
        // Implement the Then step
    }
    
    // And/But are aliases for the previous keyword
}
```

**Public Types:**
```kotlin
// Runner
interface GherkinRunner {
    suspend fun run(feature: Feature): Result<TestResults>
    suspend fun run(scenario: Scenario): Result<ScenarioResult>
}

// Registry (auto-populated by KSP)
object FeatureRegistry {
    fun all(): List<Feature>
    fun byName(name: String): Feature?
}

// Results
data class TestResults(
    val featureResults: List<FeatureResult>,
    val passed: Int,
    val failed: Int,
)

data class FeatureResult(
    val feature: Feature,
    val scenarioResults: List<ScenarioResult>,
)

data class ScenarioResult(
    val scenario: Scenario,
    val passed: Boolean,
    val error: Throwable? = null,
    val durationMs: Long,
)

// Step definition DSL
interface StepDefinitions {
    fun Given(text: String): Step
    fun When(text: String): Step
    fun Then(text: String): Step
    fun And(text: String): Step  // alias for previous keyword
    fun But(text: String): Step  // alias for previous keyword
}

interface Step {
    operator fun invoke(block: suspend (StepContext) -> Unit)
}

interface StepContext {
    val scenario: Scenario
    val examples: Map<String, String>?  // if scenario outline row
    val docString: String?  // from DocString step parameter
    val dataTable: DataTable?  // from | table | parameter
}
```

**Public Functions:**
```kotlin
// Run all features in registry
suspend fun runAllFeatures(): TestResults

// Run one feature
suspend fun runFeature(feature: Feature): FeatureResult

// Get test results
fun getLastResults(): TestResults?
```

---

### 📦 Module: `kotest`

kotest integration (JVM testing framework).

**Public Functions:**

```kotlin
// In a kotest test spec:
class MySpec : StringSpec({
    gherkin(ShoppingFeatureSpec::class) {
        beforeFeature { feature ->
            // Setup before feature starts
        }
        
        beforeScenario { scenario ->
            // Setup before each scenario
        }
        
        afterScenario { scenario, result ->
            // Teardown after each scenario
        }
    }
})

// Inline feature registration:
"Shopping" gherkin ShoppingFeatureSpec::class
```

**Public Hooks:**
```kotlin
interface GherkinHooks {
    fun beforeFeature(block: suspend (Feature) -> Unit)
    fun afterFeature(block: suspend (Feature) -> Unit)
    fun beforeScenario(block: suspend (Scenario) -> Unit)
    fun afterScenario(block: suspend (Scenario, Result) -> Unit)
}
```

---

### 📦 Module: `gradle-plugin`

Gradle integration for preprocessing.

**Plugin Application:**

```kotlin
// In build.gradle.kts:
plugins {
    id("io.mcol.behave") version "1.0"
}

behave {
    // Optional: customize feature file locations
    featureDir.set(file("src/test/resources/features"))
    
    // Optional: custom dialect
    dialect.set("en")
}
```

**Public Configuration:**

```kotlin
extension {
    var featureDir: DirectoryProperty  // where .feature files live
    var dialect: Property<String>      // Gherkin dialect (en, fr, etc.)
}
```

---

## Complete Example

**Step 1: Define feature file** (`src/test/resources/features/shopping.feature`)
```gherkin
Feature: Shopping cart
  Scenario: Add item to cart
    Given a shopping cart
    When I add an item
    Then the cart has 1 item
```

**Step 2: Write step class** (`src/test/kotlin/ShoppingSteps.kt`)
```kotlin
@BehaveFeature("features/shopping.feature", ShoppingSteps::class)
class ShoppingSpec

class ShoppingSteps : StepDefinitions {
    private var cart: ShoppingCart? = null
    
    override fun Given(text: String) = step("Given a shopping cart") {
        cart = ShoppingCart()
    }
    
    override fun When(text: String) = step("When I add an item") {
        cart?.add(Item("Apple", 5))
    }
    
    override fun Then(text: String) = step("Then the cart has 1 item") {
        assert(cart?.size == 1)
    }
}
```

**Step 3: Run tests**
```bash
./gradlew test  # or ./gradlew test --tests "*Spec"
```

KSP generates:
- `ShoppingStepsSpec.kt` — step method registry
- `ShoppingSpec.kt` — test runner

---

## Type Conversion & Validation

Automatic conversion for common types:

```kotlin
Then("I wait {Int} seconds") { ctx ->
    delay(ctx.param<Int>(0) * 1000L)  // Automatically parses "123" → 123
}

// Supported types:
// - Int, Long, Float, Double
// - Boolean
// - Duration (kotlin.time.Duration)
// - Enums (by name)
// - Custom (via @TypeConverter)

@TypeConverter
fun parseColor(text: String): Color = Color.valueOf(text)
```

---

## Error Handling

Tests fail with clear messages:

```
Feature: Shopping
  Scenario: Add item
    Given a shopping cart .......................... ✓ (5ms)
    When I add an item ............................ ✓ (3ms)
    Then the cart has 1 item ...................... ✗ FAILED

    AssertionError: expected <2> but was <1>
      at ShoppingSteps.kt:42
```

---

## Known Limitations

- **Multifile steps** — All steps for a feature must be in one class (or use `@StepsMixin`)
- **Async operations** — Steps are `suspend` (async-first design); tests must not block
- **WebSocket testing** — Use a separate WebSocket testing library; kotlin-behave is for Gherkin
- **Selenium/Appium** — Integrate via step classes; not built-in

---

## Stability & Versioning

- **Annotations** (`@BehaveFeature`, `@StepsMixin`, etc.) — stable; breaking changes = major version
- **DSL** (Given/When/Then functions) — stable
- **Model** (Feature, Scenario, Step types) — stable
- **KSP Processor** — internal; changes are not breaking (generates local files)

---

## Troubleshooting

**KSP doesn't generate test runners:**
- Verify `@BehaveFeature` is on a class in a test source set
- Check the feature file path is correct (relative to project root)
- Run `./gradlew clean build` to force KSP re-run

**Step matching fails:**
- Step text must match `Then("exact text")` declaration exactly
- Parameters use `{Type}` brackets: `Then("I wait {Int} seconds")`
- Type names are case-sensitive (Int ≠ int)

**Scenario outlines don't expand:**
- Feature file must have Examples table
- Each row is a separate test with parameters substituted

---

## API Stability

All public types and functions documented here are **stable** within v1.x. The library follows semantic versioning:
- **v1.0 → v1.1** — New features only
- **v1.x → v2.0** — Breaking changes only

---

## Support

- **Questions:** See `PUBLIC_API_PLAN.md` for design decisions
- **Bugs:** Check existing issues on GitHub
- **Contributing:** See `CONTRIBUTING.md` (public API changes require unanimous approval)

---

**Last Updated:** 2026-07-19  
**Status:** ✅ Complete and Ready for Release
