package io.mcol.behave.junit4

import io.mcol.behave.gherkin.ScenarioTestNames
import io.mcol.behave.model.Feature
import io.mcol.behave.model.Scenario
import io.mcol.behave.runner.BehaveReports
import io.mcol.behave.runner.GherkinRunner
import io.mcol.behave.runner.ScenarioResult
import io.mcol.behave.runner.loadFeature
import org.junit.AssumptionViolatedException
import org.junit.runner.Description
import org.junit.runner.notification.Failure
import org.junit.runner.notification.RunNotifier
import org.junit.runners.ParentRunner

/**
 * JUnit 4 [org.junit.runner.Runner] that reports every scenario of a feature as its own test.
 *
 * Attach it to a [GherkinJUnit4Test] subclass with `@RunWith(GherkinJUnit4Runner::class)`. It
 * needs nothing beyond JUnit 4 itself, so it runs wherever JUnit 4 runs — a plain JVM, Gradle's
 * `Test` task, and Android instrumentation through `AndroidJUnitRunner`, where Kotest cannot go.
 *
 * Test tree (Android Studio, `connectedAndroidTest` XML/HTML, IDE):
 * ```
 * LoginGherkinTest
 *   Scenario: Successful login       ✓
 *   Scenario: Wrong password         ✗
 * ```
 *
 * Outcomes map onto JUnit as: passed → success; failed → [RunNotifier.fireTestFailure] with the
 * step's exception; pending or filtered-out-by-tags → assumption failure (shown as skipped).
 * `BeforeAll` / `AfterAll` hooks run around the whole feature. When the last scenario is done the
 * feature is handed to [BehaveReports] and the report files are rewritten — on Android into the
 * directory AGP passes as `additionalTestOutputDir`, which it pulls off the device afterwards.
 */
public class GherkinJUnit4Runner(
    testClass: Class<*>,
) : ParentRunner<Scenario>(testClass) {

    @Suppress("UNCHECKED_CAST")
    private val spec: GherkinJUnit4Test<Any?> = instantiate(testClass) as GherkinJUnit4Test<Any?>
    private val feature: Feature = loadFeature(spec.path)
    private val collected = mutableListOf<ScenarioResult>()

    override fun getChildren(): List<Scenario> = feature.scenarios

    override fun describeChild(child: Scenario): Description {
        val name = ScenarioTestNames.junit4TestName(child.name)
        return Description.createTestDescription(testClass.javaClass, name)
    }

    override fun run(notifier: RunNotifier) {
        runSuspendBlocking { spec.steps.stepBuilder.beforeAllHooks.forEach { it() } }
        try {
            super.run(notifier)
        } finally {
            runSuspendBlocking { spec.steps.stepBuilder.afterAllHooks.asReversed().forEach { it() } }
            publishReport()
        }
    }

    override fun runChild(child: Scenario, notifier: RunNotifier) {
        val description = describeChild(child)
        notifier.fireTestStarted(description)
        try {
            val result = runSuspendBlocking { runScenario(child) }
            collected += result
            when {
                result.skipped -> notifier.fireTestAssumptionFailed(
                    Failure(description, AssumptionViolatedException("Filtered out by tags")),
                )
                result.pending -> notifier.fireTestAssumptionFailed(
                    Failure(description, AssumptionViolatedException("Pending at step: ${result.failedStep}")),
                )
                !result.passed -> notifier.fireTestFailure(
                    Failure(
                        description,
                        result.error ?: AssertionError("Scenario '${result.name}' failed at step: ${result.failedStep}"),
                    ),
                )
            }
        } catch (e: Throwable) {
            // The harness itself blew up (e.g. the per-scenario runner) — still one failed scenario.
            collected += ScenarioResult(child.name, passed = false, error = e, failedStep = "<scenario runner>")
            notifier.fireTestFailure(Failure(description, e))
        } finally {
            notifier.fireTestFinished(description)
        }
    }

    private suspend fun runScenario(scenario: Scenario): ScenarioResult {
        val single = feature.copy(scenarios = listOf(scenario))
        val runner = GherkinRunner(spec.steps, spec.tags, spec.retries, spec.stepTimeoutMillis)
        val wrapper = spec.runScenario
        val result = if (wrapper != null) runner.runWithPerScenarioRunner(single, wrapper) else runner.run(single)
        return result.scenarios.single()
    }

    private fun publishReport() {
        BehaveReports.record(spec.path, feature, collected.toList())
        val directory = androidAdditionalTestOutputDir()?.let { "$it/behave" } ?: BehaveReports.directory()
        runCatching { BehaveReports.write(directory) }
            .onFailure { println("kotlin-behave: could not write the report to '$directory': ${it.message}") }
    }

    private companion object {
        fun instantiate(testClass: Class<*>): Any {
            val constructor = try {
                testClass.getDeclaredConstructor()
            } catch (_: NoSuchMethodException) {
                error("${testClass.name} needs a public no-arg constructor to run with GherkinJUnit4Runner")
            }
            val instance = constructor.newInstance()
            check(instance is GherkinJUnit4Test<*>) {
                "${testClass.name} must extend GherkinJUnit4Test to run with GherkinJUnit4Runner"
            }
            return instance
        }
    }
}

/**
 * The directory AGP hands an instrumented test run through the `additionalTestOutputDir`
 * instrumentation argument (files written there are pulled into
 * `build/outputs/connected_android_test_additional_output/`). Read reflectively so this module
 * stays a plain JVM library; `null` off Android or when the argument is absent.
 */
internal fun androidAdditionalTestOutputDir(): String? = runCatching {
    val registry = Class.forName("androidx.test.platform.app.InstrumentationRegistry")
    val arguments = registry.getMethod("getArguments").invoke(null) ?: return null
    arguments.javaClass.getMethod("getString", String::class.java).invoke(arguments, "additionalTestOutputDir") as? String
}.getOrNull()?.takeIf { it.isNotBlank() }
