# kotlin-behave Gradle plugin migration plan

Goal: replace every hand-rolled kotlin-behave build wiring in the `one-code-man` monorepo with a
single convention plugin per module, so KSP + kotest + behave deps + feature-dir inputs +
JUnit-platform test setup live in **one** place (`io.mcol.behave.gradle.*`) instead of being copied
into each `build.gradle.kts` / build-logic convention plugin.

## Plugins

| Plugin id | For | Applies |
|---|---|---|
| `io.mcol.kotlin-behave` | pure **JVM** modules (Kotlin/JVM) | kotlin.jvm + KSP, testImpl deps, ksp args, JUnit platform |
| `io.mcol.kotlin-behave.multiplatform` | **KMP** modules | KSP + kotest MP plugin, source-set deps, ksp args, JUnit platform |

### Multiplatform plugin knobs (`behave { }`)
- `featureDir` — default `src/commonTest/resources` (sharing) or `src/<host>Test/resources` (non-sharing).
- `behaveVersion` = `0.1.0-SNAPSHOT`, `kotestVersion` = `6.1.11`.
- `kspHostTarget` — the KMP target that runs KSP + JUnit-platform tests. `"jvm"` (default) or `"desktop"`.
- `shareAcrossTargets` — `true`: share generated `*StepsSpec`/`*GherkinTest` into `commonTest` so every
  target runs the BDD suite (sorban). `false`: keep them on the host test source set so only the host
  runs it (Tetris / sudoku / mobile).

## Consumer patterns discovered

| Group | Build | Pattern | Host | Share | Feature dir | Consumes kotlin-behave via |
|---|---|---|---|---|---|---|
| **sorban** (`opensource/sorban`) | KMP | full multiplatform | jvm | ✅ | `src/commonTest/resources` | mavenLocal | 
| **Tetris** (`opensource/Tetris`) | KMP | jvmTest-only | jvm | ❌ | `src/jvmTest/resources` | includeBuild substitution |
| **bdd-sudoku-example** | KMP | jvmTest-only | jvm | ❌ | `src/jvmTest/resources` | includeBuild substitution |
| **mobile/** (12 features + 4 apps) | KMP | desktopTest-only | desktop | ❌ | `src/commonTest/resources` | composite build-logic + includeBuild |
| **backend/** (4 apps + libs) | JVM | test source set | jvm | n/a | `src/test/resources` | composite build-logic + includeBuild |

**Consumption model is the hard part.** Only sorban uses mavenLocal. The rest consume kotlin-behave as
an **included build** with dependency substitution (`io.mcol.kotlin-behave:*` → `project(":*")`). For
those, the plugin **marker** must resolve from the same included build, i.e. move the include into
`pluginManagement { includeBuild("<path>/kotlin-behave") }` (which serves BOTH plugins and library
substitution) and drop the separate top-level `includeBuild`. Do NOT include the same build at two
nesting levels — Gradle hangs at ~60% configuration (see root CLAUDE.md).

## Phases (each committed + verified independently)

- [x] **P0 — Plugin foundation.** `io.mcol.kotlin-behave.multiplatform` (sharing mode) + migrate sorban.
      Verified: 10 scenarios green on jvm/js/wasmJs/ios. Commits: kotlin-behave `0e6fb70`, monorepo `a5563fbc`.
- [x] **P1 — Non-sharing mode.** `shareAcrossTargets` added; deps/features on the host test source set,
      no commonTest sharing/dependsOn. All flag-dependent wiring in afterEvaluate (KMP realizes source
      sets before `behave { }` runs). kotlin-dsl LV pinned to 2.0 for composite compile. Commit `263380f`.
- [x] **P2 — bdd-sudoku-example.** Plugin from mavenLocal marker; runtime artifacts from source via
      includeBuild substitution. Verified 45 scenarios. Commit `dfeef92`.
- [x] **P3 — Tetris.** Same model (ios targets, BDD jvm-only). **Unblocked a pre-existing kotlin-behave
      bug**: a @StepsMixin step with a `@Type`-converted param (`Item`) never matched (FQN vs simple
      name) → false divergence across 8 features. Fixed in ksp (`e9aa158`) + repro test. Verified 101
      tests. Commit `f66c735d`.
- [x] **P4 — backend.** `backend.service` + `backend.spring-library` now apply `io.mcol.kotlin-behave`
      (kotest-assertions-core kept — the plugin only wires the engine + runner). The JVM plugin's
      `kotlin.jvm` apply is idempotent alongside Spring's: no clash, no divergence.
      **Composite gotcha:** `mavenLocal()` in `build-logic`'s own settings/build repositories is NOT
      enough — a composite resolves an included build's external transitive dependencies against the
      **consuming** build's `pluginManagement.repositories`, so `backend/settings.gradle.kts` needs
      `mavenLocal()` too (otherwise: "Could not find io.mcol.kotlin-behave.gradle.plugin").
      Verified: tetris/word-trainer/sudoku `test` green, `backend testClasses` compiles all modules,
      and cook-book (spring-service → spring-library, 23 features / Testcontainers) is **163/163 green,
      byte-for-byte the pre-migration baseline**. Note the archetype modules (`modules/*`) have no test
      sources yet, so spring-library's behave wiring is exercised through cook-book only.
- [x] **P5 — mobile feature modules.** All 13 `features/*/presentation` modules now apply
      `io.mcol.kotlin-behave.multiplatform` with
      `behave { kspHostTarget = "desktop"; shareAcrossTargets = false; featureDir = "src/commonTest/resources" }`
      (features in commonTest, steps + generated specs on the desktop host). ~15 lines of duplicated
      wiring per module removed; the dead `libs.kotlin.behave` commonTest dependency is gone from the
      `base.feature` / `compose.base` conventions (only the two app modules use behave in commonTest,
      and they declare it themselves). `mavenLocal()` added to mobile's `pluginManagement.repositories`.
      Verified against a pre-migration baseline: **437 tests, 0 failures, per-module counts identical**,
      from clean `build/generated/ksp` dirs, with every `kspTestKotlinDesktop` actually executing.

      **Unblocked two kotlin-behave plugin bugs, both silent** (regression tests added, each confirmed
      to fail without its fix):
      1. *`kspHostTarget` was never honoured.* The processor was attached via
         `configurations.matching { it.name == kspConfig() }`, whose predicate Gradle evaluates as each
         configuration is realized. Mobile's KMP targets come from convention plugins applied **before**
         this one, so `kspDesktopTest` already existed and was tested against the DEFAULT host (`jvm`) —
         never matched, processor never added, `kspTestKotlinDesktop` permanently SKIPPED. This is a
         **false green**: previously-generated specs still compile and pass, so only a clean build
         reveals it. Now every `ksp<Target>Test` gets a *provider* dependency that yields the
         coordinate only for the final host (declared at configuration time, decided at resolution).
      2. *An explicit `featureDir` equal to the default was discarded.* Non-sharing mode re-defaults the
         feature dir to the host test source set and detected "unset" by comparing against the default
         value — so mobile's explicit `src/commonTest/resources` was overridden to
         `src/desktopTest/resources`, which does not exist. Now tracked by assignment, not by value.

- [ ] **P5b — `apps/cook-book/composeApp` (and `apps/wordTrainer/composeApp`).** NOT migrated; still on
      the hand-rolled wiring, which works. These are the *sharing* pattern with `kspHostTarget = "desktop"`
      (44 step files in commonTest), so on paper they fit `shareAcrossTargets = true` — but they also hold
      plain `kotlin.test.Test` unit tests in commonTest, and that is the blocker:

      > Kotlin resolves `kotlin.test.Test` — an `expect` annotation — from the **framework variant**
      > (`kotlin-test-junit5`), which it selects in its own `afterEvaluate`. The plugin contributes its
      > source-set dependencies from a *later* `afterEvaluate`, so any `kotlin-test` it adds is never
      > rewritten and `import kotlin.test.Test` stops resolving (20 compile errors; assertion functions
      > still resolve, which makes it look unrelated). Switching the plugin to `kotlin("test")` was tried
      > and does **not** help — the timing, not the coordinate, is the problem.

      The feature modules are unaffected because their commonTest holds only kotest specs. Migrating these
      two needs the plugin to contribute source-set dependencies at configuration time rather than in
      `afterEvaluate` — a real change to the plugin's structure, not a consumer tweak. Also note both
      declare a dead `kspAndroidTest` processor (neither has androidTest sources).

## Risks / watch-outs
- Composite plugin resolution: adding `pluginManagement.includeBuild` while a top-level `includeBuild`
  of the same build remains → configuration hang. Replace, don't duplicate.
- **`mavenLocal()` belongs in the CONSUMING build's `pluginManagement.repositories`.** When a
  build-logic included build depends on the published plugin marker, Gradle resolves that external
  transitive against the consumer's repositories, not build-logic's own (P4).
- mobile/backend use fat `libs.kotlin.behave` (=`:core`) + separate annotations/kotest/ksp; the plugin
  adds the separate modules — keep versions/coordinates aligned so substitution still matches.
- Backend modules already apply kotlin.jvm via Spring; the JVM plugin's `apply("kotlin.jvm")` is
  idempotent but verify no double-application error.
- KSP processor dependency must be added at configuration time (as the `ksp<Host>Test` config is
  realized), never in `afterEvaluate` — otherwise KSP sees an empty processor classpath and skips.
- Every product-build module change needs its own verified build (safe-commit runs full desktop build+test).
- **A green build does not prove KSP ran.** If the processor is missing, KSP prints `SKIPPED` and the
  previously-generated specs still compile and pass. Always verify a migrated module after
  `rm -rf build/generated/ksp`, and check the `kspTestKotlin<Host>` task actually executed.
- **The plugin adds its source-set dependencies in `afterEvaluate`**, which is too late for Kotlin's
  `kotlin-test` framework-variant selection. Consumers with plain `kotlin.test.Test` tests in a shared
  test source set must keep declaring kotlin-test (and the JUnit5 runner) in their own `kotlin { }` DSL.
