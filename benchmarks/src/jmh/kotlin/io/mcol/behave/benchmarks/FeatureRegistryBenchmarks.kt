package io.mcol.behave.benchmarks

import io.mcol.behave.model.Feature
import io.mcol.behave.runner.FeatureRegistry
import io.mcol.behave.runner.loadFeature
import org.openjdk.jmh.annotations.*
import java.util.concurrent.TimeUnit

@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@State(Scope.Benchmark)
@Fork(1)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
open class FeatureRegistryBenchmarks {

    @Setup
    fun setup() {
        FeatureRegistry.register("loaded.feature", "Feature: Test\n  Scenario: Test\n    Given test")
    }

    @Benchmark
    fun registerSingleFeature() {
        FeatureRegistry.register("test.feature", "Feature: Test\nScenario: Test\nGiven test")
    }

    @Benchmark
    fun registerMultipleFeatures() {
        repeat(100) { i ->
            FeatureRegistry.register(
                "feature$i.feature",
                "Feature: Feature $i\nScenario: Scenario $i\nGiven step",
            )
        }
    }

    /** Parsed once, then served from the cache. */
    @Benchmark
    fun loadRegisteredFeature(): Feature = loadFeature("loaded.feature")
}
