package io.mcol.behave.gherkin

/** Which shape a [StepParameter] came from in the step's raw text. */
public enum class StepParameterKind { QUOTED, VARIABLE, NUMBER }

/**
 * One value token found inside a step's text, typed the same way the KSP processor types it —
 * so a chip an editor renders for a step is the type the generated step definition will actually
 * receive.
 *
 * @property text the token as it stands in the file: a quoted literal's content, an outline
 *   `<variable>`'s name, or a bare number literal.
 * @property name a unique identifier for this token within the step — equal to [text] unless two
 *   tokens share it, in which case later occurrences get a numeric suffix (`count`, `count1`, …),
 *   mirroring the generated step definition's own parameter names.
 * @property kotlinType the Kotlin type the generated step definition receives for this token.
 * @property kind which of the three shapes produced this token.
 */
public data class StepParameter(
    val text: String,
    val name: String,
    val kotlinType: String,
    val kind: StepParameterKind,
)

/**
 * Scans a step's text for its dynamic value tokens — shared by the KSP processor, the IntelliJ
 * plugin's inlays and any tool (gherkin-studio) that wants to show a user what a generated step
 * definition will receive, all from one place so they cannot silently disagree.
 *
 * Deliberately does NOT know about `@TypeConverter`/custom placeholder mappings: those are a KSP
 * compile-time concept (a mapping declared on a Steps class) that has no meaning for a tool
 * reading a bare `.feature` file with no compiled classpath behind it. Every `{placeholder}` here
 * types from [GherkinTypes.placeholderToKotlin] alone (default `String` for an unknown name).
 */
public object StepParameters {
    private data class Token(val pos: Int, val kind: StepParameterKind, val name: String)

    /**
     * [text] is the step as written — for an outline step this is the TEMPLATE line (`<var>`
     * still a placeholder, not substituted). [exampleRows] are the concrete Examples rows (or
     * standalone repeated-step instances) sharing this step's shape; passing none is fine for a
     * step with no `<variable>` tokens, and leaves any that do exist typed as `String`.
     */
    public fun ofRows(text: String, exampleRows: List<Map<String, String>>): List<StepParameter> {
        val instanceTexts = exampleRows.map { row -> substitute(text, row) }
        val varTypes = GherkinTypes.inferVariableTypes(text, instanceTexts)

        val quotedRanges = Regex("\"[^\"]*\"").findAll(text).map { it.range }.toList()
        fun inQuotes(pos: Int) = quotedRanges.any { pos in it }

        val tokens = buildList {
            Regex("\\{([^}]+)}").findAll(text).forEach {
                add(Token(it.range.first, StepParameterKind.QUOTED, it.groupValues[1]))
            }
            // "..." — content exactly `<variable>` uses the variable's name, else it is an
            // untyped literal string, named after its own text (deduplicated below like any other).
            Regex("\"([^\"]*)\"").findAll(text).forEach {
                val inner = it.groupValues[1]
                val varName = Regex("^<([^>]+)>$").find(inner)?.groupValues?.get(1)
                add(Token(it.range.first, StepParameterKind.QUOTED, varName ?: inner))
            }
            Regex("<([^>]+)>").findAll(text).filter { !inQuotes(it.range.first) }.forEach {
                add(Token(it.range.first, StepParameterKind.VARIABLE, it.groupValues[1]))
            }
            // Doubles before ints, same as the KSP scanner — "12.5" must not also match as "12".
            Regex("""(?<!\S)-?\d+\.\d+(?!\S)""").findAll(text)
                .filter { m -> !inQuotes(m.range.first) }
                .forEach { m -> add(Token(m.range.first, StepParameterKind.NUMBER, m.value)) }
            val numberRanges = filter { it.kind == StepParameterKind.NUMBER }.map { it.pos }
            Regex("""(?<!\S)-?\d+(?!\S)""").findAll(text)
                .filter { m -> !inQuotes(m.range.first) && m.range.first !in numberRanges }
                .forEach { m -> add(Token(m.range.first, StepParameterKind.NUMBER, m.value)) }
        }.sortedBy { it.pos }

        val nameCounts = mutableMapOf<String, Int>()
        val totalByName = tokens.groupingBy { it.name }.eachCount()
        return tokens.map { token ->
            val idx = nameCounts.getOrDefault(token.name, 0)
            nameCounts[token.name] = idx + 1
            val name = if (idx == 0 && totalByName.getValue(token.name) == 1) token.name else "${token.name}$idx"
            val type = when (token.kind) {
                StepParameterKind.QUOTED -> GherkinTypes.placeholderToKotlin[token.name] ?: "String"
                StepParameterKind.VARIABLE -> varTypes[token.name] ?: "String"
                StepParameterKind.NUMBER -> if ('.' in token.name) "Double" else "Int"
            }
            StepParameter(text = token.name, name = name, kotlinType = type, kind = token.kind)
        }
    }

    private fun substitute(text: String, row: Map<String, String>): String =
        row.entries.fold(text) { acc, (key, value) -> acc.replace("<$key>", value) }
}
