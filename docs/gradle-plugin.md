# Gradle plugins

[← Back to README](../README.md)

Two plugins wire a module for kotlin-behave: KSP, the artifacts, the test runner, the feature
directory as an input, and the reports. Both read the same `behave { }` block.

- [Which plugin](#which-plugin)
- [Options](#options)
- [Limiting where a feature runs](#limiting-where-a-feature-runs)
- [Tasks](#tasks)
- [Cached and fresh test runs](#cached-and-fresh-test-runs)
- [What each target runs](#what-each-target-runs)

---

## Which plugin

| Plugin | Module | KSP runs | Scenarios run |
|---|---|---|---|
| `io.mcol.kotlin-behave` | Kotlin/JVM | in `kspTestKotlin` | in `test`, on Kotest |
| `io.mcol.kotlin-behave`, applied **after** `kotlin("multiplatform")` | Multiplatform, every target | in every target's test compilation | on every target, each with its own runner |
| `io.mcol.kotlin-behave.multiplatform` | Multiplatform, one host target | once, on `kspHostTarget` | on the host only, or as shared Kotest specs on every target |

Setup of each: [README](../README.md#setup).

## Options

```kotlin
behave {
    featureDir = "src/commonTest/resources"
    kspHostTarget = "desktop"
    shareAcrossTargets = false
}
```

| Option | Default | Applies to | Meaning |
|---|---|---|---|
| `featureDir` | `src/test/resources` (JVM), `src/commonTest/resources` (multiplatform) | all | Where the `.feature` files are, relative to the project. `@BehaveFeature` paths start here |
| `behaveVersion` | the plugin's own | all | Version of the `io.mcol.kotlin-behave:*` artifacts |
| `kotestVersion` | the version the library is built with | all | Version of the Kotest engine and JUnit 5 runner |
| `alwaysRerunTests` | `false` | all | Run test tasks even when nothing changed |
| `junitVintage` | on in every-target mode, off elsewhere | all | Keep the module's JUnit 3/4 tests running on the JUnit Platform |
| `kspHostTarget` | `"jvm"` | `.multiplatform` | The one target KSP runs on. Set it before the `kotlin { }` block |
| `shareAcrossTargets` | `true` | `.multiplatform` | `true`: the generated specs go to `commonTest` and every target compiles them. `false`: they stay in the host's test source set, and `featureDir` defaults to `src/<host>Test/resources` |
| `feature(path, sourceSets…)` | every source set | every-target | Runs a feature only in the source sets named |
| `composeUiTests` | `true` | every-target, with `org.jetbrains.compose` | Wires the Compose UI test stack |
| `xcTestSwiftDir`, `xcTestModule`, `xcTestTag` | off, —, `"@e2e"` | every-target, Kotlin/Native | Swift XCTest classes: [XCUITest](kotest.md#end-to-end-through-xcuitest) |

The processor's own options (`behave.runner`, `behave.embedFeatures`, …), which the plugins set for
you, are in [KSP Code Generation](ksp.md#processor-option-reference).

## Limiting where a feature runs

```kotlin
behave {
    feature("features/e2e.feature", "androidInstrumentedTest", "iosSimulatorArm64Test")
}
```

Every other test compilation generates no test class for the feature. The path is written as in
`@BehaveFeature`. A feature that is not listed runs everywhere. Source-set names are
`<target>Test`, and for an Android target `androidUnitTest` and `androidInstrumentedTest`.

## Tasks

| Task | What it does |
|---|---|
| `behaveTest` | Runs the module's `Test` tasks; Gradle skips what did not change |
| `behaveTestFresh` | Runs them all, up to date or not |
| `behaveReport` | Prints the links of the HTML reports. Runs by itself after every test task, a failed one too |
| `behaveLint` | Parses every `.feature`, fails on one that cannot be parsed, and lists step functions no feature uses. Only with `io.mcol.kotlin-behave` |

## Cached and fresh test runs

The feature directory is an input of the KSP task, so editing a `.feature` generates, compiles and runs
again without `outputs.upToDateWhen { false }`. To run unchanged tests anyway, from the strongest:

1. `-Pbehave.rerunTests=true` (or `false`) for one invocation
2. `./gradlew behaveTestFresh`, or `behaveTest` for the cached run
3. `behave { alwaysRerunTests = true }` in the build script

## What each target runs

In every-target mode the generated test class fits the target:

| Test compilation | `behave.runner` | Generated class | Feature text |
|---|---|---|---|
| JVM, Android unit tests | `kotest` | Kotest `FreeSpec` | embedded |
| Android instrumented tests | `junit4` | `@RunWith(GherkinJUnit4Runner::class)`, see [JUnit 4](junit4.md) | embedded |
| Kotlin/Native | `kotlin-test` | one `@Test` per scenario, see [Kotlin/Native](kotest.md#kotlinnative-ios-simulator-macos-and-linux-hosts) | embedded |
| JS, Wasm | `kotest` | Kotest `FreeSpec` | embedded |

All of them carry the same name: `LoginSteps` gives `LoginGherkinTest`.
