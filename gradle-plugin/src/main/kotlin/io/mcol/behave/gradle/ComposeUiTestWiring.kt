package io.mcol.behave.gradle

import org.gradle.api.Project
import org.jetbrains.compose.ComposeExtension
import org.jetbrains.compose.ExperimentalComposeLibrary

/**
 * Compose Multiplatform UI scenarios — the production `App()` rendered under `runComposeUiTest`
 * and driven through robots — need a test stack the `org.jetbrains.compose` plugin exposes as
 * accessors but leaves to every build script to wire. Applied to a multiplatform module that
 * has that plugin, unless `behave { composeUiTests = false }`:
 *
 * - `commonTest` gets `compose.uiTest` (`runComposeUiTest`, `onNodeWithTag`, ...), so robots and
 *   step bodies are written once for every target.
 * - Every JVM target's test source set gets `compose.desktop.currentOs`: the Skiko runtime and
 *   the Swing `Dispatchers.Main` a headless run needs.
 * - An Android target's instrumented tests get Espresso [ESPRESSO_VERSION] — Compose ui-test
 *   pulls in an older Espresso whose idling-resource reflection breaks on API 36 — and the app's
 *   debug build gets `ui-test-manifest`, which declares the `ComponentActivity`
 *   `runComposeUiTest` hosts the UI in on a device.
 *
 * Kept in its own file: the Compose plugin is a `compileOnly` dependency, and this class is only
 * loaded once that plugin has been seen on the module.
 */
internal object ComposeUiTestWiring {

    const val COMPOSE_PLUGIN_ID: String = "org.jetbrains.compose"

    /** Fixed line of `androidx.test.espresso:espresso-core` whose idling code works on API 36. */
    const val ESPRESSO_VERSION: String = "3.7.0"

    /**
     * `androidx.compose.ui:ui-test-manifest` holds a manifest entry and no code, so it needs no
     * alignment with the module's Compose version.
     */
    const val UI_TEST_MANIFEST_VERSION: String = "1.10.5"

    @OptIn(ExperimentalComposeLibrary::class)
    fun apply(project: Project, jvmTargetNames: Collection<String>, androidTarget: Boolean) {
        val compose = project.extensions.getByType(ComposeExtension::class.java).dependencies
        project.addDependency("commonTestImplementation", compose.uiTest)
        jvmTargetNames.forEach { target ->
            project.addDependency("${target}TestImplementation", compose.desktop.currentOs)
        }
        if (androidTarget) {
            project.addDependency(
                "${KotlinBehavePlugin.ANDROID_INSTRUMENTED_TEST_SOURCE_SET}Implementation",
                "androidx.test.espresso:espresso-core:$ESPRESSO_VERSION",
            )
            project.addDependency("debugImplementation", "androidx.compose.ui:ui-test-manifest:$UI_TEST_MANIFEST_VERSION")
        }
    }

    private fun Project.addDependency(configurationName: String, notation: String) {
        val dependency = dependencies.create(notation)
        configurations.matching { it.name == configurationName }.configureEach { dependencies.add(dependency) }
    }
}
