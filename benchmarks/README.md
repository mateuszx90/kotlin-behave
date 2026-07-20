# Kotlin-Behave Performance Benchmarks

This module contains comprehensive JMH (Java Microbenchmark Harness) benchmarks for the kotlin-behave library. Benchmarks measure performance characteristics of core operations to catch regressions and identify optimization opportunities.

## Running Benchmarks

### Run All Benchmarks

```bash
cd benchmarks
../gradlew jmh
```

Results are saved to `build/benchmarks-results.json`.

### Run Specific Benchmark Class

```bash
../gradlew jmh -PjmhInclude="GherkinParsingBenchmarks"
```

### Run with Custom Parameters

```bash
../gradlew jmh \
  -PjmhWarmupIterations=5 \
  -PjmhIterations=10 \
  -PjmhFork=2
```

### Generate HTML Report

```bash
../gradlew jmh
# Then analyze results with JMH visualizer or custom script
```

## Benchmark Suites

### 1. GherkinParsingBenchmarks

Measures Gherkin feature file parsing performance:

- **parseSmallFeature**: Parse a minimal feature (~10 lines)
- **parseMediumFeature**: Parse a feature with multiple scenarios and outline (~50 lines)
- **parseLargeFeature**: Parse a complex feature with many scenarios (~100 lines)
- **parseSmallFeatureMultipleTimes**: Parse small feature 10 times (overhead batching)

**Target:** Parse should remain <500µs per small feature, <2ms for large features.

### 2. TableOperationsBenchmarks

Measures Gherkin table (data table) operation performance:

- **createSmallTable**: Create a table with 3 rows and 3 columns
- **createMediumTable**: Create a table with 50 rows and 3 columns
- **accessHeaderFromSmallTable**: Header access time
- **accessRowFromSmallTable**: Row access time
- **accessCellFromSmallTable**: Single cell access time
- **iterateSmallTable**: Full iteration over 3x3 table
- **iterateMediumTable**: Full iteration over 50x3 table
- **iterateLargeTable**: Full iteration over 1000x5 table
- **findRowInMediumTable**: Linear search for a row
- **filterRowsInLargeTable**: Filter 1000 rows with condition
- **mapRowsInMediumTable**: Transform 50 rows

**Target:** Cell access <100ns, full table iteration <1µs per row.

### 3. TypeValidationBenchmarks

Measures type validation and conversion performance:

**Enum validation & conversion:**
- validateEnumValid: Check if value is in enum
- validateEnumInvalid: Validation fails (worst case)
- validateEnumCaseInsensitive: Case-insensitive matching
- convertEnumValid: Convert string to enum
- convertEnumCaseInsensitive: Case-insensitive enum conversion

**Duration parsing & validation:**
- validateDurationMilliseconds: Validate "1500ms"
- validateDurationSeconds: Validate "2.5s"
- validateDurationMinutes: Validate "5m"
- validateDurationHours: Validate "1.5h"
- validateDurationComplex: Validate "1h30m45s"
- validateDurationInvalid: Invalid format
- convertDurationMilliseconds: Parse "1500ms"
- convertDurationSeconds: Parse "2.5s"
- convertDurationComplex: Parse "1h30m45s"

**Numeric range validation:**
- validateIntegerRangeValid: Validate "42" as Int
- validateIntegerRangeNegative: Validate "-42" as Int
- validateIntegerRangeOverflow: Detect overflow
- validateIntegerRangeMaxValue: Max value validation
- validateLongRangeValid: Validate large long value
- validateLongRangeOverflow: Detect long overflow
- validateDoubleRangeValid: Validate "3.14159" as Double
- validateDoubleRangeNegative: Validate "-273.15" as Double

**Sequence operations:**
- validateMultipleEnumsSequence: Validate 10 enums in sequence
- convertMultipleDurationsSequence: Convert 10 durations
- validateMultipleNumericSequence: Validate 10 numbers

**Target:** Validation <100ns, conversion <500ns. Sequences should scale linearly.

### 4. FeatureRegistryBenchmarks

Measures feature registry performance:

- **registerSingleFeature**: Register one feature
- **registerMultipleFeatures**: Register 100 features
- **getRegisteredFeatures**: Retrieve all registered features
- **getFeatureByName**: Lookup single feature by name
- **checkFeatureExists**: Check if feature is registered

**Target:** Registration <1µs, lookup <100ns even with 1000+ features.

## Interpreting Results

Benchmark output is in **nanoseconds (ns)** or **microseconds (µs)**:

- **1 ns** = 0.001 µs (nanosecond)
- **1 µs** = 1,000 ns (microsecond)
- **1 ms** = 1,000 µs (millisecond)

Example output:
```
Benchmark                                Mode    Cnt    Score    Error    Units
GherkinParsingBenchmarks.parseSmallFeature    avgt    5    123.45 ±  5.23    us/op
```

This means parsing a small feature takes ~123 microseconds on average, with ±5µs variance.

## CI Integration

Run benchmarks in CI to track regressions:

```bash
./gradlew benchmarks:jmh -PjmhIterations=3 --no-daemon
```

Store results in artifacts for trend analysis:

```yaml
- uses: actions/upload-artifact@v4
  with:
    name: benchmark-results
    path: benchmarks/build/benchmarks-results.json
```

## Optimizing Based on Benchmarks

If a benchmark result degrades:

1. **Identify the regression** — Which benchmark got slower? By how much?
2. **Isolate the cause** — What commit introduced the change?
3. **Profile the code** — Use `async-profiler` or `jfr` to find hotspots:
   ```bash
   ../gradlew jmh -PjmhProfiler="async:libPath=~/.async-profiler/lib/libasyncProfiler.so"
   ```
4. **Optimize** — Fix the hotspot or consider alternative implementations
5. **Re-measure** — Confirm the fix with benchmarks

## Best Practices

- **Run on cold startup** — Restart JVM between benchmark suites for accurate comparisons
- **Disable CPU frequency scaling** — Ensures consistent measurements (Linux: `cpupower`)
- **Close other applications** — Reduce noise from system activity
- **Use relative comparisons** — Don't compare results across machines; compare before/after
- **Measure in CI** — Automated benchmarks catch regressions early
- **Add new benchmarks for new features** — Cover the happy path and edge cases

## References

- [JMH Getting Started](https://github.com/openjdk/jmh/wiki/Getting-Started)
- [JMH Samples](https://github.com/openjdk/jmh/tree/master/jmh-samples)
- [Microbenchmark Guide](https://www.baeldung.com/java-microbenchmark-harness)
