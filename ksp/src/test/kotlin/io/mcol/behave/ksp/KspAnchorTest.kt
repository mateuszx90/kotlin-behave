package io.mcol.behave.ksp

import com.tschuchort.compiletesting.KotlinCompilation
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/**
 * An abstract `@BehaveFeature` class (step bodies in a shared source set) gets its concrete
 * anchor generated, and `behave.featureSourceSets` keeps a feature out of other source sets.
 */
class KspAnchorTest {

    private val feature = mapOf(
        "login.feature" to
            """
            Feature: Login
                Scenario: x
                    Given the user is on the login screen
                    When the user logs in as "emilys"
            """.trimIndent(),
    )

    private val abstractSteps = KspTestSupport.source(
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
    )

    @Test
    fun `an abstract BehaveFeature class gets a generated anchor the test class instantiates`() {
        val outcome = KspTestSupport.compile(features = feature, sources = listOf(abstractSteps))

        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        val generated = outcome.generated("LoginStepsSpec")
        assertContains(generated, "class LoginStepsImpl : LoginSteps(), LoginStepsSpec")
        assertContains(generated, "LoginStepsSpec.steps { LoginStepsImpl() }")
        // Names still come from the annotated class, not from the anchor.
        assertContains(generated, "val generatedLoginSteps")
        assertContains(generated, "class LoginGherkinTest")
    }

    @Test
    fun `a concrete BehaveFeature class gets no anchor`() {
        val outcome = KspTestSupport.compile(
            features = feature,
            sources = listOf(
                KspTestSupport.source(
                    "LoginSteps.kt",
                    """
                    package gen.concrete

                    import io.mcol.behave.annotations.BehaveFeature

                    @BehaveFeature("login.feature")
                    class LoginSteps : LoginStepsSpec {
                        override suspend fun theUserIsOnTheLoginScreen() {}
                        override suspend fun theUserLogsInAs(string: String) {}
                    }
                    """.trimIndent(),
                ),
            ),
        )

        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        val generated = outcome.generated("LoginStepsSpec")
        assertFalse(generated.contains("LoginStepsImpl"), generated)
        assertContains(generated, "LoginStepsSpec.steps { LoginSteps() }")
    }

    @Test
    fun `a feature limited to other source sets generates nothing here`() {
        val outcome = KspTestSupport.compile(
            features = feature,
            sources = listOf(abstractSteps),
            options = mapOf(
                "behave.sourceSet" to "androidUnitTest",
                "behave.featureSourceSets" to "login.feature=androidInstrumentedTest,iosSimulatorArm64Test",
            ),
        )

        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        assertNull(outcome.generatedOrNull("LoginStepsSpec"))
    }

    @Test
    fun `a feature listed for this source set is generated`() {
        val outcome = KspTestSupport.compile(
            features = feature,
            sources = listOf(abstractSteps),
            options = mapOf(
                "behave.sourceSet" to "androidInstrumentedTest",
                "behave.featureSourceSets" to "other.feature=jvmTest;login.feature=androidInstrumentedTest,iosSimulatorArm64Test",
            ),
        )

        assertEquals(KotlinCompilation.ExitCode.OK, outcome.exitCode, outcome.messages)
        assertContains(outcome.generated("LoginStepsSpec"), "class LoginStepsImpl")
    }
}
