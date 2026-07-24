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
- [ ] **P1 — Non-sharing mode.** Add `shareAcrossTargets` to the MP plugin; deps/features on the host test
      source set, no commonTest sharing, no cross-target dependsOn. Republish to mavenLocal.
- [ ] **P2 — bdd-sudoku-example.** Proof of composite plugin resolution + non-sharing mode.
      `pluginManagement { includeBuild("../kotlin-behave") }`; build.gradle → `behave { shareAcrossTargets = false }`.
      Verify: `./gradlew jvmTest`.
- [ ] **P3 — Tetris.** Same as P2 (has ios targets but BDD stays jvm-only). Verify `./gradlew jvmTest`.
- [ ] **P4 — backend.** Point `backend.spring-library` + `backend.service` build-logic at the JVM plugin
      `io.mcol.kotlin-behave` (keep kotest-assertions-core, which the plugin doesn't add). Verify one
      app's `./gradlew test`.
- [ ] **P5 — mobile.** Replace behave wiring in `base.feature` (and `common.app`) build-logic with the MP
      plugin, `behave { kspHostTarget = "desktop"; shareAcrossTargets = false }`. Highest risk (fragile
      composite; slow desktop build+test). Verify one feature module `:features:<x>:presentation:desktopTest`.

## Risks / watch-outs
- Composite plugin resolution: adding `pluginManagement.includeBuild` while a top-level `includeBuild`
  of the same build remains → configuration hang. Replace, don't duplicate.
- mobile/backend use fat `libs.kotlin.behave` (=`:core`) + separate annotations/kotest/ksp; the plugin
  adds the separate modules — keep versions/coordinates aligned so substitution still matches.
- Backend modules already apply kotlin.jvm via Spring; the JVM plugin's `apply("kotlin.jvm")` is
  idempotent but verify no double-application error.
- KSP processor dependency must be added at configuration time (as the `ksp<Host>Test` config is
  realized), never in `afterEvaluate` — otherwise KSP sees an empty processor classpath and skips.
- Every product-build module change needs its own verified build (safe-commit runs full desktop build+test).
