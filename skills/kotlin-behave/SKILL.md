---
name: kotlin-behave
description: >
  Use whenever you write or change a `.feature` file, a `*Steps.kt` or a `@StepsMixin`, run a
  `*GherkinTest`, or set up the Gradle plugin in a project that uses kotlin-behave
  (`io.mcol.kotlin-behave`, `io.mcol.behave`). It explains how the LIBRARY turns Gherkin into code:
  when KSP generates a `*StepsSpec`, how a step's text becomes a function and its parameters, what
  quotes decide, the generated test class of each target and how to run one, sharing steps
  (`@StepsMixin`, `@DivergentStep`), `@wip`, the clashes KSP refuses, and running one step at a time
  (`runStep`, `suggestSignature`, `@StepIndex`). The `bdd` skill is the PROCESS (scenario first,
  prove it fails, then implement); this is the tool. Load both.
---

# kotlin-behave: how the library turns a `.feature` into code

The [`bdd`](../bdd/SKILL.md) skill says what to do and in which order. This one says how the library
behaves, so that generated names are read or asked for, never guessed.

```
features/todo.feature     you write
    ↓ KSP, once a @BehaveFeature class names the file
TodoStepsSpec             generated interface, one function per step
generatedTodoSteps        generated step table
TodoGherkinTest           generated test class
    ↓ you implement the interface
TodoSteps                 your @BehaveFeature class
```

Never edit generated code, and never write a `*GherkinTest` that KSP already generates.

## Contents

- [From a new feature to a running test](#from-a-new-feature-to-a-running-test)
- [How a step becomes a function](#how-a-step-becomes-a-function)
- [Quoted or bare](#quoted-or-bare)
- [The generated test](#the-generated-test)
- [Scenario setup and state](#scenario-setup-and-state)
- [Sharing steps](#sharing-steps)
- [Tags and `@wip`](#tags-and-wip)
- [What the build refuses](#what-the-build-refuses)
- [Gradle plugins](#gradle-plugins)
- [Reports](#reports)
- [One step at a time](#one-step-at-a-time)
- [Checklist](#checklist)

## From a new feature to a running test

**A `.feature` alone generates nothing**: no interface, no test, no error. KSP works only on files named
by a `@BehaveFeature` class.

1. Write the feature in the module's feature directory (`src/test/resources` on the JVM,
   `src/commonTest/resources` in a multiplatform module, unless `behave { featureDir }` says otherwise).
2. Add an empty Steps class. The path starts at the feature directory:

   ```kotlin
   @BehaveFeature("features/todo.feature")
   class TodoSteps : TodoStepsSpec
   ```

3. Run KSP: `./gradlew :<module>:kspTestKotlin` on the JVM, `kspTestKotlin<Target>` in a multiplatform module.
4. Read `TodoStepsSpec.kt` under `build/generated/ksp/` (in every-target mode:
   `build/generated/behave/commonTest/kotlin/`) and implement exactly those functions.
5. Run `TodoGherkinTest`.

Editing a feature later needs no special step: the feature directory is an input of the KSP task.

## How a step becomes a function

**Ask, do not guess.** Read the generated spec, or ask the library before the step exists:
`suggestSignature("When I pick \"Rex\"").kotlin` is `suspend fun iPick(string: String)`. The processor uses
the same code.

| In the step | In the function |
|---|---|
| `Given` / `When` / `Then` / `And` / `But` | Not part of the name. The same text as a `Given` and as a `Then` is **one** function |
| Words | Camel case: `Then the list is empty` → `theListIsEmpty()` |
| `"Rex"` | `string: String`; several → `string0`, `string1` |
| `5`, `7.50` standing alone | `int: Int`, `double: Double`; the number leaves the name |
| `<count>` or `"<count>"` of an outline | A parameter named after the variable: `count` |
| A data table | `rows: List<TheFollowingUsersRow>`: a class named after the step, one `String` per column |
| A doc string | `docString: String` |

An unquoted `<variable>` is typed by all its Examples values: `Int`, `Long`, `Double` or `Boolean` when
every value is one, else `String`. In quotes it is always a `String`.

Details that surprise:

- **An apostrophe splits a word**: `Ania's list` → `aniaSList`. Acronyms stay: `the URL is` → `theURLIs`.
  Letters outside `a-z` are dropped from names and split words too.
- **A number needs spaces on both sides.** In `version 3, with notes` the comma keeps the number in the
  words: `version3WithNotes()`, with no parameter.
- **`{name}` inside quotes adds a parameter**, and the step then fails at run time. Write a concrete value.
- **The first wording wins the type**: `I have 5 items` and `I have "x" items` are one function. Do not mix them.
- Two different steps with the same words (`I have items`, `I have 5 items`) get suffixes: `iHaveItems0`,
  `iHaveItems1`. Word them differently; the numbers follow the order in the file.
- A domain type instead of a `String`: `@Type` on the parameter, with a `@TypeConverter` function where the
  type is neither an enum nor a `Duration`. Whole tables or placeholders: `@BehaveType`.

These generate code that does **not compile**, so avoid them in the feature:

| In the feature | Write instead |
|---|---|
| A step whose words are only a Kotlin keyword: `"A" is "b"` | One more word: `"A" is now "b"` |
| A step whose name starts with a digit: `2nd item is open`, `50% of 4 kg` | Another first word: `the 2nd item is open` |
| A table header with a space: `full name` | `fullName` |

An outline variable with a space (`<unit price>`) compiles, as a parameter in backticks. One word is easier.

## Quoted or bare

| Written in the feature | Expression | Accepts |
|---|---|---|
| Always `"Rex"` or `"<name>"` | `{string}` | Any text between the quotes |
| Always bare `<name>` | `{word}`, or `{int}`, `{double}`, `{boolean}` … by the values | **One word**, no spaces |
| Quoted in one place, bare in another | `{}` | Either; the quotes are stripped |

A bare variable whose value has a space **compiles and then fails** with `No step definition found`. Quote
every variable that is text to you. That failure says nothing about the behaviour under test: a scenario that is
red for this reason has not been seen failing yet.

Runnable: `examples/…/ex05_outline`, `ex20_outline_inference`, `ex32_quoting`.

## The generated test

The class is named after the Steps class, in its package: `TodoSteps` → `TodoGherkinTest`, with
`generatedTodoSteps` beside it. Which kind it is depends on the target:

| Target | Generated class | One scenario is |
|---|---|---|
| JVM, Android unit tests, JS, Wasm | Kotest `FreeSpec` | one test |
| Android instrumented tests | JUnit 4 class with `GherkinJUnit4Runner` | one test |
| Kotlin/Native in every-target mode | `kotlin.test` class | one `@Test` |

Run one:

```bash
./gradlew :<module>:test --tests "com.example.TodoGherkinTest"            # Kotlin/JVM
./gradlew :<module>:<target>Test --tests "com.example.TodoGherkinTest"    # multiplatform
```

**Read the result, not the exit code.** A run in which no scenario executed can also end with 0. Look for the
scenarios in `build/test-results/<task>/TEST-<class>.xml` (`tests`, `failures`, `errors`) or in the
[report](#reports).

`@BehaveFeature(path, generateTest = false)` generates the interface only. Use it for a filter, manual hooks or
`parameterType { }`, and write the test yourself:

```kotlin
class CheckoutGherkinTest : FreeSpec({
    gherkin("features/checkout.feature", CheckoutStepsSpec.steps { CheckoutSteps() }, tags = "not @slow")
})
```

`gherkin(…)` also takes `retries`, `stepTimeoutMillis`, `scenarioAsTest = false` (one test per step) and a
`runScenario` block around each scenario.

## Scenario setup and state

- **Every scenario gets a new Steps object**, and its Background runs on the same object. Fields are the scenario's
  state; nothing carries over. The class therefore needs a constructor without required parameters.
- The object is made when a scenario starts. Reading `generatedTodoSteps` makes none.
- `ScenarioRunner` wraps each scenario (a UI test host, a transaction); `ScenarioHooks` runs before and after it.
  The Steps class implements them:

  ```kotlin
  @BehaveFeature("features/todo.feature")
  class TodoSteps : TodoStepsSpec, ScenarioRunner by DatabaseScenarioRunner()
  ```

- **They count only through a type the Steps class itself names**: the interface, a base class, or a mixin in its
  own supertype list. A `ScenarioRunner` on a mixin that is only inherited through the generated `*StepsSpec`
  compiles and is **never called**, without a warning.
- `@Retry(times = 2)` on the class, or `@flaky` / `@retry` on a scenario, gives failing scenarios more attempts.

## Sharing steps

The same step in two features of a module is an error until you choose:

| The bodies are | Use |
|---|---|
| the same | `@StepsMixin`: written once, inherited |
| different on purpose | `@DivergentStep` on the function in **every** class that has it |
| accidentally the same words | other words in one of the features |

When unsure, take the mixin.

```kotlin
@StepsMixin
interface SessionMixin {
    val session: AppSession                    // each Steps class provides its own

    suspend fun theAppIsStarted() { session.started = true }
    suspend fun iLogInAs(string: String) { session.currentUser = string }
}

@BehaveFeature("features/18a_settings.feature")
class SettingsSteps : SettingsStepsSpec {      // SettingsStepsSpec : SessionMixin, added by KSP
    override val session = AppSession()
    override suspend fun iChangeTheThemeTo(string: String) { /* … */ }
    override suspend fun theThemeIs(string: String) { /* … */ }
}
```

- A mixin function needs a **body** and the exact name and parameter types of the step. An abstract one is ignored.
- The Steps class does not have to list the mixin: KSP adds it to every spec whose feature uses one of its steps.
- Several mixins may declare the same `val session`; one `override` serves them all.
- A Steps class may override a mixin's step for its own feature. No annotation is needed.
- Two mixins may not declare the same function.

```kotlin
class WebSearchSteps : WebSearchStepsSpec {
    @DivergentStep
    override suspend fun theUserIsLoggedIn() { /* seed a cookie */ }
}

class MobileSearchSteps : MobileSearchStepsSpec {
    @DivergentStep
    override suspend fun theUserIsLoggedIn() { /* use the debug login */ }
}
```

Runnable: `ex18_shared_mixin`, `ex19_divergent_steps`.

## Tags and `@wip`

**`@wip` is a tag like any other: it is not skipped by default.** Scenarios are skipped only by a filter:

- in a test you write: `gherkin("features/todo.feature", steps, tags = "not @wip")`
- for a whole run: the `behave.tags` system property of the **test JVM**. The plugin does not forward a Gradle
  property to it; the build script does:

  ```kotlin
  tasks.withType<Test>().configureEach {
      providers.gradleProperty("behave.tags").orNull?.let { systemProperty("behave.tags", it) }
  }
  ```

  then `./gradlew test -Pbehave.tags="not @wip"`.

Expressions take `and`, `or`, `not` and parentheses. Tags do not change what is generated. When `@wip` is the right
answer to a failing scenario is a question for the `bdd` skill.

## What the build refuses

| Message | What to do |
|---|---|
| `Step 'iPick' ("When I pick …") is declared in this feature and 1 other` | [Share it](#sharing-steps), or use other words |
| `Step method '…' is declared by multiple @StepsMixin interfaces` | Keep it in one mixin, or rename one |
| `Data-table row class '…Row' is generated with conflicting columns` | Two features give one step different columns: same columns, or other words |
| `Inconsistent DataTable usage for step` | The step has a table in one scenario and none in another |
| `Feature file not found` | The path starts at the feature directory, not at the project |
| `Type mismatch in scenario`, `Numeric overflow`, `Invalid enum value`, `Invalid Duration literal` | A value in the feature does not fit the parameter |
| `Step '…' found outside any Scenario or Background` | Indent the step deeper than its `Scenario:` |
| `@BehaveFeature class … must implement …Spec` | Every-target mode: add the interface, or make the class `abstract` |
| `Unresolved reference: TodoStepsSpec` alone | KSP did not run on this compilation: wrong target, wrong source set, or a KSP error above |

At run time, `No step definition found for: "…"` nearly always means a bare value with a space.

## Gradle plugins

| Plugin | For |
|---|---|
| `id("io.mcol.kotlin-behave")` | Kotlin/JVM; or multiplatform with scenarios on **every target**, applied **after** `kotlin("multiplatform")` |
| `id("io.mcol.kotlin-behave.multiplatform")` | Multiplatform with KSP on **one host target** |

```kotlin
behave {
    featureDir = "src/commonTest/resources"
    kspHostTarget = "desktop"          // .multiplatform only; default "jvm"; before the kotlin { } block
    shareAcrossTargets = false         // .multiplatform only; false: scenarios and Steps on the host only
}
```

- **One host target**, `shareAcrossTargets = false`: Steps classes live in `<host>Test`. With `true` (the default)
  they live in `commonTest` and every target compiles the specs.
- **Every target**: Steps classes live in `commonTest`. `feature("features/e2e.feature", "androidInstrumentedTest")`
  limits a feature to the source sets named. An `abstract` Steps class gets a generated `<Class>Impl`.
- Others: `junitVintage`, `composeUiTests`, `alwaysRerunTests`, `behaveVersion`, `kotestVersion`, `xcTestSwiftDir`.
- Tasks: `behaveTest` (cached), `behaveTestFresh` (runs unchanged tests too; also `-Pbehave.rerunTests=true`),
  `behaveReport`, and `behaveLint` (unparseable features, step functions no feature uses).
- Do not add `outputs.upToDateWhen { false }` to KSP or test tasks.

All options: `docs/gradle-plugin.md`.

## Reports

Every test task writes `index.html`, `junit.xml` and `cucumber.json` to `build/reports/behave/<testTask>/`, also when
scenarios fail; the build prints the links. `index.html` shows the failing step with its error. An Android device
run's reports are under `build/outputs/connected_android_test_additional_output/`.

## One step at a time

For a tool that keeps a system running and takes steps one by one (a console, an editor, an agent). Tests of a
feature need none of it. All of it is in `io.mcol.behave.steps`, except the parser.

| Ask | Call |
|---|---|
| What would this step be called? | `suggestSignature("When I pick \"Rex\"").kotlin` |
| … when an outline also writes it bare? | `suggestSignature("When I pick \"Rex\"", alsoWrittenAs = listOf("When I pick <name>"))` |
| Which definition fits it? | `table.matching(step)`; nothing runs |
| Which steps are there? | `table.expressions()`: text, function, and the class or mixin with the body |
| Run it on this object | `table.runStep("Given the shelter has \"Rex\"", on = shelter)` |
| Run only a mixin's steps, on any object that has the mixin | `table.sharedBy(SessionMixin::class).runStep(step, on = app)` |
| Parse steps without a `Feature:` | `GherkinParser.parseSteps(text)`, tables and doc strings included |
| Which Examples row is this scenario? | `scenario.outlineRow` |

`table` is `generatedTodoSteps`. `runStep` answers with one of:

```kotlin
when (val result = generatedQuotingSteps.runStep(step, on = shelter)) {
    is StepResult.Passed -> result.ran.text
    is StepResult.Failed -> result.error              // what the step threw
    is StepResult.Undefined -> result.suggested.kotlin // the function to write
    is StepResult.Ambiguous -> result.candidates      // none ran: call again with candidate = …
}
```

It runs no hooks, no `ScenarioRunner` and no time limit: those belong to a scenario.

To search all features of a module, let KSP list the tables:

```kotlin
@StepIndex
object Console

val fitting = ConsoleStepIndex.tables.filter { it.definitions.matching(step).isNotEmpty() }
```

**Ask `suggestSignature`, never guess a name.** It knows the step's text only: a type that a Steps class sets with
`@Type`, `@BehaveType` or `@BehaveCast` is not in its answer, nor is a suffix from a name clash. After generation the
`*StepsSpec` has the last word.

Runnable: `ex33_one_step`. Reference: `docs/core.md`, "One step at a time".

## Checklist

- [ ] The spec was generated and read before the steps were written
- [ ] Every text variable of an outline is quoted
- [ ] A step used by two features is in a mixin, or marked `@DivergentStep` everywhere
- [ ] A `ScenarioRunner` or hook is on a type the Steps class names itself
- [ ] The test class was run by its full name, and its scenarios were seen in the result file
