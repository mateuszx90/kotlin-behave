import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    `kotlin-dsl`
    `java-gradle-plugin`
    id("behave.publish")
}

group = "io.mcol.kotlin-behave"
version = "0.1.0-SNAPSHOT"

// `kotlin-dsl` pins the compile to Kotlin language/API version 1.8 for DSL-accessor stability. When
// this plugin is built standalone that is fine (Gradle's embedded Kotlin still supports 1.8), but a
// composite consumer (one that `includeBuild`s it for the plugin) unifies the Kotlin
// compiler to its own, which rejects language version 1.8. Pin to 2.2: the oldest one Kotlin 2.5 still
// compiles, and what Gradle 9's embedded Kotlin speaks (so the plugin needs Gradle 9 or newer).
tasks.withType<KotlinCompile>().configureEach {
    compilerOptions {
        languageVersion.set(KotlinVersion.KOTLIN_2_2)
        apiVersion.set(KotlinVersion.KOTLIN_2_2)
    }
}

val functionalTestPlugins: Configuration by configurations.creating

dependencies {
    implementation(libs.kotlin.gradlePlugin)
    implementation(libs.ksp.gradlePlugin)
    // The multiplatform convention plugin applies the kotest compiler plugin programmatically,
    // so its Gradle plugin marker must be on this plugin's classpath.
    implementation(libs.kotest.gradlePlugin)
    // Only touched when the consumer has the Compose plugin applied (see ComposeUiTestWiring).
    compileOnly(libs.compose.gradlePlugin)
    // Reuse the shared Gherkin parser + method-name generator for the behaveLint task.
    implementation(project(":gherkin"))

    testImplementation(kotlin("test"))
    testImplementation(gradleTestKit())
    // Third-party plugins a functional test applies next to ours must sit on the same injected
    // classpath (`withPluginClasspath()`), or the Kotlin plugin cannot see AGP's classes.
    functionalTestPlugins(libs.android.gradlePlugin)
    functionalTestPlugins(libs.compose.gradlePlugin)
    functionalTestPlugins(libs.compose.compilerGradlePlugin)
}

tasks.pluginUnderTestMetadata {
    pluginClasspath.from(functionalTestPlugins)
}

gradlePlugin {
    plugins {
        create("kotlinBehave") {
            id = "io.mcol.kotlin-behave"
            implementationClass = "io.mcol.behave.gradle.KotlinBehavePlugin"
            displayName = "kotlin-behave convention plugin"
            description = "Wires KSP, the kotest engine, behave KSP args and JUnit-platform test setup in one plugin."
        }
        create("kotlinBehaveMultiplatform") {
            id = "io.mcol.kotlin-behave.multiplatform"
            implementationClass = "io.mcol.behave.gradle.KotlinBehaveMultiplatformPlugin"
            displayName = "kotlin-behave multiplatform convention plugin"
            description = "Wires KSP, the kotest multiplatform engine, behave KSP args, cross-target " +
                "generated-source sharing and JUnit-platform host tests for a Kotlin Multiplatform module."
        }
    }
}
