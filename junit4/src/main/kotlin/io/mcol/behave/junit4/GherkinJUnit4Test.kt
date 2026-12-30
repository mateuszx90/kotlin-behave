package io.mcol.behave.junit4

import io.mcol.behave.runner.FeatureRegistry
import io.mcol.behave.steps.StepDefinitions

/**
 * Base class of a JUnit 4 feature test — the JUnit 4 counterpart of the Kotest `gherkin(...)`
 * spec, for runtimes that only speak JUnit 4: Android instrumentation above all.
 *
 * ```kotlin
 * @RunWith(GherkinJUnit4Runner::class)
 * class LoginGherkinTest : GherkinJUnit4Test<LoginStepsSpec>(
 *     path = "features/login.feature",
 *     steps = generatedLoginSteps,
 * )
 * ```
 *
 * With KSP the whole class is generated (`behave.runner=junit4`), including [featureText]: the
 * processor already reads the `.feature` file at build time, so it embeds the text and the
 * runner never has to find it on a device's classpath.
 *
 * @param path Feature path — the key under which the feature is registered/loaded.
 * @param steps The step definitions (`XStepsSpec.steps { XSteps() }`, hooks already wired).
 * @param tags Optional tag expression, e.g. `"@smoke and not @wip"`.
 * @param retries Extra attempts a failing scenario gets.
 * @param stepTimeoutMillis Per-step timeout; `0` disables it.
 * @param featureText Full Gherkin source; when non-null it is registered in [FeatureRegistry]
 *   so [path] resolves without any resource lookup.
 * @param runScenario Per-scenario wrapper (Compose UI host, database, …). Call `run()` where the
 *   steps should execute. `null` runs the scenario directly.
 */
public abstract class GherkinJUnit4Test<C>(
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
}
