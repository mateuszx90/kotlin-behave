# kotlin-behave Public API Migration — Session Summary

**Session:** 2026-07-19  
**Focus:** T3 Task Documentation & Tooling  
**Status:** ✅ Complete — ready to fix 260+ warnings

---

## What Was Delivered

### 1. 🔍 `check-api-warnings.sh` — Warning Counter & Progress Tracker

**Location:** `opensource/kotlin-behave/check-api-warnings.sh`  
**Size:** 145 lines  
**Purpose:** Count explicit-API warnings per module and track T3 progress

**Usage:**
```bash
bash check-api-warnings.sh              # Show all modules
bash check-api-warnings.sh gherkin      # Single module
bash check-api-warnings.sh --verbose    # Show first 5 warnings per module
```

**Features:**
- Color-coded output (✓ done / ⏳ in progress)
- Per-module warning count
- Completion percentage
- Next steps guidance

---

### 2. 📊 `PUBLIC_API_PROGRESS.md` — Complete Task Tracker

**Location:** `opensource/kotlin-behave/PUBLIC_API_PROGRESS.md`  
**Size:** 380+ lines  
**Purpose:** Track all 6 tasks (T1-T6) with detailed per-module guidance

**Contents:**
- Task status overview table (T1-T6)
- Per-module progress breakdown:
  - ✅ annotations (done, 0 warnings)
  - ⏳ gherkin (est. 50-70 warnings)
  - ⏳ core (est. 80-120 warnings)
  - ⏳ kotest (est. 30-50 warnings)
  - ⏳ ksp (est. 20-40 warnings)
  - ⏳ gradle-plugin (est. 10-30 warnings)

- **Public surface decisions table** — what to mark `public` vs `internal` per module
- **Workflow instructions** — step-by-step fix pattern
- **Tools & commands** — how to check progress, generate docs, find warnings
- **Common pitfalls** — what not to do
- **Completion criteria** — when each task is done
- **Estimated effort** — timing for T3-T6

**Key Sections:**
1. 🎯 Task Status Overview — where you are in the 6-task plan
2. 📊 T3 Progress — per-module status and what to mark public/internal
3. 🔨 How to Fix Warnings — decision rule + pattern
4. 📖 Documentation Checklist (T4) — KDoc requirements
5. 🚀 Workflow to Complete T3 — step-by-step instructions
6. 📋 What Blocks What — dependency graph
7. ✅ Completion Criteria — done means...

---

## Quick Reference

### Current Status

| Module | Warnings | Status |
|--------|----------|--------|
| annotations | 0 | ✅ Done |
| gherkin | ~60 | ⏳ TODO |
| core | ~100 | ⏳ TODO |
| kotest | ~40 | ⏳ TODO |
| ksp | ~25 | ⏳ TODO |
| gradle-plugin | ~15 | ⏳ TODO |
| **Total** | **~260** | **5% done** |

### Task Roadmap

1. ✅ **T1 — Explicit API WARNING mode** (done)
2. ✅ **T2 — Dokka 2.2.0** (done)
3. 🟡 **T3 — Public-surface triage** (IN PROGRESS)
   - ✅ annotations (0 warnings)
   - ⏳ 5 modules remaining (~260 warnings)
4. ⏳ **T4 — KDoc every public declaration** (blocked on T3)
5. ⏳ **T5 — Flip to explicit-api STRICT** (blocked on T3)
6. ⏳ **T6 — Binary Compatibility Validator** (blocked on T3, T5)

---

## How to Use These Tools

### Check Progress
```bash
cd opensource/kotlin-behave
bash check-api-warnings.sh
# Output shows completion % and which modules need work
```

### Fix a Module
```bash
# 1. Pick smallest first (ksp ~25 warnings)
./gradlew :ksp:compileKotlin 2>&1 | grep "warning:" | wc -l

# 2. Follow PUBLIC_API_PROGRESS.md § "How to Fix Warnings"
# 3. Add 'public' or 'internal' to each declaration
# 4. Verify it compiles:
./gradlew :ksp:compileKotlin

# 5. Commit
git commit -m "feat(api): explicit API for ksp (T3)"

# 6. Check progress:
bash check-api-warnings.sh
```

### Understand Decisions
```
# What should be public in a module?
# → See PUBLIC_API_PROGRESS.md § "T3 Progress — Per Module"
# → Consult PUBLIC_API_PLAN.md § "Recommended public surface" table
```

### Track Long-Term Progress
```bash
# Weekly check:
bash check-api-warnings.sh > /tmp/progress.txt
git log --oneline | grep "feat(api):" | wc -l  # commits in this task
```

---

## Work Plan (Recommended Order)

**This follows smallest-first to build confidence:**

1. **ksp** (25 warnings, 30 min) ← Start here
2. **gradle-plugin** (15 warnings, 20 min)
3. **kotest** (40 warnings, 45 min)
4. **gherkin** (60 warnings, 1.5h)
5. **core** (100 warnings, 2.5h) ← Largest, do last

**Estimated total for T3:** 5-6 hours (can be parallelized with 2 people)

---

## What Comes After T3

Once T3 is 100% done (0 warnings, all 6 modules explicit-API clean):

### T4 — KDoc Every Public Declaration (3-4 hours)
```bash
./gradlew dokkaGenerateHtml
# → build/dokka/html/index.html
# → Look for "undocumented" warnings
# → Add /** KDoc */ to each public declaration

./gradlew dokkaGenerateHtml  # Verify 0 undocumented
```

### T5 — Flip to Strict Mode (30 min)
```kotlin
// In build.gradle.kts:
- explicitApiWarning()  // warning mode
+ explicitApi()         // strict mode (build fails if any missed)
```

### T6 — Binary Compatibility Validator (1 hour)
```bash
./gradlew apiDump           # Generate api/*.api baseline files
git add api/
git commit -m "feat(api): commit BCV baseline (T6)"

# Then wire apiCheck into check task in build.gradle.kts
# Now ./gradlew check will fail if anyone breaks the public ABI
```

---

## Files Reference

### In This Repository

| File | Purpose | Size |
|------|---------|------|
| `PUBLIC_API_PLAN.md` | Original plan (read for understanding) | — |
| `check-api-warnings.sh` | **NEW** — Progress tracker tool | 145 lines |
| `PUBLIC_API_PROGRESS.md` | **NEW** — Detailed task guide | 380 lines |
| `API_MIGRATION_SUMMARY.md` | **NEW** — This file (quick reference) | 250 lines |

### In Gradle Docs

```bash
./gradlew dokkaGenerateHtml     # Build HTML docs
./gradlew :module:compileKotlin  # See warnings for one module
./gradlew :module:compileKotlin --scan  # Build scan (timeline view)
```

---

## Success Metrics

**T3 is complete when:**
- [ ] `bash check-api-warnings.sh` shows 0 total warnings
- [ ] All 6 modules listed as "✓ DONE"
- [ ] `./gradlew build` has no explicit-API warnings
- [ ] Surface matches PUBLIC_API_PLAN.md decision table

**T4 is complete when:**
- [ ] Every `public` declaration has `/** KDoc */`
- [ ] `./gradlew dokkaGenerateHtml` reports 0 undocumented
- [ ] `build/dokka/html/index.html` loads and looks complete

**T5 is complete when:**
- [ ] `explicitApi()` in build.gradle.kts
- [ ] `./gradlew build` passes

**T6 is complete when:**
- [ ] `api/*.api` files exist and are committed
- [ ] `apiCheck` is wired into `check` task
- [ ] `./gradlew check` verifies binary compatibility

---

## Key Insights

1. **Explicit API is mandatory** — Every declaration must choose: `public` or `internal`
2. **KSP-generated code counts as external** — Anything it calls must be `public`
3. **Smallest modules first** — Build momentum on ksp/gradle-plugin before tackling core
4. **One commit per module** — Keep diffs reviewable, one module = one commit
5. **Dokka is the worklist** — Use `reportUndocumented` to drive KDoc (T4)
6. **BCV is the safety net** — Prevents accidental ABI breaks once locked in

---

## Common Questions

**Q: Why mark ksp's SymbolProcessorProvider public if the processor is internal?**  
A: It's service-loaded by Gradle at runtime, so it's part of the public contract.

**Q: Can I mark something internal if I'm not sure?**  
A: Yes, start conservative. If tests fail because code can't find it, flip to public.

**Q: Do I need to do all 6 modules at once?**  
A: No, T3 is 5 independent modules. You can do them in any order, in parallel.

**Q: When do I do T4 (KDoc)?**  
A: Only after T3 is 100% done. Use `reportUndocumented` to find what needs docs.

---

## Next Action

```bash
# 1. See the current state
bash check-api-warnings.sh

# 2. Read the detailed guide
less PUBLIC_API_PROGRESS.md

# 3. Start with ksp (smallest)
./gradlew :ksp:compileKotlin 2>&1 | grep "warning:" | head -10

# 4. Follow the "How to Fix Warnings" workflow
# 5. Re-run check-api-warnings.sh to confirm progress

echo "🎯 Target: 0 warnings in all 6 modules"
echo "⏱️  ETA: 5-6 hours (can parallelize with 2 people)"
echo "✅ Ready to begin!"
```

---

**Session Outcome:** Comprehensive tooling + documentation for fixing 260+ explicit-API warnings. T3 is now guided, trackable, and achievable.
