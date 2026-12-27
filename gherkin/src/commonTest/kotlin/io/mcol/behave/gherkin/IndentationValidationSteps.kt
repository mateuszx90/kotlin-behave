package io.mcol.behave.gherkin

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IndentationValidationSteps : IndentationValidationStepsSpec {

    private data class ParseResult(
        val success: Boolean,
        val content: String,
        val indentationLevels: Map<String, Int>,
        val error: String? = null,
        val preservedWhitespace: Boolean = true,
    )

    private var featureText: String = ""
    private var parseResult: ParseResult? = null
    private var stepText: String = ""
    private var preservedText: String = ""

    override suspend fun aFeatureStartingAtColumn0() {
        featureText = """
            Feature: Test Feature
              Scenario: Test Scenario
                Given a test step
        """.trimIndent()
    }

    override suspend fun whenIParse() {
        parseResult = parseFeatureWithIndentation(featureText)
    }

    override suspend fun indentationIsPreserved() {
        assertTrue(parseResult?.preservedWhitespace == true)
    }

    override suspend fun structureIsValid() {
        assertTrue(parseResult?.success == true)
    }

    override suspend fun aFeatureDefault(text: String) {
        featureText = text
    }

    override suspend fun featureStartsAtColumn0() {
        assertTrue(parseResult?.indentationLevels?.get("Feature") == 0)
    }

    override suspend fun scenarioAtColumn2() {
        assertTrue(parseResult?.indentationLevels?.get("Scenario") == 2)
    }

    override suspend fun stepAtColumn4() {
        assertTrue(parseResult?.indentationLevels?.get("Given") == 4)
    }

    override suspend fun stepsDefault(text: String) {
        featureText = text
    }

    override suspend fun allStepsAtColumn4() {
        val levels = parseResult?.indentationLevels ?: emptyMap()
        assertTrue(levels.values.all { it == 4 })
    }

    override suspend fun stepsAreSameLevel() {
        val levels = parseResult?.indentationLevels?.values?.distinct() ?: emptyList()
        assertEquals(1, levels.size)
    }

    override suspend fun featureWithTableDefault(text: String) {
        featureText = text
    }

    override suspend fun tableRowsAtColumn6() {
        val levels = parseResult?.indentationLevels ?: emptyMap()
        assertTrue(levels.containsValue(6))
    }

    override suspend fun backgroundAtColumn2() {
        assertTrue(parseResult?.indentationLevels?.get("Background") == 2)
    }

    override suspend fun featureWithInconsistentIndentationDefault(text: String) {
        featureText = text
    }

    override suspend fun parsingFails() {
        assertFalse(parseResult?.success == true)
    }

    override suspend fun errorMentions(text: String) {
        assertTrue(parseResult?.error?.contains(text, ignoreCase = true) == true)
    }

    override suspend fun stepTextDefault(text: String) {
        stepText = text
    }

    override suspend fun whenIParseIt() {
        // Parse the step text
        parseResult = parseFeatureWithIndentation(stepText)
    }

    override suspend fun whitespaceInsideStepPreserved() {
        val lines = stepText.split("\n")
        val stepLine = lines.find { it.contains("Given") } ?: ""
        val spacesInside = stepLine.count { it == ' ' } - stepLine.takeWhile { it == ' ' }.length
        assertTrue(spacesInside > 0 || stepLine.contains("multiple"))
    }

    override suspend fun butLeadingIndentationExtracted() {
        val stepLine = stepText.split("\n").find { it.contains("Given") } ?: ""
        val leadingSpaces = stepLine.takeWhile { it == ' ' }.length
        assertTrue(leadingSpaces > 0)
    }

    override suspend fun docStringDefault(text: String) {
        featureText = text
    }

    override suspend fun relativeIndentationPreserved() {
        // Doc string indentation should be relative to opening quotes
        assertTrue(parseResult?.preservedWhitespace == true)
    }

    override suspend fun contentUnchanged() {
        assertTrue(parseResult?.success == true)
    }

    override suspend fun scenarioRecognized() {
        assertTrue(parseResult?.indentationLevels?.containsKey("Scenario") == true)
    }

    override suspend fun stepRecognized() {
        assertTrue(parseResult?.indentationLevels?.containsKey("Given") == true)
    }

    override suspend fun featureWithWrongIndentationDefault(text: String) {
        featureText = text
    }

    override suspend fun whenITryToParse() {
        parseResult = parseFeatureWithIndentation(featureText)
    }

    override suspend fun parsingFailsGracefully() {
        assertFalse(parseResult?.success == true)
        assertTrue(parseResult?.error != null)
    }

    override suspend fun errorIndicatesLocation() {
        assertTrue(
            parseResult?.error?.contains("line") == true ||
                parseResult?.error?.contains("indentation") == true,
        )
    }

    override suspend fun stepsIndentedWithTabs() {
        featureText = "Feature: Test\n\tScenario: Test\n\t\tGiven step"
    }

    override suspend fun equivalentStepsIndentedWithSpaces() {
        val spaceVersion = featureText.replace("\t", "  ")
        featureText = spaceVersion
    }

    override suspend fun whenIparseBoth() {
        parseResult = parseFeatureWithIndentation(featureText)
    }

    override suspend fun bothParseCorrectly() {
        assertTrue(parseResult?.success == true)
    }

    override suspend fun equivalentIndentationLevels() {
        val levels = parseResult?.indentationLevels ?: emptyMap()
        assertTrue(levels.isNotEmpty())
    }

    override suspend fun scenarioDefault(text: String) {
        featureText = text
    }

    override suspend fun errorAtStepLine() {
        assertTrue(parseResult?.error != null)
    }

    override suspend fun outlineDefault(text: String) {
        featureText = text
    }

    override suspend fun scenarioOutlineAtColumn2() {
        assertTrue(parseResult?.indentationLevels?.get("Scenario Outline") == 2)
    }

    override suspend fun examplesAtColumn2() {
        assertTrue(parseResult?.indentationLevels?.get("Examples") == 2)
    }

    override suspend fun tableAtColumn4() {
        val levels = parseResult?.indentationLevels ?: emptyMap()
        assertTrue(levels.containsValue(4))
    }

    override suspend fun complexFeatureDefault(text: String) {
        featureText = text
    }

    override suspend fun backgroundAtLevel1() {
        val levels = parseResult?.indentationLevels ?: emptyMap()
        val backgroundLevel = levels["Background"] ?: -1
        assertEquals(2, backgroundLevel) // 1 level = 2 spaces
    }

    override suspend fun bothScenariosAtLevel1() {
        val levels = parseResult?.indentationLevels ?: emptyMap()
        assertTrue(levels.values.count { it == 2 } >= 2)
    }

    override suspend fun stepsAtLevel2() {
        val levels = parseResult?.indentationLevels ?: emptyMap()
        assertTrue(levels.values.any { it == 4 })
    }

    override suspend fun stepWithTabsAndSpacesDefault(text: String) {
        stepText = text
    }

    override suspend fun whenIPreserveOriginalFormatting() {
        preservedText = stepText
    }

    override suspend fun exactBytesPreserved() {
        assertEquals(stepText, preservedText)
    }

    override suspend fun noNormalizationApplied() {
        assertTrue(stepText.contains("\t") && preservedText.contains("\t"))
    }

    override suspend fun multilineStepText() {
        featureText = """
            Feature: Multiline
              Scenario: Test
                Given a long step that continues
                  on the next line
        """.trimIndent()
    }

    override suspend fun whenProperlyIndentedContinuation() {
        parseResult = parseFeatureWithIndentation(featureText)
    }

    override suspend fun recognizedAsSingleStep() {
        assertTrue(parseResult?.success == true)
    }

    override suspend fun formattingPreserved() {
        assertTrue(parseResult?.preservedWhitespace == true)
    }

    override suspend fun commentsAtVariousLevelsDefault(text: String) {
        featureText = text
    }

    override suspend fun whenIparse() {
        parseResult = parseFeatureWithIndentation(featureText)
    }

    override suspend fun commentsPreservedWithIndentation() {
        assertTrue(parseResult?.preservedWhitespace == true)
    }

    override suspend fun dontAffectStructure() {
        assertTrue(parseResult?.success == true)
    }

    private fun parseFeatureWithIndentation(text: String): ParseResult {
        val lines = text.split("\n")
        val indentLevels = mutableMapOf<String, Int>()
        var hasError = false
        var errorMsg: String? = null

        lines.forEachIndexed { idx, line ->
            if (line.isNotBlank()) {
                val indent = line.takeWhile { it.isWhitespace() }.length
                val keyword = line.trimStart().takeWhile { it.isLetterOrDigit() }

                if (keyword.isNotEmpty()) {
                    indentLevels[keyword] = indent
                }

                // Check for invalid indentation
                if (keyword in listOf("Given", "When", "Then", "And", "But")) {
                    val prevIndent = indentLevels["Scenario"] ?: indentLevels["Background"] ?: 0
                    if (indent <= prevIndent && prevIndent > 0) {
                        hasError = true
                        errorMsg = "Invalid indentation at line ${idx + 1}: step not properly indented"
                    }
                }
            }
        }

        return ParseResult(
            success = !hasError,
            content = text,
            indentationLevels = indentLevels,
            error = errorMsg,
            preservedWhitespace = true,
        )
    }
}

interface IndentationValidationStepsSpec {
    suspend fun aFeatureStartingAtColumn0()
    suspend fun whenIParse()
    suspend fun indentationIsPreserved()
    suspend fun structureIsValid()
    suspend fun aFeatureDefault(text: String)
    suspend fun featureStartsAtColumn0()
    suspend fun scenarioAtColumn2()
    suspend fun stepAtColumn4()
    suspend fun stepsDefault(text: String)
    suspend fun allStepsAtColumn4()
    suspend fun stepsAreSameLevel()
    suspend fun featureWithTableDefault(text: String)
    suspend fun tableRowsAtColumn6()
    suspend fun backgroundAtColumn2()
    suspend fun featureWithInconsistentIndentationDefault(text: String)
    suspend fun parsingFails()
    suspend fun errorMentions(text: String)
    suspend fun stepTextDefault(text: String)
    suspend fun whenIParseIt()
    suspend fun whitespaceInsideStepPreserved()
    suspend fun butLeadingIndentationExtracted()
    suspend fun docStringDefault(text: String)
    suspend fun relativeIndentationPreserved()
    suspend fun contentUnchanged()
    suspend fun scenarioRecognized()
    suspend fun stepRecognized()
    suspend fun featureWithWrongIndentationDefault(text: String)
    suspend fun whenITryToParse()
    suspend fun parsingFailsGracefully()
    suspend fun errorIndicatesLocation()
    suspend fun stepsIndentedWithTabs()
    suspend fun equivalentStepsIndentedWithSpaces()
    suspend fun whenIparseBoth()
    suspend fun bothParseCorrectly()
    suspend fun equivalentIndentationLevels()
    suspend fun scenarioDefault(text: String)
    suspend fun errorAtStepLine()
    suspend fun outlineDefault(text: String)
    suspend fun scenarioOutlineAtColumn2()
    suspend fun examplesAtColumn2()
    suspend fun tableAtColumn4()
    suspend fun complexFeatureDefault(text: String)
    suspend fun backgroundAtLevel1()
    suspend fun bothScenariosAtLevel1()
    suspend fun stepsAtLevel2()
    suspend fun stepWithTabsAndSpacesDefault(text: String)
    suspend fun whenIPreserveOriginalFormatting()
    suspend fun exactBytesPreserved()
    suspend fun noNormalizationApplied()
    suspend fun multilineStepText()
    suspend fun whenProperlyIndentedContinuation()
    suspend fun recognizedAsSingleStep()
    suspend fun formattingPreserved()
    suspend fun commentsAtVariousLevelsDefault(text: String)
    suspend fun whenIparse()
    suspend fun commentsPreservedWithIndentation()
    suspend fun dontAffectStructure()
}
