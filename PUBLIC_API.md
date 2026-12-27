# Public API

The public declarations of every published module. The KDoc has the details: `./gradlew dokkaGenerate`
writes it to `build/dokka/html`. Guides: [README](README.md), [docs](docs/).

Everything here is `public` in the source. The build runs with explicit API mode as a warning; CI turns
it into an error. There is no binary-compatibility dump (`apiCheck`) yet.

## `:annotations` — `io.mcol.behave.annotations`

Source retention: nothing reaches the runtime.

| Annotation | On | Purpose |
|---|---|---|
| `@BehaveFeature(path, generateTest = true, …)` | class | Generates the `*StepsSpec`, the `generated*Steps` table and the test class of a feature |
| `@StepsMixin` | interface | Step bodies shared by several features |
| `@DivergentStep` | function | The same step has a body of its own in every feature, on purpose |
| `@Retry(times = 1)` | class | Extra attempts for a failing scenario |
| `@Type(type)`, `@TypeConverter` | parameter, function | A step value arrives as a domain type |
| `@BehaveType(placeholder, type, fields)` | class | Maps placeholders or table columns to a type |
| `@BehaveCast` | parameter | Truncates decimal values to an `Int` parameter |
| `@StepIndex` | class | Generates `<Class>StepIndex.tables`, every step table of the compilation |

## `:gherkin` — `io.mcol.behave.gherkin`

| Declaration | Purpose |
|---|---|
| `StepSignature(expression, name, parameters)`, `.kotlin`, `.call`, `StepSignature.of(…)` | The function a step is generated as. The processor uses it |
| `StepValue.allOf(text, …)` | The values of a step, as the parameters of its function |
| `StepExpressions.of(text, …)` | The expression a step is matched by |
| `StepParameters.parse` / `ofRows` / `ofScenario`, `StepParameter`, `StepParameterKind` | The values of a step for an editor, with their `range` in the text |
| `GherkinExamples.columnValues(scenarioText, column)` | The values of one Examples column |
| `MethodNameGenerator`, `GherkinTypes`, `ScenarioTestNames` | Names and types, as generated |
| `ValueValidation` | Checks and conversions the build and the runtime share |
| `FeatureFileParser` (JVM) | Build-time parser: keeps `<variables>`, collects all errors |
| `GherkinI18n`, `GherkinDialect` | Translated keywords |
| `GherkinTable`, `GherkinTableSplitter`, `TypedTable` and its columns | Tables; see [Type-safe tables](TYPE_SAFE_TABLES_SETUP.md) |

## `:core`

`io.mcol.behave.steps`:

| Declaration | Purpose |
|---|---|
| `steps(factory) { … }`, `StepBuilder`, `StepDefinitions` | A step table written by hand: `Given`/`When`/`Then`, hooks, `parameterType` |
| `StepDefinitions.runStep(step, on, candidate)` → `StepResult` (`Passed`, `Failed`, `Undefined`, `Ambiguous`) | Runs one step without a scenario |
| `StepDefinitions.expressions()`, `.matching(step)` → `StepExpression` | What the table holds, and what fits a step |
| `StepDefinitions.sharedBy(mixin)` | The steps of one `@StepsMixin`, for any object that has it |
| `suggestSignature(step, alsoWrittenAs)` → `StepSignature` | The function KSP would generate |
| `StepTable(stepsClass, spec) { … }` | One entry of a `@StepIndex` |
| `DeclaredStep`, `StepTarget`, `StepBuilder.step(…)` | Used by generated tables |
| `ScenarioRunner`, `BeforeScenario`, `AfterScenario`, `ScenarioHooks`, `ScenarioInfo` | Setup and cleanup of a scenario, implemented by a Steps class |

`io.mcol.behave.parser`: `GherkinParser.parse(text)` and `GherkinParser.parseSteps(text, after)`.

`io.mcol.behave.model`: `Feature`, `Background`, `Scenario` (with `outlineRow: OutlineRow?`), `Step`,
`DataTable`, `Keyword`.

`io.mcol.behave.runner`:

| Declaration | Purpose |
|---|---|
| `gherkin(path, steps, tags, retries, stepTimeoutMillis)`, and with `runScenario` | Runs a feature, throws when a scenario fails |
| `GherkinRunner`, `RunResult`, `ScenarioResult` (with `durationMillis`) | The same, with the results |
| `GherkinScenarioTests` | One scenario by index, for generated `kotlin.test` classes |
| `loadFeature(path)`, `FeatureRegistry` | Where the feature text comes from |
| `BehaveReports`, `HtmlReport`, `JUnitXmlReport`, `CucumberJsonReport` | The report files and their renderers |
| `parseTagFilter`, `TagFilter` | Tag expressions |

`io.mcol.behave.types`: `Params`, `TypeRegistry`.

## `:kotest` — `io.mcol.behave.kotest`

`FreeSpec.gherkin(path, steps, …)`, one test per scenario or per step, and the overload with `runScenario`.

## `:junit4` — `io.mcol.behave.junit4`

`GherkinJUnit4Test` and `GherkinJUnit4Runner`: a feature as a JUnit 4 class. See [JUnit 4](docs/junit4.md).

## `:gradle-plugin` — `io.mcol.behave.gradle`

Plugins `io.mcol.kotlin-behave` and `io.mcol.kotlin-behave.multiplatform`, and `BehaveExtension`, the
`behave { }` block. See [Gradle plugins](docs/gradle-plugin.md).

## `:ksp` — `io.mcol.behave.ksp`

Added to a `ksp…` configuration, not called from code. Its options are in
[KSP Code Generation](docs/ksp.md#processor-option-reference). What it generates for `LoginSteps`:
`LoginStepsSpec` (with one `…Row` class per data table), `generatedLoginSteps` and `LoginGherkinTest`; for an
abstract class also `LoginStepsImpl`; for `@StepIndex object Tool`, `ToolStepIndex`.
