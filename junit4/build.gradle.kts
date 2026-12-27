plugins {
    alias(libs.plugins.kotlin.jvm)
    id("behave.publish")
}

group = "io.mcol.kotlin-behave"
version = "0.1.0-SNAPSHOT"

dependencies {
    // Consumers reach StepDefinitions / GherkinRunner through the generated test class.
    api(project(":core"))
    // The JUnit 4 runner API; AndroidJUnitRunner (androidx.test) drives exactly this.
    api(libs.junit4)
    // Deliberately NO kotlinx-coroutines here: see SuspendBridge.kt. Consumers that pin the
    // coroutines version (Android does) must not inherit ours through this module.

    testImplementation(kotlin("test"))
    testImplementation(libs.kotlinx.coroutines.core)
}

tasks.withType<Test> {
    useJUnit()
    // The fixture feature class carries @RunWith and would otherwise be run (and fail — it has an
    // intentionally failing scenario) on its own; GherkinJUnit4RunnerTest drives it via JUnitCore.
    filter { excludeTestsMatching("io.mcol.behave.junit4.CounterGherkinTest") }
}
