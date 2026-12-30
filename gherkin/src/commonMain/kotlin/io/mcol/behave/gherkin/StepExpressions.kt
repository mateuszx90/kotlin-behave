package io.mcol.behave.gherkin

/**
 * How a step as written becomes the expression its definition is matched by (`I open "A"` is
 * `I open {string}`).
 *
 * The KSP processor writes these expressions and [StepSignature] predicts them, so the rules are
 * here once.
 */
public object StepExpressions {
    private val QUOTED = Regex("\"[^\"]*\"")
    private val VARIABLE = Regex("<([^>]+)>")
    private val DOUBLE_LITERAL = Regex("""(?<!\S)-?\d+\.\d+(?!\S)""")
    private val INT_LITERAL = Regex("""(?<!\S)-?\d+(?!\S)""")

    // Closing braces are escaped too: a JS regex in unicode mode rejects a lone one.
    private val ANY_PLACEHOLDER = Regex("""\{[^}]*\}""")

    /** The value tokens of a step text, in the order their placeholders appear in the expression. */
    private val VALUE_TOKEN = Regex("""\{[^}]+\}|"[^"]*"|<[^>]+>|(?<!\S)-?\d+(?:\.\d+)?(?!\S)""")
    private const val QUOTED_OR_BARE = """"[^"]*"|[^\s"]+"""
    private const val SPECIAL = ".()[]^$*+?|\\"

    /**
     * The expression of the step [text].
     *
     * @param variableTypes Kotlin types of its outline `<variable>`s ([GherkinTypes.inferVariableTypes]).
     * @param siblings every way the same step is written, [text] included; see [unifyQuoting].
     * @param instances the steps as they run, Examples rows filled in. Without any, a `<variable>`
     *   is judged by how it is written.
     */
    public fun of(
        text: String,
        variableTypes: Map<String, String> = emptyMap(),
        siblings: List<String> = emptyList(),
        instances: List<String> = emptyList(),
    ): String {
        val expression = escape(replaceVariables(replaceNumbers(replaceQuoted(text)), variableTypes))
        return unifyQuoting(expression, siblings, instances)
    }

    /** `"literal"` and `"<variable>"` become `{string}`. First, so nothing inside quotes is read as a value of its own. */
    public fun replaceQuoted(text: String): String = text.replace(QUOTED, "{string}")

    /** Numbers standing alone become `{double}` or `{int}`; doubles first, so `5.5` is not `{int}.5`. */
    public fun replaceNumbers(text: String): String = text.replace(DOUBLE_LITERAL, "{double}").replace(INT_LITERAL, "{int}")

    /** `<variable>` becomes the placeholder of its type in [variableTypes], or `{word}`. */
    public fun replaceVariables(text: String, variableTypes: Map<String, String>): String = text.replace(VARIABLE) { match ->
        "{${GherkinTypes.kotlinToPlaceholder[variableTypes[match.groupValues[1]]] ?: "word"}}"
    }

    /** Escapes what a regex would read as more than a character, outside the placeholders. */
    public fun escape(text: String): String = buildString {
        var inPlaceholder = false
        for (char in text) {
            if (char == '{') inPlaceholder = true
            if (!inPlaceholder && char in SPECIAL) append('\\')
            append(char)
            if (char == '}') inPlaceholder = false
        }
    }

    /**
     * Picks the placeholder of every text value of [expression] by how that value reaches the step:
     * always quoted is `{string}`, sometimes quoted and sometimes bare is the anonymous `{}` (it takes
     * both and strips the quotes), always bare stays `{word}`. A `<variable>` is judged by its Examples
     * cells, which may carry the quotes themselves (`| "file missing" |`). Decided per value, so the
     * step matches no more text than it has to.
     *
     * A step whose [siblings] never use quotes is left alone.
     */
    private fun unifyQuoting(expression: String, siblings: List<String>, instances: List<String>): String {
        if (siblings.none { QUOTED.containsMatchIn(it) }) return expression
        val valuesOfSiblings = siblings.distinct().flatMap { valuesByPosition(it, instances) }
        var position = -1
        return ANY_PLACEHOLDER.replace(expression) { placeholder ->
            position++
            val quoted = valuesOfSiblings.mapNotNull { it.getOrNull(position) }.map { it.startsWith("\"") }
            when {
                placeholder.value != "{string}" && placeholder.value != "{word}" -> placeholder.value
                quoted.isEmpty() -> placeholder.value
                quoted.all { it } -> "{string}"
                quoted.any { it } -> "{}"
                else -> placeholder.value
            }
        }
    }

    /** The values of a step [template], one list per way it is run: itself, or one per Examples row. */
    private fun valuesByPosition(template: String, instances: List<String>): List<List<String>> {
        val tokens = VALUE_TOKEN.findAll(template).toList()
        if (instances.isEmpty() || tokens.none { it.value.startsWith("<") }) return listOf(tokens.map { it.value })
        val pattern = buildString {
            var end = 0
            tokens.forEach { token ->
                append(Regex.escape(template.substring(end, token.range.first)))
                append(
                    when {
                        '<' !in token.value -> "(${Regex.escape(token.value)})"
                        // `"<unit>"` never arrives bare: `250 ml of milk` is another step's plain text.
                        token.value.startsWith("\"") -> """("[^"]*")"""
                        else -> "($QUOTED_OR_BARE)"
                    },
                )
                end = token.range.last + 1
            }
            append(Regex.escape(template.substring(end)))
        }.toRegex()
        return instances.mapNotNull { pattern.matchEntire(it)?.groupValues?.drop(1) }
    }
}
