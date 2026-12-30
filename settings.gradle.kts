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

// Security floors — libraries that only build tools bring in (none is in a published module's
// runtime), raised to the first version without a known advisory. Each tool pins an older one:
//   opentelemetry-api   Kotlin's swift-export-embeddable (iOS targets)
//   jackson, freemarker, jsoup   Dokka
//   bouncycastle        the Kotlin Gradle plugin, and the Android Gradle plugin of the functional tests
//   jose4j, jdom2, guava, commons-lang3   the Android Gradle plugin of the functional tests
// A floor only raises: a tool that asks for something newer keeps it. Drop a line once its tool
// ships the fixed version itself.
//
// They are set HERE and not in the root build script: a project's `plugins {}` block resolves its
// plugin classpath before the script body runs, so a rule written in the body came too late for
// what Dokka's and Kover's Gradle plugins bring (jackson, freemarker) and the old versions stayed
// on the classpath the build really used.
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

gradle.beforeProject {
    configurations.raiseToSecurityFloors()
    buildscript.configurations.raiseToSecurityFloors()
}
