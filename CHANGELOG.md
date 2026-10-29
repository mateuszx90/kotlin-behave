# Changelog

All notable changes to kotlin-behave will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## Unreleased

### Added

- `io.mcol.behave.gherkin.StepParameters` — finds the value tokens in a step (quoted literals,
  Scenario Outline `<variables>`, number literals) with their positions and Kotlin types, plus
  `GherkinExamples.columnValues` for reading an Examples column out of raw scenario text.

  Extracted from the IntelliJ plugin, which had grown **two** private copies of the same scan.
  They had already drifted: only one recognised decimals, so `3.14` was labelled `Double` by the
  parameter inlays while the step-value annotator saw no number there at all. Both now call this
  API, so a hint, a validation and a generated signature cannot disagree about what a parameter is.

## [Unreleased]

### Added
- Initial public API surface definition (T3: explicit-API mode for all 6 modules)
- Maven Central publishing support via Sonatype
- GPG signing for release artifacts
- Automated release workflow
- Explicit-API enforcement in CI

### Changed
- All public declarations now explicitly marked `public`
- All internal declarations now explicitly marked `internal`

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
