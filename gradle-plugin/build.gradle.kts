plugins {
    `kotlin-dsl`
    `java-gradle-plugin`
    id("behave.publish")
}

group = "io.mcol.kotlin-behave"
version = "0.1.0-SNAPSHOT"

dependencies {
    implementation(libs.kotlin.gradlePlugin)
    implementation(libs.ksp.gradlePlugin)
    // The multiplatform convention plugin applies the kotest compiler plugin programmatically,
    // so its Gradle plugin marker must be on this plugin's classpath.
    implementation(libs.kotest.gradlePlugin)
    // Reuse the shared Gherkin parser + method-name generator for the behaveLint task.
    implementation(project(":gherkin"))

    testImplementation(kotlin("test"))
    testImplementation(gradleTestKit())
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
