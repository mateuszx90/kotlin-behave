package io.mcol.behave.gherkin

/** What kind of value token a step parameter is written as. */
public enum class StepParameterKind {
    /** A quoted literal `"alice"`, or an already typed `{placeholder}`. */
    QUOTED,

    /** A Scenario Outline variable: `<count>`. */
    VARIABLE,

    /** A bare number literal: `42`, `3.14`. */
    NUMBER,
}

/**
 * One value token found inside a step's text, typed the same way the KSP processor types it —
 * so a chip an editor renders for a step is the type the generated step definition will actually
 * receive.
 *
 * @property text the token's payload: a quoted literal's content, an outline `<variable>`'s name,
 *   or a bare number literal. Use this, not [name], to look an Examples column up.
 * @property name a unique identifier for this token within the step — equal to [text] unless two
 *   tokens share it, in which case every one of them gets a numeric suffix (`count0`, `count1`, …),
 *   mirroring the generated step definition's own parameter names.
 * @property kotlinType the Kotlin type the generated step definition receives for this token.
 * @property kind which of the three shapes produced this token.
 * @property range where the whole token, quotes or brackets included, sits in the step text — so a
 *   UI can highlight or annotate in place.
 */
public data class StepParameter(
    val text: String,
    val name: String,
    val kotlinType: String,
    val kind: StepParameterKind,
    val range: IntRange,
)

/**
 * Scans a step's text for its dynamic value tokens — shared by the IntelliJ plugin's inlays and
 * annotator and any tool that wants to show a user what a generated step
 * definition will receive, all from one place so they cannot silently disagree. (The plugin once
 * had two private copies of this scan; only one of them recognised decimals.)
 *
 * Deliberately does NOT know about `@TypeConverter`/custom placeholder mappings: those are a KSP
 * compile-time concept (a mapping declared on a Steps class) that has no meaning for a tool
 * reading a bare `.feature` file with no compiled classpath behind it. Every `{placeholder}` here
 * types from [GherkinTypes.placeholderToKotlin] alone (default `String` for an unknown name).
 */
public object StepParameters {
    private const val STRING = "String"

    private val QUOTED = Regex("\"([^\"]*)\"")
    private val QUOTED_VARIABLE = Regex("^<([^>]+)>$")

    // The closing brace is escaped too: a JS regex in unicode mode rejects a lone one.
    private val PLACEHOLDER = Regex("\\{([^}]+)\\}")
    private val VARIABLE = Regex("<([^>]+)>")

    // Anchored on non-space boundaries so `3.14` is one Double rather than two Ints.
    private val DOUBLE_LITERAL = Regex("""(?<!\S)-?\d+\.\d+(?!\S)""")
    private val INT_LITERAL = Regex("""(?<!\S)-?\d+(?!\S)""")

    private data class Token(val range: IntRange, val kind: StepParameterKind, val text: String, val type: String)

    /**
     * Parses [text] into its parameters, ordered by position.
     *
     * [variableTypes] supplies types for `<variable>` tokens — typically from
     * [GherkinTypes.inferVariableTypes]. A variable with no entry is `String`, which is what the
     * processor generates for a column it cannot type.
     *
     * A quoted literal wins over anything inside it: `"<name>"` and `"v1"` are each one string
     * token, never a variable or a number. Content that is exactly `<variable>` is reported under
     * the variable's name.
     */
    public fun parse(text: String, variableTypes: Map<String, String> = emptyMap()): List<StepParameter> {
        val found = mutableListOf<Token>()

        fun scan(pattern: Regex, kind: StepParameterKind, payload: (MatchResult) -> String, type: (String) -> String) {
            pattern.findAll(text)
                .filter { match -> found.none { match.range.first in it.range } }
                .toList()
                .mapTo(found) { match -> payload(match).let { Token(match.range, kind, it, type(it)) } }
        }

        // Order matters: an earlier scan claims its range, so quotes hide what is inside them and
        // doubles are taken before ints.
        scan(
            QUOTED,
            StepParameterKind.QUOTED,
            { match -> match.groupValues[1].let { QUOTED_VARIABLE.find(it)?.groupValues?.get(1) ?: it } },
        ) { STRING }
        scan(PLACEHOLDER, StepParameterKind.QUOTED, { it.groupValues[1] }) { GherkinTypes.placeholderToKotlin[it] ?: STRING }
        scan(VARIABLE, StepParameterKind.VARIABLE, { it.groupValues[1] }) { variableTypes[it] ?: STRING }
        scan(DOUBLE_LITERAL, StepParameterKind.NUMBER, { it.value }) { "Double" }
        scan(INT_LITERAL, StepParameterKind.NUMBER, { it.value }) { "Int" }

        val totalByText = found.groupingBy { it.text }.eachCount()
        val seen = mutableMapOf<String, Int>()
        return found.sortedBy { it.range.first }.map { token ->
            val index = seen[token.text] ?: 0
            seen[token.text] = index + 1
            val name = if (totalByText.getValue(token.text) == 1) token.text else "${token.text}$index"
            StepParameter(token.text, name, token.type, token.kind, token.range)
        }
    }

    /**
     * [text] is the step as written — for an outline step this is the TEMPLATE line (`<var>`
     * still a placeholder, not substituted). [exampleRows] are the concrete Examples rows (or
     * standalone repeated-step instances) sharing this step's shape; passing none is fine for a
     * step with no `<variable>` tokens, and leaves any that do exist typed as `String`.
     */
    public fun ofRows(text: String, exampleRows: List<Map<String, String>>): List<StepParameter> = parse(text, GherkinTypes.inferVariableTypes(text, exampleRows.map { row -> substitute(text, row) }))

    /**
     * Parses a step, typing each `<variable>` from the Examples tables of the scenario it belongs
     * to. [scenarioText] is the raw text of that scenario, tables included.
     */
    public fun ofScenario(stepText: String, scenarioText: String): List<StepParameter> {
        val types = VARIABLE.findAll(stepText)
            .map { it.groupValues[1] }
            .distinct()
            .mapNotNull { column ->
                GherkinTypes.inferType(GherkinExamples.columnValues(scenarioText, column))?.let { column to it }
            }
            .toMap()
        return parse(stepText, types)
    }

    private fun substitute(text: String, row: Map<String, String>): String = row.entries.fold(text) { acc, (key, value) -> acc.replace("<$key>", value) }
}

/** Reading an `Examples:` table straight out of a scenario's raw text. */
public object GherkinExamples {

    /**
     * The values of [column] across every `Examples:` table in [scenarioText], in row order.
     *
     * The first `|…|` row after each `Examples:` is the header and the rest are data. Blank lines
     * may separate the table from the steps above it, so they do not end the block; any other
     * content does.
     */
    public fun columnValues(scenarioText: String, column: String): List<String> {
        val values = mutableListOf<String>()
        var header: List<String>? = null
        var inExamples = false
        for (raw in scenarioText.lines()) {
            val line = raw.trim()
            when {
                line.startsWith("Examples:") || line.startsWith("Scenarios:") -> {
                    inExamples = true
                    header = null
                }

                inExamples && line.startsWith("|") -> {
                    val cells = GherkinTableSplitter.splitRow(line)
                    if (header == null) {
                        header = cells
                    } else {
                        val index = header.indexOf(column)
                        if (index in cells.indices) values.add(cells[index])
                    }
                }

                line.isEmpty() -> Unit // blank lines may separate the table; keep scanning
                inExamples -> inExamples = false // any other content ends the table block
            }
        }
        return values
    }
}
