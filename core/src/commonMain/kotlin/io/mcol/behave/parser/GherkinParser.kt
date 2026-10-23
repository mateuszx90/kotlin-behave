package io.mcol.behave.parser

import io.mcol.behave.model.*
import io.mcol.behave.parser.GherkinLine.dataTableCells
import io.mcol.behave.parser.GherkinLine.isDocStringFence
import io.mcol.behave.parser.GherkinLine.isExamplesStart
import io.mcol.behave.parser.GherkinLine.isOutlineStart
import io.mcol.behave.parser.GherkinLine.isRuleStart
import io.mcol.behave.parser.GherkinLine.isScenarioDeclaration
import io.mcol.behave.parser.GherkinLine.parseTableRow
import io.mcol.behave.parser.GherkinLine.parseTags

object GherkinParser {

    /** Result of reading a Doc String: its de-indented [content], optional [contentType] declared
     *  after the opening fence (```json -> "json"), and [nextIndex] = the line after the close. */
    internal data class DocString(val content: String, val contentType: String?, val nextIndex: Int)

    /**
     * Read a Doc String that opens at [openIndex] (a line whose trimmed form starts with `"""` or
     * ` ``` `). Returns the de-indented content (lines joined by `\n`, comments/blank lines kept
     * verbatim), the content type declared after the opening fence (if any), and the index of the
     * line AFTER the closing fence. The opening fence's column sets how much leading whitespace is
     * stripped from each content line (Gherkin indentation rule).
     */
    internal fun extractDocString(rawLines: List<String>, openIndex: Int): DocString {
        val openRaw = rawLines[openIndex]
        val fence = if (openRaw.trim().startsWith("```")) "```" else "\"\"\""
        val indent = openRaw.indexOf(fence).coerceAtLeast(0)
        // Anything after the opening fence is the content type (media type); the closing fence is bare.
        val contentType = openRaw.trim().removePrefix(fence).trim().ifEmpty { null }
        val content = mutableListOf<String>()
        var i = openIndex + 1
        while (i < rawLines.size && rawLines[i].trim() != fence) {
            val l = rawLines[i]
            var k = 0
            while (k < indent && k < l.length && l[k].isWhitespace()) k++
            content.add(l.substring(k))
            i++
        }
        val next = if (i < rawLines.size) i + 1 else i // skip closing fence when present
        return DocString(content.joinToString("\n"), contentType, next)
    }

    /** Which element (if any) is currently absorbing free-text lines as its description. */
    private enum class DescTarget { FEATURE, SCENARIO }

    fun parse(input: String): Feature {
        // Translate localized keywords (`# language:`) to canonical English first, so everything
        // below stays English-only. English input is returned unchanged by the translator.
        // Keep raw lines: comments/blank lines are skipped inline so they are NOT stripped from
        // inside a Doc String (where `#` and blank lines are literal content).
        val rawLines = io.mcol.behave.gherkin.GherkinI18n.toCanonical(input).lines()

        var featureName = ""
        var featureTags = emptySet<String>()
        var background: Background? = null
        val scenarios = mutableListOf<Scenario>()

        var currentScenarioName: String? = null
        var currentScenarioTags = emptySet<String>()
        var isOutline = false
        var isBackground = false
        var currentSteps = mutableListOf<Step>()
        var exampleHeaders = listOf<String>()
        var exampleTags = emptySet<String>()
        var inExamples = false
        var pendingTags = emptySet<String>()

        // Description/comments: mirror pendingTags exactly — comments accumulate as they are seen
        // and are claimed by whichever Feature:/Scenario: declaration comes next; description lines
        // accumulate only while collectingDescriptionFor names the element currently being declared.
        var pendingComments = mutableListOf<String>()
        var featureComments = listOf<String>()
        var currentScenarioComments = listOf<String>()
        var collectingDescriptionFor: DescTarget? = null
        val featureDescriptionLines = mutableListOf<String>()
        var currentScenarioDescriptionLines = mutableListOf<String>()

        // DataTable tracking: accumulate table rows for the most recently seen step
        var pendingStep: Step? = null
        var tableHeaders: List<String> = emptyList()
        var tableRows: MutableList<Map<String, String?>> = mutableListOf()

        // Rule (Gherkin 6+): scenarios under a Rule also run the Rule's own Background, in addition
        // to the feature Background. We bake the Rule Background into each Rule scenario's steps; the
        // feature Background is still prepended by the runner, giving feature-bg → rule-bg → steps.
        var inRule = false
        var collectingRuleBackground = false
        var ruleBackground = listOf<Step>()
        var ruleTags = emptySet<String>() // tags on the current Rule:, inherited by its scenarios

        fun flushPendingStep() {
            pendingStep?.let { step ->
                val final = if (tableRows.isNotEmpty()) step.copy(dataTable = DataTable(tableRows.toList())) else step
                currentSteps.add(final)
            }
            pendingStep = null
            tableHeaders = emptyList()
            tableRows = mutableListOf()
        }

        fun flushScenario() {
            flushPendingStep()
            if (isBackground && collectingRuleBackground) {
                ruleBackground = currentSteps.toList()
            } else if (isBackground) {
                background = Background(currentSteps.toList())
            } else if (currentScenarioName != null && !isOutline) {
                val finalTags = featureTags + inheritedRuleTags(inRule, ruleTags) + currentScenarioTags
                val steps = if (inRule) ruleBackground + currentSteps else currentSteps.toList()
                scenarios.add(
                    Scenario(
                        currentScenarioName!!,
                        steps,
                        tags = finalTags,
                        description = currentScenarioDescriptionLines.joinToString("\n").trim(),
                        comments = currentScenarioComments,
                    ),
                )
            }
            collectingRuleBackground = false
            currentSteps = mutableListOf()
            currentScenarioName = null
            currentScenarioTags = emptySet()
            currentScenarioComments = emptyList()
            currentScenarioDescriptionLines = mutableListOf()
            isOutline = false
            isBackground = false
            exampleHeaders = listOf()
            exampleTags = emptySet()
            inExamples = false
        }

        var li = 0
        while (li < rawLines.size) {
            val line = rawLines[li].trim()
            // A Doc String ("""... or ```...) attaches its content to the preceding step.
            if (pendingStep != null && isDocStringFence(line)) {
                val doc = extractDocString(rawLines, li)
                pendingStep = pendingStep?.copy(docString = doc.content, docStringContentType = doc.contentType)
                li = doc.nextIndex
                continue
            }
            if (line.isEmpty()) {
                li++
                continue
            }
            if (line.startsWith("#")) {
                pendingComments.add(line.removePrefix("#").trim())
                li++
                continue
            }
            when {
                line.startsWith("@") -> {
                    pendingTags = parseTags(line)
                    collectingDescriptionFor = null
                }
                line.startsWith("Feature:") -> {
                    featureTags = pendingTags
                    pendingTags = emptySet()
                    featureComments = pendingComments.toList()
                    pendingComments = mutableListOf()
                    featureName = line.removePrefix("Feature:").trim()
                    collectingDescriptionFor = DescTarget.FEATURE
                }
                isRuleStart(line) -> {
                    flushScenario()
                    inRule = true
                    ruleBackground = emptyList()
                    ruleTags = pendingTags
                    pendingTags = emptySet()
                    pendingComments = mutableListOf()
                    collectingDescriptionFor = null
                }
                line.startsWith("Background:") -> {
                    flushScenario()
                    isBackground = true
                    collectingRuleBackground = inRule
                    pendingTags = emptySet()
                    pendingComments = mutableListOf()
                    collectingDescriptionFor = null
                }
                isScenarioDeclaration(line) -> {
                    flushScenario()
                    currentScenarioTags = pendingTags
                    pendingTags = emptySet()
                    currentScenarioComments = pendingComments.toList()
                    pendingComments = mutableListOf()
                    currentScenarioName = line.substringAfter(':').trim()
                    isOutline = isOutlineStart(line)
                    collectingDescriptionFor = DescTarget.SCENARIO
                }
                isExamplesStart(line) -> {
                    flushPendingStep()
                    exampleTags = pendingTags
                    pendingTags = emptySet()
                    pendingComments = mutableListOf()
                    inExamples = true
                    // Each Examples block has its own header row — reset so a second block under the
                    // same outline does not reuse the first block's headers (treating its header as data).
                    exampleHeaders = listOf()
                    collectingDescriptionFor = null
                }
                inExamples && line.startsWith("|") -> {
                    val cells = parseTableRow(line)
                    if (exampleHeaders.isEmpty()) {
                        exampleHeaders = cells
                    } else {
                        val row = exampleHeaders.zip(cells).toMap()
                        val resolvedSteps = currentSteps.map { step -> applyExampleRow(step, row) }
                        val rowLabel = row.entries.joinToString(", ") { (k, v) -> "$k=$v" }
                        val finalTags =
                            featureTags + inheritedRuleTags(inRule, ruleTags) + currentScenarioTags + exampleTags
                        val finalSteps = if (inRule) ruleBackground + resolvedSteps else resolvedSteps
                        scenarios.add(
                            Scenario(
                                "$currentScenarioName [$rowLabel]",
                                finalSteps,
                                listOf(row),
                                finalTags,
                                // Every row shares the outline's own description/comments — there is
                                // only one heading in the file, and collapseOutlines-style tooling
                                // (gherkin-studio) needs it on any one of the expanded instances.
                                description = currentScenarioDescriptionLines.joinToString("\n").trim(),
                                comments = currentScenarioComments,
                            ),
                        )
                    }
                }
                else -> {
                    val kwText = stepKeyword(line)
                    if (kwText != null) {
                        flushPendingStep()
                        pendingStep = Step(kwText.first, kwText.second)
                        collectingDescriptionFor = null
                    } else if (line.startsWith("|") && pendingStep != null && !inExamples) {
                        if (tableHeaders.isEmpty()) {
                            tableHeaders = parseTableRow(line)
                        } else {
                            tableRows.add(tableHeaders.zip(dataTableCells(line)).toMap())
                        }
                    } else {
                        // Free text: belongs to whichever element is currently declaring itself, or
                        // is silently ignored (inside a Background/Rule body, which have no
                        // description field on the model — see Scenario/Feature's own doc comments).
                        descriptionLinesFor(collectingDescriptionFor, featureDescriptionLines, currentScenarioDescriptionLines)
                            ?.add(line)
                    }
                }
            }
            li++
        }
        flushScenario()

        return Feature(
            featureName,
            background,
            scenarios,
            featureTags,
            description = featureDescriptionLines.joinToString("\n").trim(),
            comments = featureComments,
        )
    }

    private fun descriptionLinesFor(
        target: DescTarget?,
        featureLines: MutableList<String>,
        scenarioLines: MutableList<String>,
    ): MutableList<String>? = when (target) {
        DescTarget.FEATURE -> featureLines
        DescTarget.SCENARIO -> scenarioLines
        null -> null
    }

    /** Tags a scenario inherits from its enclosing Rule — the Rule's own tags when inside one, else none. */
    private fun inheritedRuleTags(inRule: Boolean, ruleTags: Set<String>): Set<String> = if (inRule) ruleTags else emptySet()

    /**
     * Substitute one Examples row's `<variable>` tokens everywhere they may appear in a step:
     * the step text, its doc string, and its data table (both headers and cell values).
     */
    private fun applyExampleRow(step: Step, row: Map<String, String>): Step {
        fun sub(s: String): String = row.entries.fold(s) { acc, (k, v) -> acc.replace("<$k>", v) }
        val newTable = step.dataTable?.let { dt ->
            DataTable(dt.rows.map { r -> r.entries.associate { (k, v) -> sub(k) to v?.let(::sub) } })
        }
        return step.copy(text = sub(step.text), docString = step.docString?.let(::sub), dataTable = newTable)
    }

    internal fun stepKeyword(line: String): Pair<Keyword, String>? {
        val prefixes = listOf(
            "Given" to Keyword.GIVEN,
            "When" to Keyword.WHEN,
            "Then" to Keyword.THEN,
            "And" to Keyword.AND,
            "But" to Keyword.BUT,
            // The `*` bullet is a generic step keyword; matching is by text so AND is a neutral label.
            "*" to Keyword.AND,
        )
        for ((prefix, kw) in prefixes) {
            if (line.startsWith("$prefix ")) return kw to line.removePrefix("$prefix ").trim()
        }
        return null
    }
}

/** Classifies and splits single trimmed Gherkin lines for [GherkinParser.parse]. */
private object GherkinLine {
    // Keyword synonyms (Gherkin spec): "Scenario Template:"≡"Scenario Outline:",
    // "Example:"≡"Scenario:", "Scenarios:"≡"Examples:". Kept apart so [GherkinParser.parse] stays simple.
    fun isOutlineStart(l: String) = l.startsWith("Scenario Outline:") || l.startsWith("Scenario Template:")

    fun isScenarioStart(l: String) = l.startsWith("Scenario:") || l.startsWith("Example:")

    // A plain Scenario and an Outline are declared identically; only `isOutline` tells them apart.
    fun isScenarioDeclaration(l: String) = isOutlineStart(l) || isScenarioStart(l)

    fun isExamplesStart(l: String) = l.startsWith("Examples:") || l.startsWith("Scenarios:")

    fun isRuleStart(l: String) = l.startsWith("Rule:")

    fun isDocStringFence(l: String) = l.startsWith("\"\"\"") || l.startsWith("```")

    fun parseTags(line: String): Set<String> = line.trim().split("\\s+".toRegex()).filter { it.startsWith("@") }.toSet()

    fun parseTableRow(line: String): List<String> = io.mcol.behave.gherkin.GherkinTableSplitter.splitRow(line)

    /** A step DataTable cell spelled `null` is a null value, so a table can express an absent field. */
    fun dataTableCells(line: String): List<String?> = parseTableRow(line).map { if (it == "null") null else it }
}
