rootProject.name = "kotlin-behave"
include(":gherkin")
include(":core")
include(":kotest")
include(":junit4")
include(":annotations")
include(":ksp")
include(":gradle-plugin")
include(":examples")
include(":benchmarks")

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        // The kotest Gradle plugin (kotest-framework-plugin-gradle), a compile dependency of the
        // :gradle-plugin convention plugin, is published only to the Gradle Plugin Portal.
        gradlePluginPortal()
        // Android Gradle Plugin, on the classpath of the Gradle plugin's functional tests only.
        google()
    }
}
