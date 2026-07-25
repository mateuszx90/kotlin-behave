package io.mcol.behave.gradle

import com.google.devtools.ksp.gradle.KspExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion

/**
 * Extension for `io.mcol.kotlin-behave`. Tune the consumer setup:
 *
 * ```kotlin
 * behave {
 *     featureDir = "src/test/resources"   // where .feature files live
 *     behaveVersion = "0.1.0-SNAPSHOT"    // kotlin-behave artifact version
 *     kotestVersion = "6.1.11"            // kotest engine + runner version
 * }
 * ```
 */
public abstract class BehaveExtension {
    /** Directory holding `.feature` files, relative to the project dir. Wired into the `behave.featureDir` KSP arg. */
    public var featureDir: String = DEFAULT_FEATURE_DIR
        set(value) {
            field = value
            isFeatureDirUserSet = true
        }

    /**
     * Whether a consumer assigned [featureDir] themselves.
     *
     * The multiplatform plugin's non-sharing mode defaults the feature dir to the host test source
     * set, but must not do that when the consumer asked for a specific directory — including when
     * that directory happens to be spelled the same as a default. Comparing [featureDir] against the
     * default value cannot tell those two apart (mobile sets `src/commonTest/resources` explicitly
     * while running non-sharing, and had its choice silently overridden to `src/desktopTest/resources`).
     */
    internal var isFeatureDirUserSet: Boolean = false

    /** Version of the `io.mcol.kotlin-behave:*` artifacts (annotations/core/kotest/ksp) to depend on. */
    public var behaveVersion: String = DEFAULT_BEHAVE_VERSION

    /** Version of the kotest engine + JUnit5 runner to depend on. */
    public var kotestVersion: String = DEFAULT_KOTEST_VERSION

    /**
     * Multiplatform only: the Kotlin target whose test compilation runs KSP and executes on the
     * JUnit Platform (e.g. `"jvm"` or `"desktop"`). KSP runs once on this host and the generated
     * `*StepsSpec` / `*GherkinTest` — ordinary common Kotlin — are shared into `commonTest` so every
     * target compiles them. Ignored by the JVM `io.mcol.kotlin-behave` plugin.
     */
    public var kspHostTarget: String = DEFAULT_KSP_HOST_TARGET

    /**
     * Multiplatform only: whether the generated `*StepsSpec` / `*GherkinTest` are shared into
     * `commonTest` so every target compiles and runs them (`true`, the sorban pattern), or kept on
     * the host target's own test source set so only the host runs the BDD suite (`false`, the
     * Tetris / sudoku / mobile pattern). When `false`, the behave test dependencies and features
     * live on the host test source set (`featureDir` defaults to `src/<host>Test/resources`).
     */
    public var shareAcrossTargets: Boolean = DEFAULT_SHARE_ACROSS_TARGETS

    /**
     * Force every `Test` task to re-run even when Gradle considers it UP-TO-DATE.
     *
     * Consumers used to set `outputs.upToDateWhen { false }` by hand because a `.feature` edit with
     * no Kotlin edit left KSP up to date and the stale generated spec still passed. That is fixed
     * properly now — the feature directory is a declared KSP input, so a `.feature` change
     * regenerates, recompiles and re-runs the affected tests on its own. This flag is therefore no
     * longer a correctness workaround; it only exists for the "I don't trust an UP-TO-DATE green"
     * preference, and defaults to `false` so builds pay Gradle's normal (correct) caching.
     *
     * Overridable per invocation with `-Pbehave.rerunTests=true`, which wins over this property so
     * a one-off paranoid run needs no build-script edit. Note the reverse also works
     * (`-Pbehave.rerunTests=false` on a module that opted in).
     */
    public var alwaysRerunTests: Boolean = DEFAULT_ALWAYS_RERUN_TESTS

    public companion object {
        /** Default feature directory when `behave { featureDir = … }` is not set. */
        public const val DEFAULT_FEATURE_DIR: String = "src/test/resources"

        /** Default feature directory for the multiplatform plugin (features live in `commonTest`). */
        public const val DEFAULT_MULTIPLATFORM_FEATURE_DIR: String = "src/commonTest/resources"

        /** Default kotlin-behave artifact version. */
        public const val DEFAULT_BEHAVE_VERSION: String = "0.1.0-SNAPSHOT"

        /** Default kotest version. */
        public const val DEFAULT_KOTEST_VERSION: String = "6.1.11"

        /** Default multiplatform KSP host target. */
        public const val DEFAULT_KSP_HOST_TARGET: String = "jvm"

        /** Default for [shareAcrossTargets]: share the generated specs into `commonTest`. */
        public const val DEFAULT_SHARE_ACROSS_TARGETS: Boolean = true

        /** Default for [alwaysRerunTests]: honour Gradle's up-to-date checks. */
        public const val DEFAULT_ALWAYS_RERUN_TESTS: Boolean = false

        /** Gradle property that overrides [alwaysRerunTests] for a single invocation. */
        public const val RERUN_TESTS_PROPERTY: String = "behave.rerunTests"
    }
}

/**
 * Wires the three ways to choose between cached and forced-fresh test runs, and registers the two
 * entry-point tasks.
 *
 * Precedence, most explicit first:
 *  1. `-Pbehave.rerunTests=true|false` — a single invocation, overrides everything.
 *  2. asking for [BehaveTasks.FRESH] / [BehaveTasks.CACHED] on the command line.
 *  3. [BehaveExtension.alwaysRerunTests] in the build script (default `false`).
 *
 * The `upToDateWhen` spec is registered unconditionally but reads the decision lazily, at
 * up-to-date-check time, so a `behave { }` block appearing after the plugin is applied still counts.
 * Returning `true` is a no-op for Gradle — normal input checks still decide.
 */
internal fun Project.configureTestRerunPolicy(extension: BehaveExtension) {
    val override = providers.gradleProperty(BehaveExtension.RERUN_TESTS_PROPERTY).map { it.toBoolean() }
    // Which entry point was requested is known at configuration time. Matching on the bare name as
    // well as any `:path:name` form so `./gradlew :app:behaveTestFresh` counts too.
    val requested = gradle.startParameter.taskNames.map { it.substringAfterLast(':') }
    val freshRequested = BehaveTasks.FRESH in requested
    val cachedRequested = BehaveTasks.CACHED in requested

    val testTasks = tasks.withType(Test::class.java)
    testTasks.configureEach {
        outputs.upToDateWhen {
            val rerun = override.orNull
                ?: when {
                    freshRequested -> true
                    cachedRequested -> false
                    else -> extension.alwaysRerunTests
                }
            !rerun
        }
    }

    tasks.register(BehaveTasks.CACHED) {
        group = BehaveTasks.GROUP
        description = "Runs the test suites, honouring Gradle's up-to-date checks (skips unchanged modules)."
        dependsOn(testTasks)
    }
    tasks.register(BehaveTasks.FRESH) {
        group = BehaveTasks.GROUP
        description = "Runs the test suites unconditionally, ignoring UP-TO-DATE. Use when you distrust a cached green."
        dependsOn(testTasks)
    }
}

/** Names of the entry-point tasks [configureTestRerunPolicy] registers. */
internal object BehaveTasks {
    const val GROUP = "behave"
    const val CACHED = "behaveTest"
    const val FRESH = "behaveTestFresh"
}

/**
 * Convention plugin that collapses the whole kotlin-behave consumer setup into a single
 * `plugins { id("io.mcol.kotlin-behave") }`.
 *
 * It applies the Kotlin JVM and KSP plugins, wires the `:core` / `:kotest` / `:annotations`
 * / `:ksp` artifacts plus the kotest engine + JUnit5 runner and `kotlin-test` (all on the test
 * source set), sets the `behave.featureDir` and `behave.projectDir` KSP args, registers the
 * feature directory as a KSP task input, and switches the test task to the JUnit Platform.
 *
 * Also registers `behaveTest` (cached) and `behaveTestFresh` (forced re-run) — see
 * [configureTestRerunPolicy] and [BehaveExtension.alwaysRerunTests].
 */
public class KotlinBehavePlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val extension = project.extensions.create("behave", BehaveExtension::class.java)

        project.pluginManager.apply("org.jetbrains.kotlin.jvm")
        project.pluginManager.apply("com.google.devtools.ksp")

        // Wire dependencies EAGERLY (not in afterEvaluate). The KSP Gradle plugin decides whether
        // to enable its task based on whether the `kspTest` configuration has a processor; if we
        // added the processor in afterEvaluate — after KSP has already configured its task — KSP
        // would see an empty config and permanently skip the task (`onlyIf` false / "No providers
        // found in processor classpath"), so a `.feature` change would never regenerate.
        // Versions stay overridable via `behave { … }` because they're read through providers.
        // Everything is on the TEST source set — @BehaveFeature step classes live in `src/test`
        // and KSP (kspTest) generates the `*StepsSpec` + runnable `*GherkinTest` there;
        // `annotations` must be test-visible (not a main `compileOnly`, which KSP can't see when
        // resolving @BehaveFeature); `kotlin-test` is included so step assertions work out of box.
        val behaveVersion = project.provider { extension.behaveVersion }
        val kotestVersion = project.provider { extension.kotestVersion }
        val kotlinVersion = project.getKotlinPluginVersion()
        project.dependencies.apply {
            addProvider("testImplementation", behaveVersion.map { "io.mcol.kotlin-behave:annotations:$it" })
            addProvider("testImplementation", behaveVersion.map { "io.mcol.kotlin-behave:core:$it" })
            addProvider("testImplementation", behaveVersion.map { "io.mcol.kotlin-behave:kotest:$it" })
            addProvider("testImplementation", kotestVersion.map { "io.kotest:kotest-framework-engine:$it" })
            addProvider("testImplementation", kotestVersion.map { "io.kotest:kotest-runner-junit5:$it" })
            add("testImplementation", "org.jetbrains.kotlin:kotlin-test:$kotlinVersion")
            addProvider("kspTest", behaveVersion.map { "io.mcol.kotlin-behave:ksp:$it" })
        }

        project.tasks.withType(Test::class.java).configureEach { useJUnitPlatform() }
        project.configureTestRerunPolicy(extension)

        val lint = project.tasks.register("behaveLint", BehaveLintTask::class.java) {
            group = "verification"
            description = "Parses every .feature (failing on unparseable ones) and reports dead step definitions."

            reportFile.convention(
                project.layout.buildDirectory.file("reports/behave/lint-report.txt"),
            )

            featureDir.convention(
                project.layout.projectDirectory.dir("src/test/resources"),
            )

            stepSources.from(
                project.layout.projectDirectory.dir("src/test/kotlin"),
                project.layout.projectDirectory.dir("src/commonTest/kotlin"),
            )
        }

        project.afterEvaluate {
            val featureDirPath = extension.featureDir
            val ksp = project.extensions.getByType(KspExtension::class.java)
            ksp.arg("behave.featureDir", featureDirPath)
            ksp.arg("behave.projectDir", project.projectDir.absolutePath)

            val featureDirectory = project.layout.projectDirectory.dir(featureDirPath)
            project.tasks.matching { it.name.startsWith("ksp") }.configureEach {
                inputs.dir(featureDirectory)
            }
            lint.configure { this.featureDir.set(featureDirectory) }
        }
    }
}
