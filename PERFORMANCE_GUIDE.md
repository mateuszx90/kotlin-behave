# Kotlin-Behave Performance Guide

This document covers performance characteristics of kotlin-behave, how to measure performance, and how to optimize for your use case.

**For CI regression policies:** See [PERFORMANCE_POLICY.md](PERFORMANCE_POLICY.md) — defines thresholds (<10% noise, 10-25% warning, >25% blocks merge), justification workflow, and approval process.

## Quick Reference — Performance Targets

**These targets are LOCAL MACHINE measurements.** CI measurements will be 2-5x slower due to shared hardware.

| Operation | Local Target | CI Reality | Notes |
|-----------|---|---|-------|
| Parse small feature (~10 lines) | <500µs | <2.5ms | Fast path for CI |
| Parse large feature (~100 lines) | <2ms | <10ms | Acceptable for multi-feature suites |
| Table access (single cell) | <100ns | <500ns | In-memory lookup |
| Table iteration (per row) | <1µs | <5µs | Scales linearly |
| Type validation | <100ns | <500ns | Enum, duration, numeric |
| Type conversion | <500ns | <2.5µs | Parse and validate |
| Feature registry lookup | <100ns | <500ns | 1000+ features |
| Step execution overhead | <1µs | <5µs | Per-step invocation |

**CI Variance:** ±30% is normal. >50% variance suggests a real regression.

## Performance Benchmarks

The `benchmarks/` module contains JMH (Java Microbenchmark Harness) benchmarks for all core operations. Run them locally to understand your system's baseline:

```bash
cd benchmarks
../gradlew jmh
```

Results are saved to `build/benchmarks-results.json`.

### Understanding Benchmark Results

Benchmark output shows **average time per operation**:

```
GherkinParsingBenchmarks.parseSmallFeature  123.45 us/op ±5.23
```

- **123.45 µs/op** — Average time to parse a small feature
- **±5.23** — Variance (confidence interval)

**Interpreting measurements:**
- < 100 ns: Extremely fast (array access, simple lookup)
- 100 ns – 1 µs: Fast (in-memory operations, parsing simple strings)
- 1 µs – 100 µs: Normal (I/O-less parsing, complex validation)
- > 100 µs: Slow (file I/O, network, heavy computation)

### When Benchmarks Matter

**Performance is critical when:**
- Running 100+ scenarios in CI (cumulative overhead multiplies)
- Parsing feature files at test startup (cold path)
- Converting parameters in loops (validation happens per step)
- Using kotlin-behave in resource-constrained environments (mobile, embedded)

**Performance is less critical when:**
- Running a handful of scenarios locally (human won't notice <1ms diffs)
- Gherkin parsing is one-time setup (amortized across 1000 scenarios)

## Profiling

If benchmarks reveal a bottleneck, profile the code to find the hot spot:

### Using JMH Profiler

```bash
cd benchmarks
../gradlew jmh -PjmhProfiler="stack:lines=5;top=10"
```

This runs with stack sampling. Output shows which functions consume most CPU.

### Using async-profiler (Linux/macOS)

```bash
# Install async-profiler
wget https://github.com/jvm-profiling-tools/async-profiler/releases/download/v3.0/async-profiler-3.0-linux-x64.tar.gz
tar xzf async-profiler-3.0-linux-x64.tar.gz
export ASYNC_PROFILER_HOME=./async-profiler-3.0-linux-x64

# Run benchmark with profiler
cd benchmarks
../gradlew jmh -PjmhProfiler="async:libPath=$ASYNC_PROFILER_HOME/lib/libasyncProfiler.so;dir=./profile-results"

# Analyze output
ls profile-results/  # Shows .html flame graphs
```

### Using JFR (Java Flight Recorder)

```bash
cd benchmarks
../gradlew jmh \
  -PjmhProfiler="perfasm" \
  -PjmhJvmArgs="-XX:+UnlockDiagnosticVMOptions -XX:+TraceClassLoading"
```

## Optimization Strategies

### 1. Profile Before Optimizing

Always measure first:

```bash
# Get baseline
cd benchmarks
../gradlew jmh -PjmhInclude="GherkinParsingBenchmarks" > before.txt

# Make change
# Rebuild
../gradlew jmh -PjmhInclude="GherkinParsingBenchmarks" > after.txt
diff before.txt after.txt
```

Never optimize without a baseline — you'll waste time on the wrong thing.

### 2. Identify Bottlenecks

For slow benchmarks, ask:
- **Where's the time?** Use profiler to find hot spots
- **Is it algorithmic?** O(n²) parsing of feature files?
- **Is it memory?** Excessive allocation, GC pressure?
- **Is it I/O?** Reading feature files repeatedly?

### 3. Common Optimizations

#### Parsing (Gherkin)

**Bottleneck:** Regex matching on every line.

```kotlin
// Before: Regex called on every line
val matcher = featureKeywordPattern.find(line)

// After: Cached compiled patterns, early exit
if (line.startsWith("Feature:")) { ... }
```

**Measurement:** Profiling might show 60% time in regex.
**Optimization:** Use string prefix matching for keywords, compile patterns once.
**Verification:** Re-run benchmark, expect 2-3x speedup for parsing.

#### Table Iteration

**Bottleneck:** Calling getter for each cell access.

```kotlin
// Before: Multiple method calls
for (row in table.rows) {
    for (cell in row) {
        process(cell)
    }
}

// After: Direct list access
val rows = table.rows
val rowCount = rows.size
for (i in 0 until rowCount) {
    val row = rows[i]
    val cells = row
    val cellCount = cells.size
    for (j in 0 until cellCount) {
        process(cells[j])
    }
}
```

**Measurement:** Profiling shows getters aren't inlined.
**Optimization:** Inline-friendly data structures, direct field access.
**Verification:** Expect <10% improvement (memory layout, not computation).

#### Type Validation (Enum)

**Bottleneck:** Case-insensitive string comparison for every enum value.

```kotlin
// Before: Full scan on every validation
fun toEnum(value: String, constants: Array<Enum>): Enum {
    for (constant in constants) {
        if (constant.name.equals(value, ignoreCase = true)) {
            return constant
        }
    }
    throw IllegalArgumentException(...)
}

// After: Cache lowercase map
private val enumCache = mapOf(
    "ACTIVE" to Status.ACTIVE,
    "inactive" to Status.INACTIVE,
    ...
)
fun toEnum(value: String): Status = enumCache[value.uppercase()]
    ?: throw IllegalArgumentException(...)
```

**Measurement:** Enum validation shows O(n) scan.
**Optimization:** Cache enum names in a map, O(1) lookup.
**Verification:** Expect 5-10x speedup.

### 4. Memory Optimization

Excessive allocation causes GC pauses. Profile memory:

```bash
cd benchmarks
../gradlew jmh -PjmhProfiler="gc" -PjmhInclude="GherkinParsingBenchmarks"
```

Output shows allocation rate (MB/sec) and GC pauses.

**Strategies:**
- Reuse StringBuilder instead of string concatenation
- Use object pools for frequently-allocated objects
- Avoid boxing (Int.toString() instead of Integer(x).toString())
- Cache compiled regexes (they allocate Pattern objects)

### 5. Regression Testing

#### CI Benchmarking Strategy

Add benchmarks to CI to catch regressions early. **Important:** Don't compare CI timings to local timings—they're incompatible due to shared hardware variance.

```yaml
# .github/workflows/benchmarks.yml
- name: Run benchmarks
  run: ../gradlew benchmarks:jmh \
    -PjmhWarmupIterations=5 \
    -PjmhIterations=10 \
    -PjmhFork=2  # More forks + iterations to stabilize
- name: Upload results
  uses: actions/upload-artifact@v4
  with:
    name: benchmark-results-${{ github.run_number }}
    path: benchmarks/build/benchmarks-results.json
```

#### CI Variance is Normal

GitHub Actions runners are shared and variable. Expect results like:

```
Benchmark                Local       CI       Ratio
parseSmallFeature        123µs/op   487µs/op   3.96x slower (normal!)
parseMediumFeature       523µs/op  2187µs/op   4.18x slower (normal!)
parseSmallFeature (run2)  120µs/op   512µs/op   4.27x slower (±30% variance)
```

CI runs are slower due to:
- Shared CPU (variable load from other jobs)
- Different memory bandwidth
- No CPU frequency scaling control
- Potential VM overhead

**Never use absolute CI timings as a baseline.**

#### Detecting Real Regressions

Compare branch vs main **on the same CI machine** (not vs local):

```bash
# Get main branch baseline
git checkout main
../gradlew benchmarks:jmh > main.txt

# Switch to feature branch
git checkout my-branch
../gradlew benchmarks:jmh > branch.txt

# Calculate RELATIVE slowdown
awk -F'[±/]' 'NR==FNR {
  main[$1] = $2; next
} {
  if (main[$1] > 0) {
    pct = (($2/main[$1])-1)*100
    status = (pct > 50 ? "⚠️  SLOW" : (pct > 15 ? "?" : "✓"))
    printf "%s: %+.0f%% %s\n", $1, pct, status
  }
}' main.txt branch.txt
```

**Regression thresholds:**
- <15% slower: Noise (normal CI variance)
- 15-50% slower: Investigate (could be legit or variance collision)
- >50% slower: Likely real regression (fix or justify in PR)

#### Historical Tracking

Store CI results as artifacts for long-term trends:

```bash
# Download all past benchmark runs
gh run download-all -p benchmark-results-*.json

# Parse and aggregate trends
for f in benchmark-results-*.json; do
  echo "Run: $f"
  jq '.[] | "\(.benchmark): \(.primaryMetric.score)"' "$f"
done > trend.csv
```

Plot trends to spot:
- Sudden jumps → regression commit
- Gradual drift → accumulated changes

## Common Pitfalls

### Pitfall 1: Dead Code Elimination (DCE)

The JVM optimizes away unused results. Your benchmark may measure nothing:

```kotlin
// Bad: Result is unused
@Benchmark
fun parseFeature() {
    parser.parse("feature.feature", source)  // Compiler optimizes away
}

// Good: Use the result
@Benchmark
fun parseFeature(): Feature {
    return parser.parse("feature.feature", source)
}
```

JMH guards against this via `@State` and Blackhole, but always check.

### Pitfall 2: JIT Warm-up

The first ~10,000 iterations of JIT compilation are slower. Benchmarks include warm-up iterations, but may still show variance:

```
Benchmark  Iteration 1    Iteration 2    Iteration 3
parse      234.56 µs/op   123.45 µs/op   120.34 µs/op  ← Converges after JIT
```

Always report results after the iteration stabilizes.

### Pitfall 3: GC Interference

A large allocation during a benchmark can trigger GC mid-measurement:

```
Benchmark  Iteration 1    Iteration 2    Iteration 3
parse      123.45 µs/op   234.56 µs/op   123.45 µs/op  ← GC spike
```

Run with GC profiler to identify GC pauses:

```bash
../gradlew jmh -PjmhProfiler="gc"
```

### Pitfall 4: Cross-Machine Comparisons

Benchmark results are specific to CPU, RAM, and JVM version. **Never compare results across different machines:**

```bash
# Bad: "My laptop got 123µs, CI got 487µs, so we have a regression!"
# These machines are incompatible; 4x difference is expected variance

# Good: Track RELATIVE regression on the same machine
git checkout main && ../gradlew jmh > main.txt
git checkout branch && ../gradlew jmh > branch.txt
# Compare main.txt vs branch.txt—same hardware, comparable

# Also bad: Compare local laptop vs CI as absolute baseline
# Instead: Use CI vs CI (branch vs main on same shared runner)
```

**Local vs CI:**
- Local: 123µs (dedicated CPU, cold cache, JIT'd)
- CI: 487µs (shared runners, warm cache, variable load)
- Not comparable — only compare same machine to itself

## Real-World Performance

### Small Test Suite (5–10 Scenarios)

Gherkin parsing overhead is **<10ms total**. Performance is not a concern.

```
Parse 5 small features: ~5 × 123µs = 615µs (negligible)
Type validation × 50: ~50 × 100ns = 5µs (negligible)
Table iteration: <100µs
Total: <1ms (not user-visible)
```

### Medium Test Suite (50–100 Scenarios)

Parsing becomes measurable but still acceptable:

```
Parse 50 features @ 123µs/feature: ~6ms
Type validation × 500: ~500 × 100ns = 50µs
Table iteration: <1ms
Total: ~7ms (acceptable for CI)
```

### Large Test Suite (1000+ Scenarios)

Performance becomes critical:

```
Parse 1000 features @ 123µs/feature: ~123ms
Type validation × 10000: ~10000 × 100ns = 1ms
Table iteration: ~10ms
Total: ~134ms (should aim to optimize if > 500ms)
```

**Optimization priorities:**
1. Cache parsed features (don't re-parse between test runs)
2. Lazy-load features (parse on-demand, not upfront)
3. Parallelize parsing (if using 4 CPU threads, 4x speedup)

## Benchmarking Your Own Code

To benchmark custom step implementations, create a new benchmark class:

```kotlin
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
open class MyStepsBenchmarks {
    private lateinit var myService: MyService

    @Setup
    fun setup() {
        myService = MyService()
    }

    @Benchmark
    fun myExpensiveStep() {
        myService.expensiveOperation()
    }
}
```

Then add to benchmarks module:

```bash
cd benchmarks
../gradlew jmh -PjmhInclude="MyStepsBenchmarks"
```

## Further Reading

- [JMH Official Guide](https://github.com/openjdk/jmh)
- [Microbenchmarking Best Practices](https://shipilev.net/blog/2014/nanotrusting-nanotime/)
- [Kotlin Performance Tips](https://kotlinlang.org/docs/performance.html)
- [async-profiler Documentation](https://github.com/jvm-profiling-tools/async-profiler)
