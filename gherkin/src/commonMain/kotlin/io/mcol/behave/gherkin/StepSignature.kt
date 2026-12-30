package io.mcol.behave.gherkin

/**
 * The Kotlin function a step is generated as: what the KSP processor writes into a `*StepsSpec`,
 * and what a tool can offer for a step nobody has defined yet. Both come from here, so what is
 * offered today is what the spec asks for tomorrow.
 *
 * It knows the step alone. What a Steps class adds with `@Type`, `@BehaveType` or `@BehaveCast`
 * changes a parameter's type in the generated function and cannot be seen from the text.
 *
 * @property expression what the definition is matched by, e.g. `I open {string}`.
 * @property name the function's name, before a number is added for a clash within one feature.
 */
public data class StepSignature(
    val expression: String,
    val name: String,
    val parameters: List<Parameter>,
) {
    public data class Parameter(val name: String, val type: String)

    /** The function's head as Kotlin source: `suspend fun iOpen(string: String)`. */
    val kotlin: String get() = "suspend fun $call"

    /** [kotlin] without `suspend fun`. */
    val call: String get() = render(name, parameters)

    public companion object {
        /**
         * @param text the step without its keyword; an outline step as the template has it.
         * @param variableTypes Kotlin types of its `<variable>`s ([GherkinTypes.inferVariableTypes]); `String` without one.
         * @param alsoWrittenAs the same step as other scenarios write it: quoted in one and bare in
         *   another makes the placeholder `{}`, which takes both.
         */
        public fun of(
            text: String,
            variableTypes: Map<String, String> = emptyMap(),
            alsoWrittenAs: List<String> = emptyList(),
            hasTable: Boolean = false,
            hasDocString: Boolean = false,
        ): StepSignature {
            val name = MethodNameGenerator.generate(keyword = "", text = text)
            val parameters = buildList {
                StepValue.allOf(text, variableTypes).mapTo(this) { Parameter(it.name, it.type) }
                if (hasTable) add(Parameter("rows", "List<${rowClassName(text)}>"))
                if (hasDocString) add(Parameter("docString", "String"))
            }
            return StepSignature(StepExpressions.of(text, variableTypes, siblings = alsoWrittenAs + text), name, parameters)
        }

        /** The generated class of one table row of the step [text]. */
        public fun rowClassName(text: String): String = MethodNameGenerator.generate(keyword = "", text = text).replaceFirstChar { it.uppercase() } + "Row"

        /** `iOpen(string: String)`: a function's name and parameters as Kotlin source. */
        public fun render(name: String, parameters: List<Parameter>): String = parameters.joinToString(prefix = "${name.quotedIfNeeded()}(", postfix = ")") { "${it.name.quotedIfNeeded()}: ${it.type}" }

        private fun String.quotedIfNeeded() = if (this in HARD_KEYWORDS || !IDENTIFIER.matches(this)) "`$this`" else this

        private val IDENTIFIER = Regex("[\\p{L}_][\\p{L}\\p{Nd}_]*")
        private val HARD_KEYWORDS = (
            "as break class continue do else false for fun if in interface is null object package return super this throw true try " +
                "typealias typeof val var when while"
            ).split(' ').toSet()
    }
}

/**
 * A value in a step's text, as the parameter the generated function has for it.
 *
 * [StepParameters] finds the same values for an editor and names them by what they say; here they
 * are named as in the generated code (`string0`, `string1`, or the outline variable's name).
 *
 * @property written what the name is made of: a placeholder's or variable's name, or `string`, `int`, `double`.
 * @property isPlaceholder it is an explicit `{placeholder}`, whose type a Steps class may set.
 */
public data class StepValue(val written: String, val name: String, val type: String, val isPlaceholder: Boolean) {
    public companion object {
        private val QUOTED = Regex("\"([^\"]*)\"")
        private val QUOTED_VARIABLE = Regex("^<([^>]+)>$")

        // The closing brace is escaped too: a JS regex in unicode mode rejects a lone one.
        private val PLACEHOLDER = Regex("\\{([^}]+)\\}")
        private val VARIABLE = Regex("<([^>]+)>")
        private val DOUBLE_LITERAL = Regex("""(?<!\S)-?\d+\.\d+(?!\S)""")
        private val INT_LITERAL = Regex("""(?<!\S)-?\d+(?!\S)""")

        private class Token(val at: Int, val written: String, val type: String, val isPlaceholder: Boolean = false)

        /**
         * The values of [text] from left to right.
         *
         * A `{placeholder}` counts inside quotes too, beside the quoted value. [grouped] placeholders
         * are left out: a `@BehaveType` takes them together as one parameter.
         */
        public fun allOf(text: String, variableTypes: Map<String, String> = emptyMap(), grouped: Set<String> = emptySet()): List<StepValue> {
            val quoted = QUOTED.findAll(text).toList()
            fun Regex.outsideQuotes() = findAll(text).filter { match -> quoted.none { match.range.first in it.range } }
            val tokens = buildList {
                PLACEHOLDER.findAll(text).mapTo(this) { match ->
                    val name = match.groupValues[1]
                    Token(match.range.first, name, GherkinTypes.placeholderToKotlin[name] ?: "String", isPlaceholder = true)
                }
                quoted.mapTo(this) { match ->
                    Token(match.range.first, QUOTED_VARIABLE.find(match.groupValues[1])?.groupValues?.get(1) ?: "string", "String")
                }
                VARIABLE.outsideQuotes().mapTo(this) { match ->
                    match.groupValues[1].let { Token(match.range.first, it, variableTypes[it] ?: "String") }
                }
                DOUBLE_LITERAL.outsideQuotes().mapTo(this) { Token(it.range.first, "double", "Double") }
                INT_LITERAL.outsideQuotes().mapTo(this) { Token(it.range.first, "int", "Int") }
            }.sortedBy { it.at }

            val total = tokens.groupingBy { it.written }.eachCount()
            val seen = mutableMapOf<String, Int>()
            return tokens.filterNot { it.isPlaceholder && it.written in grouped }.map { token ->
                val index = seen.getOrElse(token.written) { 0 }
                seen[token.written] = index + 1
                val name = if (total.getValue(token.written) == 1) token.written else "${token.written}$index"
                StepValue(token.written, name, token.type, token.isPlaceholder)
            }
        }
    }
}
