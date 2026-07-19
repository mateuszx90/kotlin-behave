# Public API discipline + documentation — plan & backlog

Goal: a **deliberate, documented, tracked** public API for the published kotlin-behave
modules. Four levers, staged so nothing breaks mid-migration:

1. **Explicit API mode** — the compiler forces an explicit `public`/`internal` on every API
   declaration (+ explicit return types). *Warn first, error later.*
2. **Public-surface triage** — module by module, mark real API `public` and everything else
   `internal`. Driven by the explicit-API warnings.
3. **Dokka** — HTML API docs, aggregated at the root, with `reportUndocumented` as the KDoc
   worklist.
4. **Binary Compatibility Validator (BCV)** — dumps `api/*.api` text files committed to the
   repo; `apiCheck` then fails CI whenever the public ABI changes without an intentional
   `apiDump`. **Committed AFTER the surface migration** so the baseline reflects the intended
   API, not today's leaky one.

## Task backlog (ordered)

- [x] **T1 — Explicit API = WARNING** across the 6 library modules (`annotations`, `gherkin`,
  `core`, `kotest`, `ksp`, `gradle-plugin`; not `examples`). Non-breaking: surfaces every
  implicitly-public declaration as a build warning. `explicitApiWarning()`.
- [x] **T2 — Dokka 2.2.0 (DGPv2)** applied + aggregated at root (`dokka(project(...))` like
  Kover), HTML output, `reportUndocumented.set(true)`. CI uploads the docs artifact.
- [ ] **T3 — Public-surface triage, per module.** Walk each module's explicit-API warnings;
  mark `internal` what consumers/KSP-generated code never touch, `public` what they do. See
  the surface table below. One commit per module keeps diffs reviewable.
    - [x] `annotations` — all 8 annotations marked `public`; already fully KDoc'd → module is
      explicit-API-clean and documentation-complete.
    - [ ] `gherkin` (model + `ValueValidation` public; parser internals `internal`)
    - [ ] `core` (step DSL + runner entry points public; helpers/builders `internal`) ← biggest
    - [ ] `kotest` (`gherkin()` entry points public; glue `internal`)
    - [ ] `ksp` (only `SymbolProcessorProvider` public; processor `internal`)
    - [ ] `gradle-plugin` (`Plugin<Project>` + extension public; tasks/helpers `internal`)
- [ ] **T4 — KDoc every public declaration.** `reportUndocumented` (T2) is the worklist —
  document until it's clean. `annotations` is already fully documented. Consider
  `failOnWarning` once clean so gaps can't regress.
- [ ] **T5 — Flip explicit API to STRICT** (`explicitApi()` — errors) once T3 is done and the
  build is warning-clean. This is the permanent gate.
- [ ] **T6 — Wire BCV 0.18.1.** Apply `org.jetbrains.kotlinx.binary-compatibility-validator`,
  run `./gradlew apiDump`, commit the generated `api/*.api` files, then wire `apiCheck` into
  `check`/CI. Do this LAST so the committed baseline is the migrated (intended) API.

## Recommended public surface (the "what to expose" decision)

| Module | Keep `public` | Make `internal` |
|---|---|---|
| `annotations` | all annotations (consumers apply them) | — |
| `gherkin` | Gherkin model types, `ValueValidation` (KSP-generated code calls it at runtime), the public parser entry point | tokenizer/parser internals, helpers |
| `core` | the step DSL, `GherkinRunner`/runner entry points, `FeatureRegistry` (generated `install()` calls it) | builders, formatters, private state |
| `kotest` | the `gherkin(...)` integration functions + any hook/runner interfaces consumers implement | adapter glue |
| `ksp` | `SymbolProcessorProvider` impl (service-loaded) | the processor, generators, poet helpers |
| `gradle-plugin` | `KotlinBehavePlugin` + its DSL extension | task classes, helpers |

Confirm the borderline calls (esp. what KSP-generated code references at runtime — those MUST
stay public) against real call sites before flipping to strict.

## Commands

```bash
./gradlew build                 # warn-mode: explicit-API + reportUndocumented warnings
./gradlew dokkaGenerate         # aggregated HTML docs → build/dokka/html/index.html
./gradlew apiDump               # (after T6) writes api/*.api — commit these
./gradlew apiCheck              # (after T6) fails if public ABI drifted from the committed dump
```

## Status
T1 + T2 done this session (warm mode + Dokka). T3–T6 are the migration proper — pick up per
the checklist above; each module's triage is an independent, reviewable commit.
