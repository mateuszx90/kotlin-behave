# Performance Regression Policy

This document defines how kotlin-behave handles performance regressions in pull requests.

## Policy Overview

Performance is measured continuously in CI. Pull requests are checked against the baseline (main branch) to detect regressions. The policy is **restrictive by default** but allows justified tradeoffs.

| Slowdown | Status | Action | Approval |
|----------|--------|--------|----------|
| <10% | ✅ Noise | Auto-approved | None |
| 10-25% | ⚠️ Warning | Tracked, needs investigation | None (but noted) |
| >25% | ❌ Regression | Blocks merge | Explicit maintainer approval |

## Regression Thresholds

### <10% Slowdown ✅

Normal variance on CI. Benchmarks naturally fluctuate due to:
- Garbage collection pauses
- JIT warm-up variation
- CPU scheduling variance
- Memory bandwidth fluctuations

**Action:** Auto-approved. No review needed.

**Example:**
```
parseSmallFeature: 487µs → 510µs (+4.7%) ✓ Approved
```

### 10-25% Slowdown ⚠️

Measurable slowdown beyond normal variance. Investigate the cause.

**Action:** PR comment flags the issue. Not auto-approved, but doesn't block merge if justified.

**Investigation steps:**
1. Run local benchmarks: `cd benchmarks && ../gradlew jmh`
2. Profile the slow operation: `../gradlew jmh -PjmhProfiler="stack"`
3. Identify the cause (algorithmic change, new validation, etc.)

**Example:**
```
parseSmallFeature: 487µs → 548µs (+12.5%) ⚠️ Investigation recommended

Cause: Added validation for step parameter types
Impact: Negligible on real suites (1000 scenarios = 61ms overhead)
Verdict: Acceptable tradeoff for correctness
```

### >25% Slowdown ❌

Clear regression that requires action before merge.

**Action:** Blocks merge. Requires one of:

1. **Fix the regression** (recommended)
   ```bash
   # Identify bottleneck
   cd benchmarks
   ../gradlew jmh -PjmhProfiler="async:libPath=..."
   # Optimize and re-run
   ../gradlew jmh
   ```

2. **Justify the regression** (when necessary)
   - Add a comment in the PR explaining why the slowdown is necessary
   - Describe the tradeoff (correctness, features, safety)
   - Provide impact analysis (how many scenarios are affected?)
   - Example:
     ```
     parseSmallFeature: 487µs → 650µs (+33.5%)
     
     Reason: Added strict type validation for enum conversion
     - Old: Silent failure on invalid enum values
     - New: Explicit error messages with all valid options
     - Impact: Parse overhead is one-time per feature file (not per scenario)
     - Real cost: 1000-feature suite: 163ms → 217ms (startup only)
     ```

3. **Maintainer approval** (explicit)
   - Maintainer adds `/approve-performance-regression` comment
   - Maintainer's approval documents the decision

## What Counts as a Valid Justification

A regression is acceptable when:

✅ **Correctness requirement**
- Fix for a bug (false positives must be prevented)
- Security hardening
- Type safety improvement
- Data integrity

✅ **Feature addition**
- New validation that catches errors early
- New capability that requires processing
- Better error messages

❌ **Not acceptable**
- "We didn't optimize yet" (optimize before merge)
- "It's not a big deal" (measured regression needs justification)
- "CI is slow anyway" (doesn't matter; regression is regression)

## Real-World Impact

Understanding the real cost helps justify regressions:

### Parsing Overhead (One-Time)

```
Scenario: 1000 features suite
- Baseline: 487ms total parsing (main)
- Regression: 650ms (this PR)
- Cost: +163ms startup time
- Per-scenario cost: 0ms (amortized over all scenarios)
```

**Verdict:** Small one-time cost, negligible per-scenario impact.

### Validation Overhead (Per-Step)

```
Scenario: 100 scenarios, 50 steps each = 5000 step invocations
- Baseline: 100ns per validation (main)
- Regression: 150ns per validation (this PR)
- Cost: +250µs total (5000 × 50ns)
- Per-step cost: 50ns overhead
```

**Verdict:** Microseconds overhead, invisible to users.

### Algorithmic Overhead (Per-Scenario)

```
Scenario: 100 scenarios, each building 1000-row table
- Baseline: 1µs per row (main)
- Regression: 1.5µs per row (this PR)
- Cost: +50ms total (100 × 1000 × 0.5µs)
- Per-scenario cost: 0.5ms
```

**Verdict:** 0.5ms per scenario is noticeable. Needs investigation or strong justification.

## Handling Regressions in PRs

### Option 1: Fix the Regression (Recommended)

```bash
# 1. Identify bottleneck
cd benchmarks
../gradlew jmh -PjmhInclude="GherkinParsingBenchmarks" -PjmhProfiler="stack"

# 2. Analyze output (which functions consume CPU?)
# 3. Optimize the hot path
# 4. Re-run benchmarks
../gradlew jmh

# 5. Verify regression is gone
# Commit and force-push
```

### Option 2: Justify the Regression

```
Add a comment to the PR:

@maintainer-name This PR introduces a performance regression:

**Measurement:**
parseSmallFeature: 487µs → 650µs (+33.5%)

**Reason:**
Added validation for enum step parameters to catch typos early.
Previously, mistyped enum values failed silently at runtime.

**Impact Analysis:**
- Parsing is one-time per feature file (cold startup only)
- 1000-feature suite: +163ms startup time
- Per-scenario cost: negligible (amortized)
- Real-world impact: Acceptable for correctness improvement

**Tradeoff:**
Faster failure detection justifies small startup cost.
```

### Option 3: Request Maintainer Approval

```
If regression cannot be optimized or justified:

1. Add explanation to PR description
2. Maintainer reviews and comments:
   /approve-performance-regression
   
This is rare and requires strong justification (e.g., critical bug fix).
```

## Baseline Updates

The baseline is **automatically updated on every main branch push**. This ensures:

- CI regressions are caught immediately in PRs
- Each optimization reduces the baseline for future PRs
- Historical trends are tracked via CI artifacts

**To update the baseline manually:**

```bash
git checkout main
cd benchmarks
../gradlew jmh
# Results are automatically committed by GitHub Actions
```

## CI Regression Workflow

```
PR Submitted
    ↓
Benchmarks run on CI
    ↓
Compare vs baseline (main)
    ↓
    ├─ <10% → ✅ Auto-approved, green check
    ├─ 10-25% → ⚠️ Warning comment, but doesn't block
    └─ >25% → ❌ Blocks merge (red X)
    ↓
If blocked:
    ├─ Fix regression → re-run benchmarks
    ├─ Justify regression → add comment
    └─ Maintainer approval → /approve-performance-regression
    ↓
Merge when all checks pass
```

## Benchmarking Strategy

### Local Development

```bash
# Before making changes
cd benchmarks
../gradlew jmh -PjmhInclude="MyBenchmark" > before.txt

# After changes
../gradlew jmh -PjmhInclude="MyBenchmark" > after.txt

# Compare (look for >10% differences)
diff before.txt after.txt
```

### In CI

- Automatic on every PR to core modules
- Compares against latest main baseline
- Blocks merge if >25% regression detected
- Weekly scheduled runs for trend tracking

### Performance Profiling

When investigating regressions:

```bash
# CPU profile (which functions are slow?)
cd benchmarks
../gradlew jmh -PjmhProfiler="stack:lines=5;top=10"

# Memory profile (allocation hotspots?)
../gradlew jmh -PjmhProfiler="gc"

# Async profiler (detailed flame graphs)
../gradlew jmh -PjmhProfiler="async:libPath=$ASYNC_PROFILER_HOME/lib/..."
```

## FAQ

**Q: Why >25% threshold?**
A: GitHub Actions variance is 15-20% even on identical code. >25% is statistically significant.

**Q: Can I disable benchmark checks?**
A: No. Performance regressions are caught early, preventing accumulation.

**Q: What if the baseline is wrong?**
A: Maintainer can force-update via workflow dispatch (rare). PR review catches misuse.

**Q: What if my feature needs to be slower?**
A: Document it in the PR. Maintainer approves if the tradeoff is justified.

**Q: Can I accept "good enough" regression?**
A: Only with explicit maintainer approval. Default is "fix it first."

## References

- [PERFORMANCE_GUIDE.md](PERFORMANCE_GUIDE.md) — How to benchmark and optimize
- [benchmarks/README.md](benchmarks/README.md) — Benchmark details
- `.github/workflows/benchmarks.yml` — CI implementation
- `.github/workflows/benchmark-baseline.yml` — Baseline update automation
