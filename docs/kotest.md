# Kotest Integration

[← Back to README](../README.md)

`:kotest` renders a feature file as a [Kotest](https://kotest.io) `FreeSpec` test tree — one
leaf per scenario (or per step), with IDE reporting, tag filtering, and per-scenario setup.
Targets: JVM, JS, Wasm, iOS, macOS, Linux.

- [Dependency](#dependency)
- [Test runner: JVM vs the io.kotest plugin](#test-runner-jvm-vs-the-iokotest-plugin)
- [Basic usage](#basic-usage)
- [Per-scenario setup](#per-scenario-setup)
- [Step-level reporting](#step-level-reporting)
- [Tag filtering](#tag-filtering)
- [Hooks on the Steps class](#hooks-on-the-steps-class)
- [Reports](#reports)

---

## Dependency

Kotest 6 is full KMP. The recommended setup applies the `io.kotest` Gradle plugin and depends
only on `kotest-framework-engine` — no JUnit runner, no `useJUnitPlatform()`:

```kotlin
plugins {
    id("io.kotest") version "6.2.1"           // launches specs on JVM + every KMP target
}

dependencies {
    testImplementation("io.mcol.kotlin-behave:core:0.1.0")
    testImplementation("io.mcol.kotlin-behave:kotest:0.1.0")
    testImplementation("io.kotest:kotest-framework-engine:6.2.2")
}
```

## Test runner: JVM vs the io.kotest plugin

Two ways to actually execute the specs — pick by how your test module is built:

| Module | What to add | Notes |
|---|---|---|
| **Any (KMP or JVM) with the `io.kotest` plugin** | `id("io.kotest")` + `kotest-framework-engine` | No `kotest-runner-junit5`, no `useJUnitPlatform()`. Runs on JVM and all KMP targets. This is how kotlin-behave's own `:kotest` module is built. |
| **Plain `kotlin.jvm` on the JUnit Platform** | `io.kotest:kotest-runner-junit5:6.2.2` + `tasks.withType<Test> { useJUnitPlatform() }` | The classic JVM path — use when you don't apply the plugin (e.g. a Gradle module already standardised on the JUnit Platform). |

```kotlin
// Plain-JVM / JUnit-Platform variant
dependencies {
    testImplementation("io.kotest:kotest-runner-junit5:6.2.2")
}
tasks.withType<Test> { useJUnitPlatform() }
```

The `kotest-runner-junit5` artifact is **only** the JVM/JUnit-Platform launcher — it is not
required by the library and not needed at all once the `io.kotest` plugin is applied.

## Basic usage

Call `gherkin(...)` inside a `FreeSpec`. With KSP this whole class is generated for you; the
manual form is:

```kotlin
class CounterGherkinTest : FreeSpec({
    gherkin("features/counter.feature", counterSteps)
})
```

IDE test tree:

```
CounterGherkinTest
  Feature: Counter
    Scenario: increment once         ✓
    Scenario: increment twice        ✓
```

## Per-scenario setup

The `runScenario` overload wraps each scenario in your own harness — Compose UI test, a fresh
database, a transaction. It hands you the scenario `ctx` and a `run` lambda; call `run()`
where the steps should execute:

```kotlin
class CollectionsGherkinTest : FreeSpec({
    gherkin("features/collections.feature", collectionsSteps) { ctx, run ->
        runComposeUiTest {
            (ctx as CollectionsSteps).app = AppRobotImpl(this)
            setAppContent()
            run()                       // ← steps run here, inside the harness
        }
    }
})
```

```kotlin
fun <C> FreeSpec.gherkin(
    path: String,
    steps: StepDefinitions<C>,
    tags: String? = null,
    retries: Int = 0,
    stepTimeoutMillis: Long = 0,
    runScenario: suspend (ctx: C, run: suspend () -> Unit) -> Unit,
)
```

## Step-level reporting

By default each **scenario** is one leaf test. Set `scenarioAsTest = false` to make each
**step** its own leaf under a scenario container — useful when you want per-step pass/fail in
the IDE:

```kotlin
class CounterGherkinTest : FreeSpec({
    gherkin("features/counter.feature", counterSteps, scenarioAsTest = false)
})
```

```kotlin
fun <C> FreeSpec.gherkin(
    path: String,
    steps: StepDefinitions<C>,
    tags: String? = null,
    scenarioAsTest: Boolean = true,
    retries: Int = 0,
    stepTimeoutMillis: Long = 0,
)
```

## Tag filtering

Pass a boolean tag expression to run a subset of scenarios:

```kotlin
gherkin("features/checkout.feature", checkoutSteps, tags = "@smoke and not @wip")
```

The KSP-generated test passes no tags by default; with `generateTest = false` you call
`gherkin(...)` yourself and supply the filter. A test without a filter of its own reads the `behave.tags`
system property, so one line in the build script filters a whole run (`./gradlew test -Pbehave.tags="not @wip"`):

```kotlin
tasks.withType<Test>().configureEach {
    providers.gradleProperty("behave.tags").orNull?.let { systemProperty("behave.tags", it) }
}
```

## Hooks on the Steps class

With KSP, implement hook interfaces directly on your `*Steps` class — no builder needed:

```kotlin
@BehaveFeature("features/todo.feature")
class TodoSteps : TodoStepsSpec, ScenarioHooks {
    override suspend fun beforeScenario() { db.clear() }
    override suspend fun afterScenario(info: ScenarioInfo) { log(info.status) }
    // ... step overrides
}
```

```kotlin
interface BeforeScenario { suspend fun beforeScenario() }
interface AfterScenario  { suspend fun afterScenario(info: ScenarioInfo) }
interface ScenarioHooks  : BeforeScenario, AfterScenario   // implement both, default no-ops
```

`beforeScenario()` runs after the scenario-runner setup and before Background steps;
`afterScenario(info)` runs after the last step with the final `ScenarioInfo` (name, tags,
status). For a reusable per-scenario harness across many features, implement `ScenarioRunner`
and delegate (e.g. `ScenarioRunner by ComposeScenarioRunner()`). The hooks and the runner may
also come from a base class of the `*Steps` class — KSP inspects the whole supertype chain, so
in a KMP module the step bodies, hooks and runner can be written once in `commonTest` and each
target's `@BehaveFeature` subclass only anchors code generation. See the
[Core API hooks](core.md#hooks) for the builder-level equivalents and step-level hooks.

## Compose UI scenarios

A multiplatform module with the `org.jetbrains.compose` plugin and `io.mcol.kotlin-behave` (the
every-target mode; `.multiplatform` leaves UI dependencies to you) gets the Compose UI test stack
from the Gradle plugin, so scenarios that render the real `App()` under `runComposeUiTest` need no
build-script setup:

- `commonTest` gets `compose.uiTest` (`runComposeUiTest`, `onNodeWithTag`, robots written once).
- Every JVM target's test source set gets `compose.desktop.currentOs` — the Skiko runtime and
  Swing `Dispatchers.Main` a headless run needs — and the `test` lifecycle task depends on that
  target's test task, so `./gradlew test` runs the UI scenarios on a plain developer machine or
  CI runner without an emulator.
- An Android target gets Espresso and `ui-test-manifest` for the device run, see
  [JUnit 4 Integration](junit4.md#dependency).

Set `behave { composeUiTests = false }` for a Compose module whose scenarios never touch the UI.

## Kotlin/Native: iOS simulator, macOS and Linux hosts

Kotlin/Native runs tests with kotlin.test's own runner, which knows nothing of Kotest specs, and
the Kotest Gradle plugin cannot help: its symbol processor only sees hand-written sources, never
a spec that another KSP processor (kotlin-behave) generated in the same round. So on a native
target the Gradle plugin switches the test KSP task to the **`kotlin-test` flavour**
(`behave.runner=kotlin-test`): the generated file holds a `GherkinScenarioTests` holder and a
class with one `kotlin.test` `@Test` per scenario, each running its scenario by index. The
standard tasks report every scenario as a test case, like `connectedAndroidTest` does with the
JUnit 4 flavour:

```bash
./gradlew iosSimulatorArm64Test     # or macosArm64Test, linuxX64Test
```

```
UiNavigationGherkinTest
  Opening a post and coming back to the list     ✓
  Logging in from the home screen                ✓
```

What the plugin takes care of on a native target:

- **No classpath, no reliable working directory** (an iOS simulator run is spawned by `simctl`):
  the generated class carries the feature source and registers it in `FeatureRegistry`, so the
  `.feature` file is never read at run time. The scenario names are checked against the embedded
  text, so a feature edited without a rebuild fails loudly.
- **No system properties:** the report directory is passed as the `BEHAVE_REPORT_DIR`
  environment variable on every `KotlinNativeTest` task — and as `SIMCTL_CHILD_BEHAVE_REPORT_DIR`,
  the form `xcrun simctl spawn` forwards into a simulator process — so `behaveReport` lists
  `build/reports/behave/iosSimulatorArm64Test/index.html` like the JVM runs.
- `org.jetbrains.kotlin:kotlin-test` on the target's test source set, for the `@Test` annotation.

### End-to-end through XCUITest

The same flavour can drive the *installed* app from an XCUITest bundle, which is what reaches
system alerts and anything outside the app's process. Build a framework from the test compilation
(`binaries.framework("SharedTests") { compilation = compilations["test"] }`), link it into the
UI-test target, and let the plugin generate the Swift side:

```kotlin
behave {
    xcTestSwiftDir = "iosApp/iosAppUITests/Generated" // a folder of the UI-test target
    xcTestModule = "SharedTests"                      // the framework the Swift files import
    xcTestTag = "@e2e"                                // which features get a Swift class (default)
}
```

Every feature tagged `@e2e` then gets `<Feature>GherkinTests.swift` — an `XCTestCase` with one
`test` method per scenario, each calling the generated Kotlin `<Feature>XCTestEntry` — written on
every KSP run of the native test compilation. The one thing left to the consumer is a
`BehaveXCTestSetup` type in the test target, whose `static func setUp(_ test: XCTestCase) throws`
installs whatever the Kotlin steps drive the app through (an XCUITest-backed driver, typically).
Step bodies stay in Kotlin; without the driver installed, the headless `<target>Test` run can
report those scenarios pending by throwing `PendingException` from the steps.

`BeforeAll` hooks run before the first scenario of a feature and `AfterAll` hooks after its last
one, whatever order the runner picks. kotlin.test has no "skipped" outcome, so pending and
tag-filtered scenarios pass, flagged in the console and in the report. Kotlin/JS keeps the Kotest
flavour (with the feature text embedded through `behave.embedFeatures`), since it has no
`runBlocking` for a non-suspending `@Test`.

In a KMP module the `@BehaveFeature` anchor class of a native target must sit in that target's own
test source set (`iosSimulatorArm64Test`), not in a shared one such as `iosTest`: KSP generates
into the platform fragment, and a shared fragment cannot reference a platform fragment's
declarations. The step bodies, robots and fakes stay in `commonTest` on a base class.

## Per-step timeout

`gherkin(...)` takes a `stepTimeoutMillis` that bounds **each individual step** (Background and
scenario steps alike). A step that runs longer fails the scenario with a `TimeoutCancellationException`
— useful for catching a hung network call or an element that never appears. `0` (the default)
disables it. This is independent of the scenario-level timeout, which you wrap yourself with
`withTimeout`/`withScenarioTimeout` inside a per-scenario runner.

```kotlin
class CheckoutGherkinTest : FreeSpec({
    // every step must finish within 5s
    gherkin("features/checkout.feature", checkoutSteps, stepTimeoutMillis = 5_000)
})
```

The same parameter is available on the per-scenario-runner overload and on the core
`io.mcol.behave.runner.gherkin(...)` entry point (and directly on `GherkinRunner`).

## Parallel scenario execution

Scenario leaves are ordinary Kotest tests, so you parallelize them with Kotest's own
concurrency configuration rather than a kotlin-behave-specific switch. Enable concurrent test
execution in your `ProjectConfig`:

```kotlin
import io.kotest.core.config.AbstractProjectConfig

class KotestConfig : AbstractProjectConfig() {
    override val parallelism = Runtime.getRuntime().availableProcessors()
    override val concurrentTests = 8 // run up to 8 scenario leaves at once
}
```

> **Caveat — shared context.** A generated `val …Steps` is a single `StepDefinitions` instance
> whose `ctx` is reset per scenario. Running scenarios of the **same** feature concurrently would
> race on that shared `ctx`. Parallelize at the **spec/feature** level (the default unit of
> Kotest `parallelism`), or, when you need per-scenario isolation, use the per-scenario-runner
> overload so each scenario builds and tears down its own environment.

## Reports

Both `gherkin(...)` overloads hand the feature's outcome to `io.mcol.behave.runner.BehaveReports`
in `afterSpec` and rewrite the report files, so the directory is complete after every feature:

| File            | Renderer             |
|-----------------|----------------------|
| `index.html`    | `HtmlReport`         |
| `junit.xml`     | `JUnitXmlReport`     |
| `cucumber.json` | `CucumberJsonReport` |

The directory is the `behave.report.dir` system property, falling back to `build/reports/behave`
relative to the working directory. Both Gradle plugins set the property to
`build/reports/behave/<testTaskName>` for every test task and add a `behaveReport` task that
prints the `index.html` links once the test tasks finish, whether they passed or not.

Every `ScenarioResult` now carries `durationMillis`, which the HTML report shows per scenario and
sums in its summary strip. The renderers are pure functions — pass them your own results to embed
them elsewhere:

```kotlin
val html = HtmlReport.render(BehaveReports.recorded())
```
