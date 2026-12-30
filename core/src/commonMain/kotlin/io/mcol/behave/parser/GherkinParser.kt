package io.mcol.behave.parser

import io.mcol.behave.model.*

private val HEADING = Regex("(@|(Feature|Background|Rule|Scenario|Scenario Outline|Scenario Template|Example|Examples|Scenarios):).*")

private fun isDocStringFence(line: String) = line.startsWith("\"\"\"") || line.startsWith("```")

private fun isPartOfAStep(line: String) = line.startsWith("|") || isDocStringFence(line)

public object GherkinParser {

    // Keyword synonyms (Gherkin spec): "Scenario Template:"≡"Scenario Outline:",
    // "Example:"≡"Scenario:", "Scenarios:"≡"Examples:". Kept as helpers so [parse] stays simple.
    private fun isOutlineStart(l: String) = l.startsWith("Scenario Outline:") || l.startsWith("Scenario Template:")

    private fun isScenarioStart(l: String) = l.startsWith("Scenario:") || l.startsWith("Example:")

    private fun isExamplesStart(l: String) = l.startsWith("Examples:") || l.startsWith("Scenarios:")

    private fun isRuleStart(l: String) = l.startsWith("Rule:")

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

    public fun parse(input: String): Feature {
        // Translate localized keywords (`# language:`) to canonical English first, so everything
        // below stays English-only. English input is returned unchanged by the translator.
        // Keep raw lines: comments/blank lines are skipped inline so they are NOT stripped from
        // inside a Doc String (where `#` and blank lines are literal content).
        val rawLines = io.mcol.behave.gherkin.GherkinI18n.toCanonical(input).lines()
        return ParserState(rawLines).parse()
    }

    /**
     * Parse steps that stand alone, with no `Feature:` or `Scenario:` around them, with their data
     * tables and doc strings. `# language:` on top works as in a feature.
     *
     * A line without a keyword is a step too, as people say it: `When` for the first one, `And` for
     * one that follows another. [after] is the step before [text], if there is one. `And` and `But`
     * stay as they are written.
     *
     * @throws IllegalArgumentException for a heading, a tag or a table row that belongs to no step,
     *   which [parse] would leave out without a word.
     */
    public fun parseSteps(text: String, after: Step? = null): List<Step> {
        val lines = io.mcol.behave.gherkin.GherkinI18n.toCanonical(text).lines().toMutableList()
        var isFirst = true
        var at = 0
        while (at < lines.size) {
            val line = lines[at].trim()
            when {
                line.isEmpty() || line.startsWith("#") -> at++
                !isFirst && isDocStringFence(line) -> at = extractDocString(lines, at).nextIndex
                else -> {
                    require(!HEADING.matches(line) && !(isFirst && isPartOfAStep(line))) { "\"$line\" is not a step, and not a part of one" }
                    if (!isPartOfAStep(line)) {
                        if (stepKeyword(line) == null) lines[at] = (if (isFirst && after == null) "When " else "And ") + line
                        isFirst = false
                    }
                    at++
                }
            }
        }
        return ParserState(listOf("Scenario:") + lines).parse().scenarios.single().steps
    }

    private class ParserState(val rawLines: List<String>) {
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
        var exampleRowNumber = 0
        var inExamples = false
        var pendingTags = emptySet<String>()

        // Comments and free-text descriptions are dropped by a runner but are the whole point for an
        // editor, so they are captured here and attached to the element they belong to.
        var pendingComments = mutableListOf<String>()
        var featureComments = emptyList<String>()
        var featureDescription = mutableListOf<String>()
        var currentScenarioComments = emptyList<String>()
        var currentScenarioDescription = mutableListOf<String>()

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

        fun parseTags(line: String): Set<String> = line.trim().split("\\s+".toRegex()).filter { it.startsWith("@") }.toSet()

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
                        description = currentScenarioDescription.joinToString("\n"),
                        comments = currentScenarioComments,
                    ),
                )
            }
            collectingRuleBackground = false
            currentSteps = mutableListOf()
            currentScenarioName = null
            currentScenarioTags = emptySet()
            currentScenarioComments = emptyList()
            currentScenarioDescription = mutableListOf()
            isOutline = false
            isBackground = false
            exampleHeaders = listOf()
            exampleTags = emptySet()
            exampleRowNumber = 0
            inExamples = false
        }

        fun parseTableRow(line: String): List<String> = io.mcol.behave.gherkin.GherkinTableSplitter.splitRow(line)

        fun parse(): Feature {
            var li = 0
            while (li < rawLines.size) {
                val line = rawLines[li].trim()
                // A Doc String ("""... or ```...) attaches its content to the preceding step.
                if (pendingStep != null && (line.startsWith("\"\"\"") || line.startsWith("```"))) {
                    val doc = extractDocString(rawLines, li)
                    pendingStep = pendingStep?.copy(docString = doc.content, docStringContentType = doc.contentType)
                    li = doc.nextIndex
                    continue
                }
                if (line.startsWith("#")) {
                    pendingComments.add(line.removePrefix("#").trim())
                    li++
                    continue
                }
                if (line.isEmpty()) {
                    li++
                    continue
                }
                when {
                    line.startsWith("@") -> pendingTags = parseTags(line)
                    line.startsWith("Feature:") -> handleFeature(line)
                    isRuleStart(line) -> handleRule()
                    line.startsWith("Background:") -> handleBackground()
                    isOutlineStart(line) -> handleOutline(line)
                    isScenarioStart(line) -> handleScenario(line)
                    isExamplesStart(line) -> handleExamples()
                    inExamples && line.startsWith("|") -> handleExamplesRow(line)
                    else -> handleStepOrDescription(line)
                }
                li++
            }
            flushScenario()

            return Feature(
                name = featureName,
                background = background,
                scenarios = scenarios,
                tags = featureTags,
                description = featureDescription.joinToString("\n"),
                comments = featureComments,
            )
        }

        private fun handleFeature(line: String) {
            featureTags = pendingTags
            pendingTags = emptySet()
            featureComments = pendingComments.toList()
            pendingComments = mutableListOf()
            featureName = line.removePrefix("Feature:").trim()
        }

        private fun handleRule() {
            flushScenario()
            inRule = true
            ruleBackground = emptyList()
            ruleTags = pendingTags
            pendingTags = emptySet()
            pendingComments = mutableListOf() // a Rule has no comments on the model; never leak them down
        }

        private fun handleBackground() {
            flushScenario()
            isBackground = true
            collectingRuleBackground = inRule
            pendingTags = emptySet()
            pendingComments = mutableListOf()
        }

        private fun handleOutline(line: String) {
            flushScenario()
            currentScenarioTags = pendingTags
            pendingTags = emptySet()
            currentScenarioComments = pendingComments.toList()
            pendingComments = mutableListOf()
            currentScenarioName = line.substringAfter(':').trim()
            isOutline = true
        }

        private fun handleScenario(line: String) {
            flushScenario()
            currentScenarioTags = pendingTags
            pendingTags = emptySet()
            currentScenarioComments = pendingComments.toList()
            pendingComments = mutableListOf()
            currentScenarioName = line.substringAfter(':').trim()
        }

        private fun handleExamples() {
            flushPendingStep()
            exampleTags = pendingTags
            pendingTags = emptySet()
            pendingComments = mutableListOf()
            inExamples = true
            // Each Examples block has its own header row — reset so a second block under the
            // same outline does not reuse the first block's headers (treating its header as data).
            exampleHeaders = listOf()
        }

        private fun handleExamplesRow(line: String) {
            val cells = parseTableRow(line)
            if (exampleHeaders.isEmpty()) {
                exampleHeaders = cells
            } else {
                exampleRowNumber++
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
                        description = currentScenarioDescription.joinToString("\n"),
                        comments = currentScenarioComments,
                        outlineRow = OutlineRow(currentScenarioName.orEmpty(), exampleRowNumber),
                    ),
                )
            }
        }

        private fun handleStepOrDescription(line: String) {
            val kwText = stepKeyword(line)
            if (kwText != null) {
                flushPendingStep()
                pendingStep = Step(kwText.first, kwText.second)
            } else if (line.startsWith("|") && pendingStep != null && !inExamples) {
                val cells = parseTableRow(line)
                if (tableHeaders.isEmpty()) {
                    tableHeaders = cells
                } else {
                    tableRows.add(tableHeaders.zip(cells.map { if (it == "null") null else it }).toMap())
                }
            } else if (currentSteps.isEmpty() && pendingStep == null && pendingTags.isEmpty()) {
                // Gherkin allows free text only between a heading and its first step, so once
                // steps have started an unrecognised line is not description and is ignored. A tag
                // line ends it too, and a Rule's own free text has no field on the model.
                //
                // Description text also settles where any pending comments belong: a comment
                // followed by description is about the block it sits in, not about the next
                // scenario further down. Without this, `# note` above a feature's description
                // would be attached to whichever scenario happened to come next.
                if (currentScenarioName != null) {
                    currentScenarioComments = currentScenarioComments + pendingComments
                    pendingComments = mutableListOf()
                    currentScenarioDescription.add(line)
                } else if (featureName.isNotEmpty() && !isBackground && !inRule) {
                    featureComments = featureComments + pendingComments
                    pendingComments = mutableListOf()
                    featureDescription.add(line)
                }
            }
        }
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
