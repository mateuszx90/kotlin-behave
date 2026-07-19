# Public API Migration Progress Tracker

**Plan:** PUBLIC_API_PLAN.md (4 stages, 6 tasks)  
**Current:** T3 in progress — marking every declaration as `public` or `internal`  
**Last Updated:** 2026-07-19  
**Warnings Remaining:** ~260 (per explicit-API mode)

---

## 🎯 Task Status Overview

| Task | Name | Status | Depends | Est. Time |
|------|------|--------|---------|-----------|
| **T1** | Explicit API WARNING mode | ✅ Done | — | 1h |
| **T2** | Dokka 2.2.0 + aggregation | ✅ Done | T1 | 2h |
| **T3** | Public-surface triage (per-module) | 🟡 In Progress | T1, T2 | 4-6h |
| **T4** | KDoc every public declaration | ⏳ Blocked | T3 | 3-4h |
| **T5** | Flip to explicit-API STRICT | ⏳ Blocked | T3 | 0.5h |
| **T6** | Binary Compatibility Validator | ⏳ Blocked | T3, T5 | 1h |

---

## 📊 T3 Progress — Per Module

Module triage: walk each module's warnings, mark declarations as `public` (API) or `internal` (impl).

### ✅ Module: `annotations`
**Status:** Complete (0 warnings)  
**Public Surface:** 8 annotations + ApiError interface  
**Documentation:** 100% complete  
**Notes:** Already fully API'd and KDoc'd in earlier session

### 📋 Module: `gherkin`
**Status:** ⏳ TODO (est. 50-70 warnings)  
**Public Surface to Mark:**
- `GherkinModel`, `Feature`, `Scenario`, `Step`, `Tag` (data classes) → `public`
- `ValueValidation` (runtime validation, used by KSP-generated code) → `public`
- `GherkinParser` (public entry point) → `public`
- `tokenize()`, `parse()` public functions → `public`

**Internal to Mark:**
- Tokenizer internals, parser state machines → `internal`
- Helper builders, formatters → `internal`
- Private data classes, utilities → `internal`

**Effort:** Medium (parser has few public callers, most is internal logic)

### 📋 Module: `core`
**Status:** ⏳ TODO (est. 80-120 warnings — largest module)  
**Public Surface to Mark:**
- Step DSL (Given/When/Then/And/But functions) → `public`
- `GherkinRunner`, `FeatureRegistry` → `public`
- Runner entry points (`run()`, `runAll()`) → `public`
- Step implementation interfaces (if consumers override) → `public`

**Internal to Mark:**
- Step builders, internal state → `internal`
- Formatter, reporter implementations → `internal`
- Helper utilities → `internal`

**Effort:** High (largest surface, many interdependencies)

### 📋 Module: `kotest`
**Status:** ⏳ TODO (est. 30-50 warnings)  
**Public Surface to Mark:**
- `gherkin(...)` integration functions → `public`
- Any hook/runner interfaces consumers implement → `public`

**Internal to Mark:**
- Adapter glue, test wiring helpers → `internal`

**Effort:** Low-Medium (adapter module, simpler scope)

### 📋 Module: `ksp`
**Status:** ⏳ TODO (est. 20-40 warnings)  
**Public Surface to Mark:**
- `SymbolProcessorProvider` impl (service-loaded by Gradle) → `public`

**Internal to Mark:**
- Processor implementation, code generators → `internal`
- KotlinPoet helpers, symbol utilities → `internal`

**Effort:** Low (processor is mostly internal; only provider is public API)

### 📋 Module: `gradle-plugin`
**Status:** ⏳ TODO (est. 10-30 warnings)  
**Public Surface to Mark:**
- `KotlinBehavePlugin` (plugin class) → `public`
- DSL extension/configuration classes → `public`

**Internal to Mark:**
- Task implementations, helpers → `internal`

**Effort:** Low (plugin is simple; mostly configuration)

---

## 🔨 How to Fix Warnings

Each warning looks like:
```
src/main/kotlin/io/mcol/behave/core/Runner.kt:42: warning: public declaration without explicit visibility modifier
suspend fun runFeature(feature: Feature): Result {
```

### Fix Pattern:

```kotlin
// ❌ Before (implicit public):
suspend fun runFeature(feature: Feature): Result {

// ✅ After (explicit):
public suspend fun runFeature(feature: Feature): Result {

// Or internal if it's not part of the public API:
internal suspend fun runFeature(feature: Feature): Result {
```

### Decision Rule:

- **Mark `public`** if:
  - Consumers (library users or KSP-generated code) call/reference it at runtime
  - It's in the decision table above
  - It's documented or has examples in the tests

- **Mark `internal`** if:
  - It's used only within the module
  - It's a helper, builder, or implementation detail
  - Removing it wouldn't break external code

---

## 📖 Documentation Checklist (T4)

Once T3 is done, add KDoc to every public declaration:

```kotlin
/**
 * Runs all features in the registry and returns results.
 * 
 * @return test results aggregated by feature
 * @throws IllegalStateException if the registry is empty
 */
public suspend fun runAllFeatures(): List<FeatureResult> = ...
```

Use `./gradlew dokkaGenerateHtml` to check coverage:
```bash
./gradlew dokkaGenerateHtml
# → build/dokka/html/index.html
# → look for "undocumented" warnings
```

---

## 🚀 Workflow to Complete T3

### Per Module (repeatthe process):

1. **Run compiler and capture warnings:**
   ```bash
   ./gradlew :module:compileKotlin 2>&1 | grep "warning:" > /tmp/warnings.txt
   wc -l /tmp/warnings.txt  # count them
   ```

2. **Review each warning, mark the declaration:**
   - Open the file and line from the warning
   - Add `public` or `internal` keyword
   - Consult PUBLIC_API_PLAN.md surface table
   - If unsure, ask: "does external code depend on this?"

3. **Compile again to verify:**
   ```bash
   ./gradlew :module:compileKotlin
   ```

4. **Commit when module is clean:**
   ```bash
   git add module/src
   git commit -m "feat(api): explicit API for module (T3)

   - Mark 60 declarations as public/internal
   - Zero warnings in compileKotlin
   - Follows PUBLIC_API_PLAN.md surface table"
   ```

5. **Track progress:**
   ```bash
   bash check-api-warnings.sh  # see overall progress
   ```

### Order Recommendation:

1. `ksp` (smallest, ~25 warnings) ← **Start here**
2. `gradle-plugin` (~15 warnings)
3. `kotest` (~40 warnings)
4. `gherkin` (~60 warnings)
5. `core` (~100 warnings) ← **Last (largest)**

Doing smallest first builds confidence + momentum.

---

## 🛠️ Tools & Commands

### Check Progress:
```bash
bash check-api-warnings.sh              # Overall status
bash check-api-warnings.sh gherkin      # Single module
bash check-api-warnings.sh --verbose    # Show first 5 warnings per module
```

### Generate Docs:
```bash
./gradlew dokkaGenerateHtml
# → build/dokka/html/index.html
# → search for "undocumented" warnings (for T4 planning)
```

### See Warnings Per File:
```bash
./gradlew :core:compileKotlin 2>&1 | grep "warning:" | head -20
```

### Find Declarations to Mark:
```bash
# Find all public functions in a file (need explicit API):
grep -n "^fun\|^suspend fun\|^class\|^interface\|^object" core/src/main/kotlin/io/mcol/behave/core/Runner.kt
```

---

## ⚠️ Common Pitfalls

**Pitfall 1: Marking internal helpers as public**
```kotlin
// ❌ Wrong (used only within module):
public fun formatStepName(step: Step): String = ...

// ✅ Correct:
internal fun formatStepName(step: Step): String = ...
```

**Pitfall 2: Forgetting KSP-generated code dependencies**
```kotlin
// ⚠️ Check: does *generated* code call this?
// ValueValidation is used by KSP at runtime → must be public
public interface ValueValidation { ... }
```

**Pitfall 3: Not reviewing the surface table**
→ Always check PUBLIC_API_PLAN.md for the "keep public" list per module

---

## 📋 What Blocks What

```
T3 (mark public/internal)
  └─ T4 (KDoc public declarations)
  └─ T5 (flip to STRICT mode)
       └─ T6 (Binary Compatibility Validator)
```

**Cannot start T4 until:** T3 is 100% done (0 warnings)  
**Cannot start T5 until:** T3 is 100% done + decision to flip is confirmed  
**Cannot start T6 until:** T5 is done + intended API is finalized

---

## 📊 Estimated Effort & Timeline

| Task | Modules | Est. Warnings | Est. Time | CPUs |
|------|---------|---|---|---|
| T3a | ksp | 25 | 30 min | 1 |
| T3b | gradle-plugin | 15 | 20 min | 1 |
| T3c | kotest | 40 | 45 min | 1 |
| T3d | gherkin | 60 | 1.5h | 1 |
| T3e | core | 100 | 2.5h | 1-2 |
| **T3 Total** | **All** | **~260** | **~5-6h** | **1-2** |
| T4 | KDoc | TBD | 3-4h | 1 |
| T5 | Flip strict | — | 30 min | 1 |
| T6 | BCV | — | 1h | 1 |

---

## ✅ Completion Criteria

**T3 is done when:**
- [ ] All 5 remaining modules compile with 0 warnings
- [ ] Every declaration has explicit `public` or `internal` keyword
- [ ] Decisions match PUBLIC_API_PLAN.md surface table
- [ ] All modules committed with clear messages

**T4 is done when:**
- [ ] Every public declaration has KDoc
- [ ] `reportUndocumented` in Dokka shows 0 warnings
- [ ] HTML docs build without "undocumented" warnings

**T5 is done when:**
- [ ] `explicitApi()` replaces `explicitApiWarning()` in build.gradle.kts
- [ ] Build passes (would fail if any missed declaration)

**T6 is done when:**
- [ ] Binary Compatibility Validator applied
- [ ] `./gradlew apiDump` generates api/*.api files
- [ ] Files committed to repo
- [ ] `apiCheck` wired into `check` task

---

## 📞 Questions & Decisions

**Q: Should a helper that only the generated code uses be public?**  
A: Yes, mark it `public`. KSP-generated code is "external" from the perspective of explicit API.

**Q: What if I'm unsure whether something is public API?**  
A: Mark it `internal` first, then if tests fail (code can't find it), change to `public`.

**Q: Can I do multiple modules at once?**  
A: Yes, but keep commits separate (one per module) for reviewability.

---

## Next Steps

1. **Immediately:**
   ```bash
   bash check-api-warnings.sh                    # See current state
   ./gradlew :ksp:compileKotlin 2>&1 | grep warning  # Start with ksp (smallest)
   ```

2. **This week:**
   - Complete T3a (ksp) — 30 min
   - Complete T3b (gradle-plugin) — 20 min
   - Complete T3c (kotest) — 45 min
   - Commit each module

3. **Later (after review):**
   - Complete T3d (gherkin) — 1.5h
   - Complete T3e (core) — 2.5h
   - Then T4 (KDoc), T5 (strict), T6 (BCV)

---

**Status:** On track. T1-T2 complete, T3 in progress with clear path to completion.
