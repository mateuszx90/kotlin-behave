import com.github.jk1.license.filter.DependencyFilter
import com.github.jk1.license.filter.LicenseBundleNormalizer
import com.github.jk1.license.render.InventoryHtmlReportRenderer
import com.github.jk1.license.render.ReportRenderer

plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.detekt)
    alias(libs.plugins.dokka)
    alias(libs.plugins.kover)
    alias(libs.plugins.spotless)
    alias(libs.plugins.license.report)
}

licenseReport {
    // Aggregate every subproject so the report covers the whole repo, not just root.
    projects = allprojects.toTypedArray()
    allowedLicensesFile = file("$rootDir/allowed-licenses.json")
    outputDir = "$rootDir/docs/licenses"
    // Normalise common license-name variants (e.g. "Apache 2.0" vs "Apache License, Version 2.0").
    filters = arrayOf<DependencyFilter>(LicenseBundleNormalizer())
    renderers = arrayOf<ReportRenderer>(InventoryHtmlReportRenderer("third-party-licenses.html"))
}

// `checkLicense` is intentionally NOT wired into the `check` lifecycle. Run it on demand
// (or from a release/CI workflow): `./gradlew checkLicense`. Local `check` stays fast.

detekt {
    buildUponDefaultConfig = true
    allRules = false
    config.setFrom("$rootDir/detekt.yml")
    source.setFrom(
        fileTree("core/src") { include("**/*.kt") },
        fileTree("kotest/src") { include("**/*.kt") },
        fileTree("junit4/src") { include("**/*.kt") },
        fileTree("annotations/src") { include("**/*.kt") },
        fileTree("ksp/src") { include("**/*.kt") },
    )
}

spotless {
    kotlin {
        target("**/*.kt")
        targetExclude("**/build/**")
        ktlint("1.5.0").editorConfigOverride(
            mapOf(
                "ktlint_standard_package-name" to "disabled",
                "ktlint_standard_filename" to "disabled",
                "ktlint_standard_no-wildcard-imports" to "disabled",
                "ktlint_standard_function-naming" to "disabled",
            ),
        )
    }
    kotlinGradle {
        target("**/*.kts")
        targetExclude("**/build/**")
        ktlint("1.5.0")
    }
}

// --- Code coverage (kotlinx-kover) ---------------------------------------------------
// Every module gets the Kover plugin; it measures each one's JVM test task (KMP modules →
// jvmTest, JVM modules → test). The root project is the AGGREGATOR: the `kover(project(...))`
// dependencies below merge every module's coverage into one report, so
// `./gradlew koverHtmlReport` (human) / `koverXmlReport` (CI) at the root emit a single
// whole-library report under `build/reports/kover/`. Generated code and the example/demo
// sources are filtered out so the numbers reflect the hand-written library only.
subprojects {
    apply(plugin = "org.jetbrains.kotlinx.kover")
}

// --- JVM bytecode floor ---------------------------------------------------------------
// Pin every JVM compilation to Java 21 instead of inheriting whatever JDK happens to run
// the build. The IntelliJ plugin SHIPS :gherkin inside its distribution and loads :core /
// :kotest in its test JVM, and IntelliJ runs on JBR 21 — so a build on a newer JDK (25
// locally) silently emitted class-file v69 and every IDE feature that touched
// MethodNameGenerator died with UnsupportedClassVersionError. Incremental compilation made
// it worse: only the recompiled classes carried the newer version, so the breakage looked
// random. jvmTarget (not jvmToolchain) so the build still runs on any modern JDK.
subprojects {
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile>().configureEach {
        compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
    tasks.withType<JavaCompile>().configureEach {
        options.release.set(21)
    }
}

dependencies {
    kover(project(":gherkin"))
    kover(project(":core"))
    kover(project(":kotest"))
    kover(project(":junit4"))
    kover(project(":annotations"))
    kover(project(":ksp"))
    kover(project(":gradle-plugin"))
    // examples are included so their BDD suites count toward the library's coverage; the
    // example classes themselves are excluded from the denominator by the package filter below.
    kover(project(":examples"))
}

kover {
    reports {
        filters {
            excludes {
                classes("io.mcol.behave.generated.*") // embedded .feature registry (generated)
                classes("*StepsSpec", "*GherkinTest") // KSP-generated step runners
                packages("io.mcol.behave.examples") // demo sources — exercise the lib, not covered themselves
            }
        }
    }
}

// --- Public API discipline + docs --------------------------------
// The seven PUBLISHED library modules (examples is demo code, excluded). Reused below for
// explicit-API mode and Dokka aggregation.
val libraryModules = listOf(":annotations", ":gherkin", ":core", ":kotest", ":junit4", ":ksp", ":gradle-plugin")

configure(libraryModules.map { project(it) }) {
    // T1 — Explicit API mode in WARNING mode: every implicitly-public declaration becomes a
    // build warning (non-breaking). Flip to strict `explicitApi()` after the surface triage
    // Both KMP and JVM extensions inherit explicitApiWarning().
    plugins.withId("org.jetbrains.kotlin.multiplatform") {
        extensions.configure<org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension> { explicitApiWarning() }
    }
    plugins.withId("org.jetbrains.kotlin.jvm") {
        extensions.configure<org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension> { explicitApiWarning() }
    }

    // T2 — Dokka (DGPv2) per module; the root aggregates them (dokka(project(...)) below).
    // reportUndocumented turns missing KDoc into warnings — the worklist for T4.
    apply(plugin = "org.jetbrains.dokka")
    extensions.configure<org.jetbrains.dokka.gradle.DokkaExtension> {
        dokkaSourceSets.configureEach { reportUndocumented.set(true) }
    }
}

// Root is the Dokka AGGREGATOR: `./gradlew dokkaGenerate` → one HTML site at build/dokka/html.
dependencies {
    libraryModules.forEach { dokka(project(it)) }
}

// Security floors — libraries that only build tools bring in (none is in a published module's
// runtime), raised to the first version without a known advisory. Each tool pins an older one:
//   opentelemetry-api   Kotlin's swift-export-embeddable (iOS targets)
//   jackson, freemarker, jsoup   Dokka
//   bouncycastle        the Kotlin Gradle plugin, and the Android Gradle plugin of the functional tests
//   jose4j, jdom2, guava, commons-lang3   the Android Gradle plugin of the functional tests
// A floor only raises: a tool that asks for something newer keeps it. Drop a line once its tool
// ships the fixed version itself.
val securityFloors =
    mapOf(
        "io.opentelemetry:opentelemetry-api" to "1.67.0",
        "com.fasterxml.jackson.core:jackson-core" to "2.18.11",
        "com.fasterxml.jackson.core:jackson-databind" to "2.18.11",
        "com.fasterxml.jackson.core:jackson-annotations" to "2.18.11",
        "com.fasterxml.jackson.dataformat:jackson-dataformat-xml" to "2.18.11",
        "com.fasterxml.jackson.module:jackson-module-kotlin" to "2.18.11",
        "org.freemarker:freemarker" to "2.3.35",
        "org.jsoup:jsoup" to "1.23.2",
        "org.bouncycastle:bcprov-jdk18on" to "1.85",
        "org.bouncycastle:bcpkix-jdk18on" to "1.85",
        "org.bouncycastle:bcpg-jdk18on" to "1.85",
        "org.bouncycastle:bcutil-jdk18on" to "1.85",
        "org.bitbucket.b_c:jose4j" to "0.9.6",
        "org.jdom:jdom2" to "2.0.6.1",
        "com.google.guava:guava" to "33.7.2-jre",
        "org.apache.commons:commons-lang3" to "3.18.0",
    )

/** True when [requested] is older than [floor]: numbers compared part by part, a missing part as 0. */
fun isOlder(
    requested: String,
    floor: String,
): Boolean {
    fun parts(version: String) = version.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
    val a = parts(requested)
    val b = parts(floor)
    for (index in 0 until maxOf(a.size, b.size)) {
        val left = a.getOrElse(index) { 0 }
        val right = b.getOrElse(index) { 0 }
        if (left != right) return left < right
    }
    return false
}

fun ConfigurationContainer.raiseToSecurityFloors() =
    configureEach {
        resolutionStrategy.eachDependency {
            val floor = securityFloors["${requested.group}:${requested.name}"] ?: return@eachDependency
            val asked = requested.version
            if (asked.isNullOrBlank() || isOlder(asked, floor)) {
                useVersion(floor)
                because("security floor: the first version without a known advisory")
            }
        }
    }

allprojects {
    configurations.raiseToSecurityFloors()
    buildscript.configurations.raiseToSecurityFloors()

    // Always run the test task — never UP-TO-DATE. Suites here are pure-Kotlin
    // (parser, code generator, KSP processor), all deterministic and quick (a few
    // seconds), so paying the re-run cost rules out the "is the green status
    // really fresh" doubt and matches Maven/surefire defaults consumers may
    // expect. Compile / KSP / jar tasks still cache normally.
    tasks.withType<Test>().configureEach {
        outputs.upToDateWhen { false }
    }
}

tasks.register("installGitHooks") {
    description = "Configures git to use .githooks/ directory"
    // Capture at configuration time so the doLast body doesn't touch `project` (config-cache safe).
    val gitRoot = rootDir
    doLast {
        // .directory(gitRoot) is LOAD-BEARING. Without it the ProcessBuilder inherits the Gradle
        // daemon's cwd. As an included build of another repository, with a daemon started there, that
        // pointed the OTHER repository's core.hooksPath at a `.githooks` directory that only exists
        // here. Git silently ignores a missing hooks dir, so that repository's own hooks stopped
        // running without any error. Always configure THIS repository.
        val exitCode =
            ProcessBuilder("git", "config", "core.hooksPath", ".githooks")
                .directory(gitRoot)
                .redirectErrorStream(true)
                .start()
                .waitFor()
        check(exitCode == 0) { "git config core.hooksPath failed (exit $exitCode)" }
    }
}

tasks.named("prepareKotlinBuildScriptModel") {
    dependsOn("installGitHooks")
}

// Feature-file embedding — shared across modules whose tests need to read .feature files
// without runtime IO (e.g. iOS simulator sandbox). Each module gets its own GeneratedFeatures
// object populated with everything in src/commonTest/resources.
configure(listOf(project(":core"), project(":kotest"))) {
    plugins.withId("org.jetbrains.kotlin.multiplatform") {
        val featureResourcesDir = layout.projectDirectory.dir("src/commonTest/resources")
        val generatedFeaturesDir = layout.buildDirectory.dir("generated/features/commonTest/kotlin")
        val projectName = project.name

        val generateTestFeatures =
            tasks.register("generateTestFeatures") {
                description = "Embeds .feature files into GeneratedFeatures.kt so tests can run without runtime IO."
                inputs.dir(featureResourcesDir).withPathSensitivity(org.gradle.api.tasks.PathSensitivity.RELATIVE)
                outputs.dir(generatedFeaturesDir)

                doLast {
                    val outFile =
                        generatedFeaturesDir
                            .get()
                            .file("io/mcol/behave/generated/GeneratedFeatures.kt")
                            .asFile
                    outFile.parentFile.mkdirs()

                    val baseDir = featureResourcesDir.asFile
                    val entries =
                        baseDir
                            .walkTopDown()
                            .filter { it.isFile && it.extension == "feature" }
                            .sortedBy { it.invariantSeparatorsPath }
                            .map { file ->
                                val path = file.relativeTo(baseDir).invariantSeparatorsPath
                                val text = file.readText()

                                fun escape(value: String): String =
                                    value
                                        .replace("\\", "\\\\")
                                        .replace("\"", "\\\"")
                                        .replace("\$", "\\\$")
                                        .replace("\r", "\\r")
                                        .replace("\n", "\\n")
                                        .replace("\t", "\\t")

                                val literal = "\"${escape(text)}\""
                                "    FeatureRegistry.register(\"${escape(path)}\", $literal)"
                            }.joinToString("\n")

                    outFile.writeText(
                        """
                        // Auto-generated by :$projectName:generateTestFeatures. Do not edit.
                        package io.mcol.behave.generated

                        import io.mcol.behave.runner.FeatureRegistry

                        object GeneratedFeatures {
                            fun install() {
                        $entries
                            }
                        }

                        """.trimIndent(),
                    )
                }
            }

        extensions
            .getByType(org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension::class.java)
            .sourceSets
            .named("commonTest") {
                kotlin.srcDir(generateTestFeatures)
            }
    }
}

fun kotlinStringLiteral(value: String): String {
    val escaped =
        value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\$", "\\\$")
            .replace("\r", "\\r")
            .replace("\n", "\\n")
            .replace("\t", "\\t")
    return "\"$escaped\""
}
