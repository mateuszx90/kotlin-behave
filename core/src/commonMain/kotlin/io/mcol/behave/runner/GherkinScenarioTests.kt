package io.mcol.behave.runner

import io.mcol.behave.model.Feature
import io.mcol.behave.model.Scenario
import io.mcol.behave.steps.StepDefinitions

/**
 * Runtime behind the `kotlin-test` flavour of a generated `*GherkinTest`: one `kotlin.test`
 * `@Test` per scenario, for targets whose only test runner is kotlin.test's own — Kotlin/Native,
 * the iOS simulator above all. Gradle's `<target>Test` task then reports every scenario as a
 * test case, exactly as the JUnit 4 flavour does under Android instrumentation.
 *
 * ```kotlin
 * private val loginScenarios = GherkinScenarioTests(
 *     path = "features/login.feature",
 *     steps = generatedLoginSteps,
 *     featureText = loginFeatureText,
 * )
 *
 * class LoginGherkinTest {
 *     @Test fun `Successful login`() = loginScenarios.runScenarioBlocking(0, "Successful login")
 *     @Test fun `Wrong password`() = loginScenarios.runScenarioBlocking(1, "Wrong password")
 * }
 * ```
 *
 * The processor reads the `.feature` file at build time, so the generated class embeds the text
 * ([featureText]) and names each scenario by its index in [Feature.scenarios]; the name is
 * checked at run time so a feature edited after the build fails loudly instead of running the
 * wrong scenario. `BeforeAll` hooks run before the first scenario, `AfterAll` hooks after the
 * last one of the feature has run (whatever the order), and the report files are rewritten after
 * every scenario. kotlin.test has no "skipped" outcome: pending and tag-filtered scenarios pass,
 * flagged in the console and the report.
 *
 * @param path Feature path — the key under which the feature is registered/loaded.
 * @param steps The step definitions (`XStepsSpec.steps { XSteps() }`, hooks already wired).
 * @param tags Optional tag expression, e.g. `"@smoke and not @wip"`.
 * @param retries Extra attempts a failing scenario gets.
 * @param stepTimeoutMillis Per-step timeout; `0` disables it.
 * @param featureText Full Gherkin source; when non-null it is registered in [FeatureRegistry]
 *   so [path] resolves without any file or classpath lookup.
 * @param runScenario Per-scenario wrapper (Compose UI host, database, …). Call `run()` where the
 *   steps should execute. `null` runs the scenario directly.
 */
public class GherkinScenarioTests<C>(
    public val path: String,
    public val steps: StepDefinitions<C>,
    public val tags: String? = null,
    public val retries: Int = 0,
    public val stepTimeoutMillis: Long = 0,
    featureText: String? = null,
    public val runScenario: (suspend (ctx: C, run: suspend () -> Unit) -> Unit)? = null,
) {
    init {
        featureText?.let { FeatureRegistry.register(path, it) }
    }

    public val feature: Feature by lazy { loadFeature(path) }

    private val collected = LinkedHashMap<Int, ScenarioResult>()
    private var beforeAllRan = false

    /** [runScenario] on the calling thread, for a `@Test` function that cannot suspend. */
    public fun runScenarioBlocking(index: Int, expectedName: String) {
        runBlockingScenario { runScenario(index, expectedName) }
    }

    /**
     * Runs the scenario at [index] of [Feature.scenarios], whose name must be [expectedName].
     * Throws the failing step's error when the scenario fails; returns normally when it passes,
     * is pending or is filtered out by [tags].
     */
    public suspend fun runScenario(index: Int, expectedName: String) {
        val scenario = feature.scenarios.getOrNull(index)
            ?: error("Feature '$path' has ${feature.scenarios.size} scenarios, no index $index — rebuild so the test class matches the feature")
        check(scenario.name == expectedName) {
            "Scenario $index of '$path' is '${scenario.name}', the test class was generated for '$expectedName' — rebuild so the test class matches the feature"
        }
        if (!beforeAllRan) {
            beforeAllRan = true
            steps.stepBuilder.beforeAllHooks.forEach { it() }
        }
        val result = try {
            runSingle(scenario)
        } catch (e: Throwable) {
            // The harness itself blew up (e.g. the per-scenario runner) — still one failed scenario.
            ScenarioResult(scenario.name, passed = false, error = e, failedStep = "<scenario runner>")
        }
        collected[index] = result
        try {
            if (collected.size == feature.scenarios.size) {
                steps.stepBuilder.afterAllHooks.asReversed().forEach { hook ->
                    runCatching { hook() }.onFailure { println("kotlin-behave: AfterAll hook failed: ${it.message}") }
                }
            }
        } finally {
            publishReport()
        }
        if (!result.passed && !result.pending && !result.skipped) {
            throw result.error ?: AssertionError("Scenario '${result.name}' failed at step: ${result.failedStep}")
        }
    }

    private suspend fun runSingle(scenario: Scenario): ScenarioResult {
        val single = feature.copy(scenarios = listOf(scenario))
        val runner = GherkinRunner(steps, tags, retries, stepTimeoutMillis)
        val wrapper = runScenario
        val result = if (wrapper != null) runner.runWithPerScenarioRunner(single, wrapper) else runner.run(single)
        return result.scenarios.single()
    }

    private fun publishReport() {
        BehaveReports.record(path, feature, collected.values.toList())
        runCatching { BehaveReports.write() }
            .onFailure { println("kotlin-behave: could not write the report to '${BehaveReports.directory()}': ${it.message}") }
    }
}

/** Runs [block] to completion on the calling thread — `runBlocking` where the platform has one. */
internal expect fun runBlockingScenario(block: suspend () -> Unit)
