package io.mcol.behave.gradle

import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test

/**
 * Extension of both plugins, `io.mcol.kotlin-behave` and `io.mcol.kotlin-behave.multiplatform`.
 * Tune the consumer setup:
 *
 * ```kotlin
 * behave {
 *     featureDir = "src/test/resources"   // where .feature files live
 *     behaveVersion = "0.1.0-SNAPSHOT"    // kotlin-behave artifact version
 *     kotestVersion = "6.2.2"             // kotest engine + runner version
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
     * default value cannot tell those two apart (a consumer that sets `src/commonTest/resources`
     * explicitly while running non-sharing had its choice silently overridden to `src/desktopTest/resources`).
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
     * `commonTest` so every target compiles and runs them (`true`), or kept on the
     * host target's own test source set so only the host runs the BDD suite (`false`). When `false`, the behave test dependencies and features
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

    /**
     * Whether the JUnit vintage engine goes on the JVM test runtime classpath. Switching test tasks
     * to the JUnit Platform (required to run Kotest specs) stops plain JUnit 3/4 tests from running;
     * the vintage engine brings them back.
     *
     * Unset (`null`), it is added only where [KotlinBehavePlugin] wires every target of a
     * multiplatform module: such modules commonly carry JUnit 4 tests of their Android target.
     * Kotlin/JVM modules and the `.multiplatform` plugin opt in with `true`.
     */
    public var junitVintage: Boolean? = null

    /**
     * Every-target multiplatform modules with the `org.jetbrains.compose` plugin only. The Compose
     * UI test stack (`compose.uiTest` in `commonTest`, `compose.desktop.currentOs` in every JVM
     * target's tests, Espresso + `ui-test-manifest` for the Android device run) is wired by default
     * so UI scenarios need no build-script setup. Set to `false` for a Compose module whose
     * scenarios never touch the UI.
     */
    public var composeUiTests: Boolean = true

    /**
     * Every-target mode, Kotlin/Native targets only. Directory (relative to the project dir) the
     * Swift XCTest classes are generated into — one `<Feature>GherkinTests.swift` per feature tagged
     * [xcTestTag], each test method running its scenario through the Kotlin `<Feature>XCTestEntry`.
     * Point it at a folder of the XCUITest target that links the framework built from the test
     * compilation; unset (the default) generates nothing.
     */
    public var xcTestSwiftDir: String? = null

    /** The framework module the generated Swift files import; required with [xcTestSwiftDir]. */
    public var xcTestModule: String? = null

    /** Feature tag selecting the features that get a Swift test class. */
    public var xcTestTag: String = "@e2e"

    /** Features limited to some test source sets — see [feature]. */
    public val featureSourceSets: MutableMap<String, List<String>> = linkedMapOf()

    /**
     * Every-target mode only. Runs the feature at [path] (as written in `@BehaveFeature`) only in
     * the given test source sets, e.g. `feature("features/e2e.feature", "androidInstrumentedTest",
     * "iosSimulatorArm64Test")`: every other test compilation generates nothing for it. A feature
     * not listed here runs in every test source set.
     */
    public fun feature(path: String, vararg sourceSets: String) {
        require(sourceSets.isNotEmpty()) { "behave.feature(\"$path\") needs at least one source set" }
        featureSourceSets[path] = sourceSets.toList()
    }

    public companion object {
        /** Default feature directory when `behave { featureDir = … }` is not set. */
        public const val DEFAULT_FEATURE_DIR: String = "src/test/resources"

        /** Default feature directory for the multiplatform plugin (features live in `commonTest`). */
        public const val DEFAULT_MULTIPLATFORM_FEATURE_DIR: String = "src/commonTest/resources"

        /** Default kotlin-behave artifact version. */
        public const val DEFAULT_BEHAVE_VERSION: String = "0.1.0-SNAPSHOT"

        /** Default kotest version. */
        public const val DEFAULT_KOTEST_VERSION: String = "6.2.2"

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
