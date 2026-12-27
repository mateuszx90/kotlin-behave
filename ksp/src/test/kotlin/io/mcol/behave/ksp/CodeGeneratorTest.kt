package io.mcol.behave.ksp

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CodeGeneratorTest {
    @Test
    fun `escapeStepExpression escapes dots`() {
        assertEquals("I have a collection \\.", CodeGenerator.escapeStepExpression("I have a collection ."))
    }

    @Test
    fun `escapeStepExpression does not escape inside placeholders`() {
        assertEquals("value is {int}", CodeGenerator.escapeStepExpression("value is {int}"))
    }

    @Test
    fun `escapeStepExpression escapes parens outside placeholders`() {
        assertEquals("click \\(ok\\)", CodeGenerator.escapeStepExpression("click (ok)"))
    }

    @Test
    fun `replaceOutlineVariables converts variable tokens to word`() {
        assertEquals("I am logged in as {word}", CodeGenerator.replaceOutlineVariables("I am logged in as <role>"))
    }

    @Test
    fun `replaceQuotedLiterals converts quoted literal to string placeholder`() {
        assertEquals("I see the question word {string}", CodeGenerator.replaceQuotedLiterals("I see the question word \"pies\""))
    }

    @Test
    fun `replaceQuotedLiterals converts quoted outline variable to string placeholder`() {
        assertEquals("I type {string} in the answer field", CodeGenerator.replaceQuotedLiterals("I type \"<answer>\" in the answer field"))
    }

    @Test
    fun `replaceQuotedLiterals then replaceOutlineVariables handles unquoted variable`() {
        val text = "I see <type> feedback"
        val result = CodeGenerator.replaceOutlineVariables(CodeGenerator.replaceQuotedLiterals(text))
        assertEquals("I see {word} feedback", result)
    }

    @Test
    fun `replaceOutlineVariablesTyped emits the placeholder matching each inferred type`() {
        val varTypes = mapOf("count" to "Int", "ratio" to "Double", "enabled" to "Boolean", "big" to "Long")
        val result = CodeGenerator.replaceOutlineVariablesTyped(
            "values <count> <ratio> <enabled> <big>",
            varTypes,
        )
        assertEquals("values {int} {double} {boolean} {long}", result)
    }

    @Test
    fun `replaceOutlineVariablesTyped falls back to word for untyped or String variables`() {
        // 'label' is absent from the map (mixed/String column) → stays {word}; 'n' is typed Int.
        val result = CodeGenerator.replaceOutlineVariablesTyped(
            "tick <n> times for <label>",
            mapOf("n" to "Int"),
        )
        assertEquals("tick {int} times for {word}", result)
    }

    @Test
    fun `renders interface with no-param method`() {
        val iface =
            CodeGenerator.GeneratedInterface(
                packageName = "com.example",
                interfaceName = "LoginStepsSpec",
                implementingClassName = "LoginSteps",
                featurePath = "features/login.feature",
                generateTest = true,
                hasScenarioRunner = false,
                hasBeforeScenario = false,
                hasAfterScenario = false,
                steps =
                listOf(
                    CodeGenerator.GeneratedStep(
                        methodName = "givenIAmOnTheLoginPage",
                        params = emptyList(),
                        stepExpression = "I am on the login page",
                        originalKeyword = "Given",
                        originalText = "I am on the login page",
                    ),
                ),
                rowClasses = emptyList(),
            )
        val source = CodeGenerator.render(iface)
        assertTrue(source.contains("interface LoginStepsSpec"))
        assertTrue(source.contains("suspend fun givenIAmOnTheLoginPage()"))
        assertTrue(source.contains("companion object"))
        assertTrue(source.contains("fun steps(factory: () -> LoginStepsSpec)"))
        assertTrue(source.contains("ctx.givenIAmOnTheLoginPage()"))
    }

    @Test
    fun `renders interface with typed params`() {
        val iface =
            CodeGenerator.GeneratedInterface(
                packageName = "com.example",
                interfaceName = "StepsSpec",
                implementingClassName = "Steps",
                featurePath = "features/test.feature",
                generateTest = true,
                hasScenarioRunner = false,
                hasBeforeScenario = false,
                hasAfterScenario = false,
                steps =
                listOf(
                    CodeGenerator.GeneratedStep(
                        methodName = "whenIEnterAsUsername",
                        params = listOf(CodeGenerator.StepParam("string", "String")),
                        stepExpression = "I enter {string} as username",
                        originalKeyword = "When",
                        originalText = "I enter {string} as username",
                    ),
                ),
                rowClasses = emptyList(),
            )
        val source = CodeGenerator.render(iface)
        assertTrue(source.contains("suspend fun whenIEnterAsUsername(string: String)"))
        assertTrue(source.contains("ctx.whenIEnterAsUsername("))
    }

    @Test
    fun `rendered source includes package declaration`() {
        val iface =
            CodeGenerator.GeneratedInterface(
                packageName = "io.mcol.test",
                interfaceName = "FooSpec",
                implementingClassName = "Foo",
                featurePath = "features/foo.feature",
                generateTest = false,
                hasScenarioRunner = false,
                hasBeforeScenario = false,
                hasAfterScenario = false,
                steps = emptyList(),
                rowClasses = emptyList(),
            )
        assertTrue(CodeGenerator.render(iface).startsWith("// Generated by kotlin-behave KSP"))
        assertTrue(CodeGenerator.render(iface).contains("package io.mcol.test"))
    }

    @Test
    fun `renders generated val and test class when generateTest is true`() {
        val iface =
            CodeGenerator.GeneratedInterface(
                packageName = "com.example",
                interfaceName = "LoginStepsSpec",
                implementingClassName = "LoginSteps",
                featurePath = "features/login.feature",
                generateTest = true,
                hasScenarioRunner = false,
                hasBeforeScenario = false,
                hasAfterScenario = false,
                steps = emptyList(),
                rowClasses = emptyList(),
            )
        val source = CodeGenerator.render(iface)
        assertTrue(source.contains("val generatedLoginSteps = LoginStepsSpec.steps { LoginSteps() }"))
        assertTrue(source.contains("class LoginGherkinTest : FreeSpec({"))
        assertTrue(source.contains("""gherkin("features/login.feature", generatedLoginSteps)"""))
        assertFalse(source.contains("ScenarioRunner"))
    }

    @Test
    fun `embeds and self-registers feature text into FeatureRegistry when featureText is set`() {
        val iface =
            CodeGenerator.GeneratedInterface(
                packageName = "com.example",
                interfaceName = "LoginStepsSpec",
                implementingClassName = "LoginSteps",
                featurePath = "features/login.feature",
                featureText = "Feature: Login\n  Scenario: \"quote\" and \$var\n    Given x",
                generateTest = true,
                hasScenarioRunner = false,
                hasBeforeScenario = false,
                hasAfterScenario = false,
                steps = emptyList(),
                rowClasses = emptyList(),
            )
        val source = CodeGenerator.render(iface)
        // Registration is emitted inside the FreeSpec, before gherkin(...), so the feature loads on
        // platforms without runtime resource IO (browser JS, wasmJs, native sandbox).
        assertTrue(source.contains("""io.mcol.behave.runner.FeatureRegistry.register("features/login.feature", """"))
        val registerIdx = source.indexOf("FeatureRegistry.register")
        val gherkinIdx = source.indexOf("gherkin(\"features/login.feature\"")
        assertTrue(registerIdx in 0 until gherkinIdx, "register must be emitted before gherkin()")
        // Special characters in the feature text are escaped into a valid Kotlin string literal.
        assertTrue(source.contains("""\"quote\""""))
        assertTrue(source.contains("""\${'$'}var"""))
        assertTrue(source.contains("""\n"""))
    }

    @Test
    fun `omits feature registration when featureText is empty`() {
        val iface =
            CodeGenerator.GeneratedInterface(
                packageName = "com.example",
                interfaceName = "LoginStepsSpec",
                implementingClassName = "LoginSteps",
                featurePath = "features/login.feature",
                generateTest = true,
                hasScenarioRunner = false,
                hasBeforeScenario = false,
                hasAfterScenario = false,
                steps = emptyList(),
                rowClasses = emptyList(),
            )
        assertFalse(CodeGenerator.render(iface).contains("FeatureRegistry.register"))
    }

    @Test
    fun `renders per-scenario runner when hasScenarioRunner is true`() {
        val iface =
            CodeGenerator.GeneratedInterface(
                packageName = "com.example",
                interfaceName = "LoginStepsSpec",
                implementingClassName = "LoginSteps",
                featurePath = "features/login.feature",
                generateTest = true,
                hasScenarioRunner = true,
                hasBeforeScenario = false,
                hasAfterScenario = false,
                steps = emptyList(),
                rowClasses = emptyList(),
            )
        val source = CodeGenerator.render(iface)
        assertTrue(source.contains("val generatedLoginSteps"))
        assertTrue(source.contains("class LoginGherkinTest : FreeSpec({"))
        assertTrue(source.contains("(ctx as ScenarioRunner).runScenario(ctx, run)"))
        assertTrue(source.contains("import io.mcol.behave.steps.ScenarioRunner"))
    }

    @Test
    fun `skips ScenarioRunner import when hasScenarioRunner is false`() {
        val iface =
            CodeGenerator.GeneratedInterface(
                packageName = "com.example",
                interfaceName = "LoginStepsSpec",
                implementingClassName = "LoginSteps",
                featurePath = "features/login.feature",
                generateTest = true,
                hasScenarioRunner = false,
                hasBeforeScenario = false,
                hasAfterScenario = false,
                steps = emptyList(),
                rowClasses = emptyList(),
            )
        val source = CodeGenerator.render(iface)
        assertFalse(source.contains("import io.mcol.behave.steps.ScenarioRunner"))
        assertFalse(source.contains("runScenario"))
    }

    @Test
    fun `registers Before hook when hasBeforeScenario is true`() {
        val iface =
            CodeGenerator.GeneratedInterface(
                packageName = "com.example",
                interfaceName = "LoginStepsSpec",
                implementingClassName = "LoginSteps",
                featurePath = "features/login.feature",
                generateTest = true,
                hasScenarioRunner = false,
                hasBeforeScenario = true,
                hasAfterScenario = false,
                steps = emptyList(),
                rowClasses = emptyList(),
            )
        val source = CodeGenerator.render(iface)
        assertTrue(source.contains("import io.mcol.behave.steps.BeforeScenario"))
        assertTrue(source.contains("(ctx as BeforeScenario).beforeScenario()"))
        assertFalse(source.contains("AfterScenario"))
    }

    @Test
    fun `registers After hook when hasAfterScenario is true`() {
        val iface =
            CodeGenerator.GeneratedInterface(
                packageName = "com.example",
                interfaceName = "LoginStepsSpec",
                implementingClassName = "LoginSteps",
                featurePath = "features/login.feature",
                generateTest = true,
                hasScenarioRunner = false,
                hasBeforeScenario = false,
                hasAfterScenario = true,
                steps = emptyList(),
                rowClasses = emptyList(),
            )
        val source = CodeGenerator.render(iface)
        assertTrue(source.contains("import io.mcol.behave.steps.AfterScenario"))
        assertTrue(source.contains("import io.mcol.behave.steps.ScenarioInfo"))
        assertTrue(source.contains("(ctx as AfterScenario).afterScenario(info)"))
        assertFalse(source.contains("BeforeScenario"))
    }

    @Test
    fun `registers both hooks when both interfaces present`() {
        val iface =
            CodeGenerator.GeneratedInterface(
                packageName = "com.example",
                interfaceName = "LoginStepsSpec",
                implementingClassName = "LoginSteps",
                featurePath = "features/login.feature",
                generateTest = true,
                hasScenarioRunner = false,
                hasBeforeScenario = true,
                hasAfterScenario = true,
                steps = emptyList(),
                rowClasses = emptyList(),
            )
        val source = CodeGenerator.render(iface)
        assertTrue(source.contains(".also { defs ->"))
        assertTrue(source.contains("(ctx as BeforeScenario).beforeScenario()"))
        assertTrue(source.contains("(ctx as AfterScenario).afterScenario(info)"))
    }

    @Test
    fun `no hooks registered when neither interface present`() {
        val iface =
            CodeGenerator.GeneratedInterface(
                packageName = "com.example",
                interfaceName = "LoginStepsSpec",
                implementingClassName = "LoginSteps",
                featurePath = "features/login.feature",
                generateTest = true,
                hasScenarioRunner = false,
                hasBeforeScenario = false,
                hasAfterScenario = false,
                steps = emptyList(),
                rowClasses = emptyList(),
            )
        val source = CodeGenerator.render(iface)
        assertFalse(source.contains(".also"))
        assertFalse(source.contains("BeforeScenario"))
        assertFalse(source.contains("AfterScenario"))
    }

    @Test
    fun `skips generated val and test class when generateTest is false`() {
        val iface =
            CodeGenerator.GeneratedInterface(
                packageName = "com.example",
                interfaceName = "LoginStepsSpec",
                implementingClassName = "LoginSteps",
                featurePath = "features/login.feature",
                generateTest = false,
                hasScenarioRunner = false,
                hasBeforeScenario = false,
                hasAfterScenario = false,
                steps = emptyList(),
                rowClasses = emptyList(),
            )
        val source = CodeGenerator.render(iface)
        assertFalse(source.contains("val generatedLoginSteps"))
        assertFalse(source.contains("class LoginGherkinTest"))
    }

    @Test
    fun `builtinTypes maps standard placeholders`() {
        assertEquals("String", CodeGenerator.builtinTypes["string"])
        assertEquals("Int", CodeGenerator.builtinTypes["int"])
        assertEquals("Long", CodeGenerator.builtinTypes["long"])
        assertEquals("Float", CodeGenerator.builtinTypes["float"])
        assertEquals("Double", CodeGenerator.builtinTypes["double"])
        assertEquals("String", CodeGenerator.builtinTypes["word"])
    }

    @Test
    fun `builtinTypes includes boolean mapping`() {
        assertEquals("Boolean", CodeGenerator.builtinTypes["boolean"])
    }

    @Test
    fun `replaceNumberLiterals replaces standalone integer with int placeholder`() {
        assertEquals(
            "I create a recipe with {int} portions named {string}",
            CodeGenerator.replaceNumberLiterals("I create a recipe with 4 portions named {string}"),
        )
    }

    @Test
    fun `replaceNumberLiterals replaces standalone double with double placeholder`() {
        assertEquals("the value is {double}", CodeGenerator.replaceNumberLiterals("the value is 5.5"))
    }

    @Test
    fun `replaceNumberLiterals does not match numbers embedded in words`() {
        assertEquals("step2go is fun", CodeGenerator.replaceNumberLiterals("step2go is fun"))
    }

    @Test
    fun `replaceNumberLiterals handles negative integers`() {
        assertEquals("I have {int} items", CodeGenerator.replaceNumberLiterals("I have -3 items"))
    }

    @Test
    fun `replaceNumberLiterals handles negative doubles`() {
        assertEquals("temperature is {double}", CodeGenerator.replaceNumberLiterals("temperature is -1.5"))
    }

    @Test
    fun `replaceNumberLiterals does not match number followed by period at end`() {
        assertEquals("there are 4.", CodeGenerator.replaceNumberLiterals("there are 4."))
    }

    @Test
    fun `replaceNumberLiterals matches double first before integer`() {
        assertEquals("value {double} and {int}", CodeGenerator.replaceNumberLiterals("value 5.5 and 3"))
    }

    @Test
    fun `replaceNumberLiterals does not touch numbers inside existing placeholders`() {
        assertEquals("I have {int} items", CodeGenerator.replaceNumberLiterals("I have {int} items"))
    }

    @Test
    fun `replaceNumberLiterals does not match hyphenated word before number`() {
        assertEquals("re-enter {int} items", CodeGenerator.replaceNumberLiterals("re-enter 5 items"))
    }

    // region @Type built-in conversions --------------------------------------

    private fun ifaceWithConversion(targetType: String) = CodeGenerator.GeneratedInterface(
        packageName = "com.example",
        interfaceName = "TypeStepsSpec",
        implementingClassName = "TypeSteps",
        featurePath = "features/type.feature",
        generateTest = false,
        hasScenarioRunner = false,
        hasBeforeScenario = false,
        hasAfterScenario = false,
        steps = listOf(
            CodeGenerator.GeneratedStep(
                methodName = "theValueIs",
                params = listOf(CodeGenerator.StepParam("string", "String")),
                stepExpression = "the value is {string}",
                originalKeyword = "Given",
                originalText = "the value is {string}",
                typeConversions = mapOf(0 to targetType),
            ),
        ),
        rowClasses = emptyList(),
    )

    @Test
    fun `enum Type without a converter generates a case-insensitive toEnum`() {
        val source = CodeGenerator.render(ifaceWithConversion("com.example.Color"))
        assertTrue(
            source.contains("io.mcol.behave.gherkin.ValueValidation.toEnum(params[0] as String, com.example.Color.values(), \"Color\")"),
            "Expected enum toEnum conversion, got:\n$source",
        )
    }

    @Test
    fun `Duration Type uses the built-in parse without a hand-written converter`() {
        val source = CodeGenerator.render(ifaceWithConversion("kotlin.time.Duration"))
        assertTrue(
            source.contains("io.mcol.behave.gherkin.ValueValidation.toDuration((params[0] as String))"),
            "Expected the Duration built-in parse, got:\n$source",
        )
        assertFalse(source.contains("Duration.valueOf"), "Duration must not fall through to enum valueOf")
    }

    @Test
    fun `builtinScalarConversions exposes Duration`() {
        assertTrue("kotlin.time.Duration" in CodeGenerator.builtinScalarConversions)
    }

    // endregion
}

class StringLiteralEscapingTest {
    @Test
    fun `escapes everything a Kotlin string literal needs`() {
        assertEquals(
            "say \\\"hi\\\" for \\$5\\\\ tab\\t cr\\r nl\\n bell\\u0007",
            CodeGenerator.escapeStringLiteral("say \"hi\" for $5\\ tab\t cr\r nl\n bell\u0007"),
        )
    }
}
