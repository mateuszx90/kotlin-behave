package io.mcol.behave.benchmarks

import io.mcol.behave.runner.FeatureRegistry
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
        FeatureRegistry.clear()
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

    @Benchmark
    fun getRegisteredFeatures() {
        FeatureRegistry.getFeatures()
    }

    @Benchmark
    fun getFeatureByName() {
        FeatureRegistry.getFeature("test.feature")
    }

    @Benchmark
    fun checkFeatureExists() {
        FeatureRegistry.exists("test.feature")
    }
}
