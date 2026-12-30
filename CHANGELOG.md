# Changelog

All notable changes to kotlin-behave will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Behaviour change to check when you update

- **A step table makes its first Steps object on first use, not when the table is built.** `generatedLoginSteps` no
  longer calls `LoginSteps()` by being read; the object is made when a scenario starts, or when `StepBuilder.ctx` is
  first used. Code that relied on a constructor or `init` block running as soon as the table exists has to do that work
  itself. Scenarios are not affected: each still gets a new object.

### Added

- **One step at a time**, for tools that keep a system running: `StepDefinitions.runStep` with `StepResult`,
  `matching`, `expressions`, `sharedBy(mixin)`, `suggestSignature`, `GherkinParser.parseSteps`, and
  `Scenario.outlineRow` (which Examples row a scenario was made from)
- **`@StepIndex`**: KSP lists the step tables of a compilation in one object. A generated table also names each step's
  function and the `@StepsMixin` that holds its body
- **Every-target mode** of `io.mcol.kotlin-behave`: applied after `org.jetbrains.kotlin.multiplatform`, it runs the
  scenarios in every target's own test compilation, with the `*StepsSpec` interfaces generated once into `commonTest`.
  `io.mcol.kotlin-behave.multiplatform` runs them from one host target
- **Runner flavours** (`behave.runner`): `kotest` (default), `junit4` (Android devices, in the new `:junit4` module) and
  `kotlin-test` (Kotlin/Native), plus Swift XCTest classes (`behave { xcTestSwiftDir }`)
- `behave { }` options `feature(path, sourceSets…)`, `junitVintage`, `composeUiTests`, `alwaysRerunTests`; the tasks
  `behaveTest`, `behaveTestFresh` and `behaveReport`
- **Reports** in HTML, JUnit XML and Cucumber JSON for every test task
- An abstract `@BehaveFeature` class gets a generated concrete `<Class>Impl`
- The feature text is embedded in generated Kotest classes; `behave.embedFeatures=false` turns it off
- `StepSignature`, `StepValue` and `StepExpressions` in `:gherkin`: the one place that says what a step is generated as
- `StepParameters`, `GherkinExamples.columnValues`, and `description` and `comments` on `Feature` and `Scenario`, for editors
- Type-safe tables: `TypedTable` with typed columns
- `wasmJs` target of `:annotations`, `:gherkin`, `:core` and `:kotest`
- `skills/kotlin-behave`: a skill about the library for AI coding agents, to load with `skills/bdd`
- Publishing setup for Maven Central, Dokka API docs, coverage report, JMH benchmarks

### Changed

- One step written quoted in one place and as a bare outline variable in another (`I pick "Rex"`, `I pick <name>`) is
  matched by the anonymous `{}`, which takes both. A value that is always quoted stays `{string}`, one that is always
  bare stays `{word}`. Before, the bare rows of such a step matched nothing
- `ScenarioRunner` and the scenario hooks count when they come from any supertype the Steps class names; before, only
  an interface listed on the class itself did
- `{float}` and `{double}` match Cucumber's float spellings (`.5`, `+1.5`, `1e3`). An Examples column is typed by the
  matcher's own patterns, so a `+5` column is `Double` (was `Int`, which could not match) and `NaN`, `Infinity` and `5d`
  stay `String`. The signature of a step changes only for such columns
- A quoted literal whose text is a placeholder name (`"int"`) is a `String` in `StepParameters`, as in the generated code
- Kotest 6.2.2 is the default `kotestVersion` of the Gradle plugins, the version the library is built with
- JVM classes are compiled for Java 21
- Every declaration has an explicit visibility

### Fixed

- Backslashes and dollar signs in a step's text are escaped in the generated code
- A mixin step with a `@Type` parameter or a data table is recognised as the mixin's
- Two features sharing a data-table step no longer generate its row class twice
- The Gradle plugin honours `kspHostTarget` and an explicit `featureDir`

## [1.0.0] - 2026-07-19

### Added
- **annotations** module: Publicly exported marker annotations for BDD framework integration
  - `@BehaveFeature` for feature file discovery
  - `@StepsMixin` for step definition sharing
  - `@DivergentStep` for intentional step divergence

- **gherkin** module: Gherkin parsing and validation
  - `Feature`, `Scenario`, `Step`, `Example`, `Tag` model classes
  - `ValueValidation` runtime value checker (shared with KSP)
  - `FeatureFileParser` for build-time parsing
  - `GherkinDialects` for i18n support

- **core** module: BDD execution framework
  - Step DSL: `Given`, `When`, `Then`, `And`, `But` functions
  - `GherkinRunner` for executing feature files
  - `FeatureRegistry` for feature file registration
  - `ScenarioResult`, `RunResult` for test reporting
  - Hook system: `Before`, `After`, `BeforeAll`, `AfterAll`, `BeforeStep`, `AfterStep`
  - Tag filtering and scenario retry logic

- **kotest** module: Integration with Kotest test framework
  - `gherkin()` function for FreeSpec integration (2 overloads)
  - Per-scenario runner support for UI test composition

- **ksp** module: KSP annotation processor
  - `BehaveProcessorProvider` for step definition code generation
  - KSP integration for build-time step validation

- **gradle-plugin** module: Gradle plugin for build automation
  - `KotlinBehavePlugin` for feature file discovery and registration
  - Extension configuration for customizing behavior
  - Task definitions for feature compilation

### Fixed
- Explicit API surface is now properly enforced across all modules
- All 260+ API visibility warnings resolved

### Security
- GPG-signed releases via Sonatype
- Automated release process with no manual publishing steps

### Documentation
- Aggregated KDoc/Javadoc via Dokka
- Source code included in Maven Central artifacts
- License compliance reporting

---

## How to release

1. Update version numbers in all `build.gradle.kts` files
2. Update `CHANGELOG.md` with release notes
3. Commit changes: `git commit -am "chore: release v1.0.0"`
4. Create and push tag: `git tag v1.0.0 && git push origin v1.0.0`
5. Create GitHub release from the tag
6. Automated workflow publishes to Maven Central staging → auto-releases

## Sonatype Prerequisites

Before first release, set up GitHub Secrets:

- `SONATYPE_USERNAME` — Sonatype JIRA account username
- `SONATYPE_PASSWORD` — Sonatype JIRA account password
- `GPG_PRIVATE_KEY` — GPG private key (base64-encoded)
- `GPG_PASSPHRASE` — GPG key passphrase
- `SIGNING_KEY_ID` — GPG key ID (last 8 hex digits)
- `SIGNING_PASSWORD` — GPG passphrase (same as GPG_PASSPHRASE)
- `SIGNING_SECRET_KEY_RING_FILE` — Base64-encoded GPG secret key ring (optional, for in-memory import)

See [GitHub GPG import docs](https://github.com/crazy-max/ghaction-import-gpg) for details.
