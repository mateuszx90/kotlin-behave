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
    }
}

/**
 * Convention plugin that collapses the whole kotlin-behave consumer setup into a single
 * `plugins { id("io.mcol.kotlin-behave") }`.
 *
 * It applies the Kotlin JVM and KSP plugins, wires the `:core` / `:kotest` / `:annotations`
 * / `:ksp` artifacts plus the kotest engine + JUnit5 runner and `kotlin-test` (all on the test
 * source set), sets the `behave.featureDir` and `behave.projectDir` KSP args, registers the
 * feature directory as a KSP task input, and switches the test task to the JUnit Platform.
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
