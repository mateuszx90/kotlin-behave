package io.mcol.behave.ksp

import com.tschuchort.compiletesting.KotlinCompilation
import com.tschuchort.compiletesting.SourceFile
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Shared-spec mode of a multiplatform module: the writer compilation puts the `*StepsSpec` into
 * the shared `commonTest` directory, every compilation emits only its own binding, and a class in
 * `commonTest` implements its spec directly.
 */
class KspSharedSpecTest {

    private val feature = mapOf(
        "login.feature" to
            """
            Feature: Login
                Scenario: x
                    Given the user is on the login screen
                    When the user logs in as "emilys"
            """.trimIndent(),
    )

    private val sharedDir: File = Files.createTempDirectory("behave-shared-spec").toFile()

    @Test
    fun `the writer puts the spec into the shared directory and a later compilation binds against it`() {
        // 1. The writer: no spec in its own generated sources, the spec in the shared directory.
        val writer = KspTestSupport.compile(
            features = feature,
            sources = listOf(
                KspTestSupport.source(
                    "LoginSteps.kt",
                    """
                    package gen.shared

                    import io.mcol.behave.annotations.BehaveFeature

                    @BehaveFeature("login.feature", generateTest = false)
                    class LoginSteps {
                        suspend fun theUserIsOnTheLoginScreen() {}
                        suspend fun theUserLogsInAs(string: String) {}
                    }
                    """.trimIndent(),
                ),
            ),
            options = mapOf(SharedSpec.DIR_OPTION to sharedDir.absolutePath, SharedSpec.WRITER_OPTION to "true"),
        )
        assertEquals(KotlinCompilation.ExitCode.OK, writer.exitCode, writer.messages)
        assertTrue(writer.generatedSources.isEmpty(), "nothing to bind without a test class: ${writer.generatedSources}")

        val sharedSpec = File(sharedDir, "gen/shared/LoginStepsSpec.kt")
        assertTrue(sharedSpec.isFile, "shared spec at ${sharedSpec.path}")
        val spec = sharedSpec.readText()
        assertContains(spec, "package gen.shared")
        assertContains(spec, "interface LoginStepsSpec")
        assertContains(spec, "suspend fun theUserLogsInAs(string: String)")
        assertContains(spec, "fun steps(factory: () -> LoginStepsSpec)")
        assertFalse(spec.contains("GherkinTest"), "the shared file carries no test class:\n$spec")

        // 2. Another compilation: the shared spec is a plain source, the class implements it, only
        //    the binding (steps val + test class) is generated.
        val binder = KspTestSupport.compile(
            features = feature,
            sources = listOf(
                SourceFile.fromPath(sharedSpec),
                KspTestSupport.source(
                    "LoginSteps.kt",
                    """
                    package gen.shared

                    import io.mcol.behave.annotations.BehaveFeature

                    @BehaveFeature("login.feature")
                    class LoginSteps : LoginStepsSpec {
                        override suspend fun theUserIsOnTheLoginScreen() {}
                        override suspend fun theUserLogsInAs(string: String) {}
                    }
                    """.trimIndent(),
                ),
            ),
            options = mapOf(SharedSpec.DIR_OPTION to sharedDir.absolutePath),
        )
        assertEquals(KotlinCompilation.ExitCode.OK, binder.exitCode, binder.messages)
        assertTrue(binder.generatedSources.none { it.name == "LoginStepsSpec.kt" }, "no second spec: ${binder.generatedSources}")
        val binding = binder.generated("LoginStepsSpecBinding")
        assertContains(binding, "val generatedLoginSteps = LoginStepsSpec.steps { LoginSteps() }")
        assertContains(binding, "class LoginGherkinTest : FreeSpec(")
        assertFalse(binding.contains("interface LoginStepsSpec"), binding)
    }

    @Test
    fun `an abstract class in shared mode still gets its anchor in the binding`() {
        val sharedSpec = File(sharedDir, "gen/anchor/LoginStepsSpec.kt")
        // Write the spec the way the writer would, then compile as a non-writer.
        val writer = KspTestSupport.compile(
            features = feature,
            sources = listOf(
                KspTestSupport.source(
                    "LoginSteps.kt",
                    """
                    package gen.anchor

                    import io.mcol.behave.annotations.BehaveFeature

                    @BehaveFeature("login.feature", generateTest = false)
                    class LoginSteps {
                        suspend fun theUserIsOnTheLoginScreen() {}
                        suspend fun theUserLogsInAs(string: String) {}
                    }
                    """.trimIndent(),
                ),
            ),
            options = mapOf(SharedSpec.DIR_OPTION to sharedDir.absolutePath, SharedSpec.WRITER_OPTION to "true"),
        )
        assertEquals(KotlinCompilation.ExitCode.OK, writer.exitCode, writer.messages)

        val outcome = KspTestSupport.compile(
            features = feature,
            sources = listOf(
                SourceFile.fromPath(sharedSpec),
                KspTestSupport.source(
                    "LoginSteps.kt",
                    """
                    package gen.anchor

                    import io.mcol.behave.annotations.BehaveFeature

                    @BehaveFeature("login.feature")
                    abstract class LoginSteps {
                        suspend fun theUserIsOnTheLoginScreen() {}
                        suspend fun theUserLogsInAs(string: String) {}
                    }
                    """.trimIndent(),
                ),
            ),
            options = mapOf(SharedSpec.DIR_OPTION to sharedDir.absolutePath),
        )
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        val binding = outcome.generated("LoginStepsSpecBinding")
        assertContains(binding, "class LoginStepsImpl : LoginSteps(), LoginStepsSpec")
        assertContains(binding, "LoginStepsSpec.steps { LoginStepsImpl() }")
    }

    @Test
    fun `the writer emits the spec of a feature limited to other source sets, and no binding`() {
        val outcome = KspTestSupport.compile(
            features = feature,
            sources = listOf(
                KspTestSupport.source(
                    "LoginSteps.kt",
                    """
                    package gen.limited

                    import io.mcol.behave.annotations.BehaveFeature

                    @BehaveFeature("login.feature")
                    abstract class LoginSteps {
                        suspend fun theUserIsOnTheLoginScreen() {}
                        suspend fun theUserLogsInAs(string: String) {}
                    }
                    """.trimIndent(),
                ),
            ),
            options = mapOf(
                SharedSpec.DIR_OPTION to sharedDir.absolutePath,
                SharedSpec.WRITER_OPTION to "true",
                FeatureSourceSets.SOURCE_SET_OPTION to "jvmTest",
                FeatureSourceSets.FEATURE_SOURCE_SETS_OPTION to "login.feature=iosSimulatorArm64Test",
            ),
        )
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        assertTrue(outcome.generatedSources.isEmpty(), "the feature does not run here: ${outcome.generatedSources}")
        assertTrue(File(sharedDir, "gen/limited/LoginStepsSpec.kt").isFile, "the shared spec is still written")
    }

    @Test
    fun `a concrete shared class that does not implement its spec is an error`() {
        val outcome = KspTestSupport.compile(
            features = feature,
            sources = listOf(
                KspTestSupport.source(
                    "LoginSteps.kt",
                    """
                    package gen.wrong

                    import io.mcol.behave.annotations.BehaveFeature

                    @BehaveFeature("login.feature")
                    class LoginSteps {
                        suspend fun theUserIsOnTheLoginScreen() {}
                        suspend fun theUserLogsInAs(string: String) {}
                    }
                    """.trimIndent(),
                ),
            ),
            options = mapOf(SharedSpec.DIR_OPTION to sharedDir.absolutePath, SharedSpec.WRITER_OPTION to "true"),
        )
        assertEquals(KotlinCompilation.ExitCode.COMPILATION_ERROR, outcome.exitCode, outcome.messages)
        assertContains(outcome.messages, "must implement LoginStepsSpec")
    }

    @Test
    fun `only classes under the shared source directories are shared`() {
        val outcome = KspTestSupport.compile(
            features = feature,
            sources = listOf(
                KspTestSupport.source(
                    "LoginSteps.kt",
                    """
                    package gen.pertarget

                    import io.mcol.behave.annotations.BehaveFeature

                    @BehaveFeature("login.feature", generateTest = false)
                    class LoginSteps : LoginStepsSpec {
                        override suspend fun theUserIsOnTheLoginScreen() {}
                        override suspend fun theUserLogsInAs(string: String) {}
                    }
                    """.trimIndent(),
                ),
            ),
            options = mapOf(
                SharedSpec.DIR_OPTION to sharedDir.absolutePath,
                SharedSpec.WRITER_OPTION to "true",
                // A directory no test source lives in: the class is a per-target one.
                SharedSpec.SOURCE_DIRS_OPTION to File(sharedDir, "nowhere/commonTest/kotlin").absolutePath,
            ),
        )
        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        assertTrue(outcome.hasGenerated("LoginStepsSpec"), "spec generated into the compilation as usual: ${outcome.generatedSources}")
        assertFalse(File(sharedDir, "gen/pertarget/LoginStepsSpec.kt").exists(), "nothing shared")
    }
}
