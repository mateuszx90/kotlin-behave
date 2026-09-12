package io.mcol.behave.gherkin

import io.mcol.behave.gherkin.StepParameters.ofScenario

/** What kind of value token a step parameter is written as. */
public enum class StepParameterKind {
    /** A quoted literal: `"alice"`. */
    QUOTED,

    /** A Scenario Outline variable: `<count>`. */
    VARIABLE,

    /** A bare number literal: `42`, `3.14`. */
    NUMBER,
}

/**
 * One parameter found in a step: which token it is, where it sits, and what Kotlin type the
 * generated step definition will receive for it.
 *
 * @property text the token exactly as written, e.g. `<count>`, `"alice"`, `3.14`.
 * @property name the token's payload — the variable name, the quoted contents, or the literal.
 * @property range where [text] sits in the step text, so a UI can highlight or annotate in place.
 */
public data class StepParameter(
    public val kind: StepParameterKind,
    public val text: String,
    public val name: String,
    public val range: IntRange,
    public val kotlinType: String,
)

/**
 * Finds the value tokens in a Gherkin step — the things that become parameters of the generated
 * step definition — with their positions and Kotlin types.
 *
 * Extracted from the IntelliJ plugin, which had grown **two** private copies of this scan (its
 * parameter-type inlay hints and its step-value annotator). The copies had already drifted: only
 * one of them recognised decimals, so `3.14` was labelled `Double` by the inlays while the
 * annotator saw no number there at all. One implementation here is what keeps every consumer —
 * inlays, annotator, KSP, an editor UI — agreeing on what a parameter is.
 */
public object StepParameters {

    // Quoted captures its contents so callers get the value, not just the token.
    private val QUOTED = Regex("\"([^\"]*)\"")
    private val VARIABLE = Regex("<([^>]+)>")

    // Anchored on non-space boundaries so `3.14` is one Double rather than two Ints. The Int scan
    // then skips anything already inside a Double match — the overlap has to be handled explicitly
    // because both patterns legitimately match the leading digits.
    private val DOUBLE_LITERAL = Regex("""(?<!\S)-?\d+\.\d+(?!\S)""")
    private val INT_LITERAL = Regex("""(?<!\S)-?\d+(?!\S)""")

    private const val STRING = "String"

    /**
     * Parses [text] into its parameters, ordered by position.
     *
     * [variableTypes] supplies types for `<variable>` tokens — typically from [ofScenario] or
     * [GherkinTypes.inferVariableTypes]. A variable with no entry is `String`, which is what the
     * processor generates for a column it cannot type.
     *
     * A quoted literal wins over anything inside it: `"<name>"` and `"v1"` are each one string
     * token, never a variable or a number — the same rule [GherkinTypes.inferVariableTypes] uses.
     */
    public fun parse(
        text: String,
        variableTypes: Map<String, String> = emptyMap(),
    ): List<StepParameter> {
        val found = mutableListOf<StepParameter>()

        QUOTED.findAll(text).forEach { match ->
            found += StepParameter(
                kind = StepParameterKind.QUOTED,
                text = match.value,
                name = match.groupValues[1],
                range = match.range,
                kotlinType = STRING,
            )
        }

        VARIABLE.findAll(text)
            .filterNot { inside(found, it.range.first) }
            .forEach { match ->
                val name = match.groupValues[1]
                found += StepParameter(
                    kind = StepParameterKind.VARIABLE,
                    text = match.value,
                    name = name,
                    range = match.range,
                    kotlinType = variableTypes[name] ?: STRING,
                )
            }

        DOUBLE_LITERAL.findAll(text)
            .filterNot { inside(found, it.range.first) }
            .forEach { match ->
                found += StepParameter(
                    kind = StepParameterKind.NUMBER,
                    text = match.value,
                    name = match.value,
                    range = match.range,
                    kotlinType = "Double",
                )
            }

        INT_LITERAL.findAll(text)
            .filterNot { inside(found, it.range.first) }
            .forEach { match ->
                found += StepParameter(
                    kind = StepParameterKind.NUMBER,
                    text = match.value,
                    name = match.value,
                    range = match.range,
                    kotlinType = "Int",
                )
            }

        return found.sortedBy { it.range.first }
    }

    /**
     * Parses a step, typing each `<variable>` from the Examples table of the scenario it belongs
     * to. [scenarioText] is the raw text of that scenario, table included.
     */
    public fun ofScenario(stepText: String, scenarioText: String): List<StepParameter> {
        val types = VARIABLE.findAll(stepText)
            .map { it.groupValues[1] }
            .distinct()
            .mapNotNull { column ->
                GherkinTypes.inferType(GherkinExamples.columnValues(scenarioText, column))
                    ?.let { column to it }
            }
            .toMap()
        return parse(stepText, types)
    }

    /** Parses a step, typing each `<variable>` from already-parsed Examples rows. */
    public fun ofRows(
        stepText: String,
        exampleRows: List<Map<String, String>>,
    ): List<StepParameter> {
        val types = exampleRows
            .flatMap { it.keys }
            .distinct()
            .mapNotNull { column ->
                GherkinTypes.inferType(exampleRows.mapNotNull { it[column] })?.let { column to it }
            }
            .toMap()
        return parse(stepText, types)
    }

    private fun inside(found: List<StepParameter>, position: Int): Boolean = found.any { position in it.range }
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
                    val cells = line.trim('|').split('|').map { it.trim() }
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
