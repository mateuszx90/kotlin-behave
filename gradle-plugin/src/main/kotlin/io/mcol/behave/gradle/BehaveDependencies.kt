package io.mcol.behave.gradle

import org.gradle.api.Project
import org.gradle.api.provider.Provider

/** The JUnit version whose platform `kotest-runner-junit5` of [BehaveExtension.DEFAULT_KOTEST_VERSION] resolves to. */
internal const val JUNIT_VINTAGE_VERSION: String = "5.13.4"

/** `io.mcol.kotlin-behave:<artifact>` in the version of the final `behave { behaveVersion }`. */
internal fun Project.addBehaveArtifact(configurationName: String, artifact: String, extension: BehaveExtension) {
    addDependencyTo(configurationName, provider { "io.mcol.kotlin-behave:$artifact:${extension.behaveVersion}" })
}

/** `io.kotest:<artifact>` in the version of the final `behave { kotestVersion }`. */
internal fun Project.addKotestArtifact(configurationName: String, artifact: String, extension: BehaveExtension) {
    addDependencyTo(configurationName, provider { "io.kotest:$artifact:${extension.kotestVersion}" })
}

internal fun Project.addJunitVintageEngine(configurationName: String) {
    addDependencyTo(configurationName, provider { "org.junit.vintage:junit-vintage-engine:$JUNIT_VINTAGE_VERSION" })
}

/**
 * Declares [notation] on the configuration as soon as that configuration exists — a multiplatform
 * module creates its source sets while the build script runs — and reads the coordinate only at
 * resolution, so a `behave { }` block further down the script still counts.
 */
internal fun Project.addDependencyTo(configurationName: String, notation: Provider<String>) {
    configurations.matching { it.name == configurationName }.configureEach {
        project.dependencies.addProvider(configurationName, notation)
    }
}
