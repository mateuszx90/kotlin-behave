package io.mcol.behave.gherkin

/**
 * Single source of truth for Gherkin parameter typing, shared by the KSP processor and the
 * IntelliJ plugin so both agree on what Kotlin type a step parameter has.
 *
 * Two concerns:
 *  - the built-in placeholder type system (`{int}` ↔ `Int`, …), and
 *  - inferring an outline `<variable>`'s type from the concrete values it takes.
 */
public object GherkinTypes {
    /**
     * `{float}` / `{double}`: Cucumber Expressions' float spelling (optional sign, a leading-dot fraction,
     * an exponent) plus the bare `5.` the matcher always accepted. No locale: a decimal comma is text.
     */
    private const val DECIMAL_PATTERN = """[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?"""

    /** Built-in placeholder name → Kotlin type (e.g. "int" -> "Int"). */
    public val placeholderToKotlin: Map<String, String> =
        mapOf(
            "string" to "String",
            "int" to "Int",
            "long" to "Long",
            "float" to "Float",
            "double" to "Double",
            "word" to "String",
            "boolean" to "Boolean",
        )

    /**
     * Built-in placeholder name → the regex that matches its VALUE. Single source of truth for both
     * the runtime step matcher (`TypeRegistry` in :core) and the KSP value validator (`TypeValidator`
     * in :ksp), so the two can never drift. Scalar types only — `string` is context-dependent (the
     * runtime matches the quoted token `"..."`, the validator the already-unquoted value), so each
     * side owns its own `string` rule.
     */
    public val builtinValuePatterns: Map<String, String> =
        mapOf(
            "int" to """-?\d+""",
            "long" to """-?\d+""",
            "float" to DECIMAL_PATTERN,
            "double" to DECIMAL_PATTERN,
            "boolean" to """true|false""",
            "word" to """\S+""",
        )

    private val INT_VALUE = Regex(builtinValuePatterns.getValue("int"))
    private val DOUBLE_VALUE = Regex(builtinValuePatterns.getValue("double"))

    /** Kotlin type name → canonical builtin placeholder (e.g. "Int" -> "int"). Inverse of [placeholderToKotlin]. */
    public val kotlinToPlaceholder: Map<String, String> =
        mapOf(
            "Int" to "int",
            "Long" to "long",
            "Float" to "float",
            "Double" to "double",
            "Boolean" to "boolean",
        )

    /**
     * Infer a unified Kotlin type for each outline `<variable>` in [templateText], scanning EVERY
     * concrete instance in [instanceTexts] (Examples-table rows AND standalone literal steps that
     * share this step's shape). A variable is typed (`Int`/`Long`/`Double`/`Boolean`) only when ALL
     * of its concrete values agree; any disagreement — or no instances — leaves it `String` (absent
     * from the returned map). Returns variable name → Kotlin type for the typed variables only.
     *
     * Quoted `"<var>"` is treated as a string token and never typed. Keyword is irrelevant: matching
     * is done purely on the rendered step text.
     */
    public fun inferVariableTypes(
        templateText: String,
        instanceTexts: List<String>,
    ): Map<String, String> {
        // Position-ordered tokens of the template. Only unquoted <variable> tokens carry a name;
        // every dynamic token becomes a capture group so we can read back the value each variable took.
        data class Tok(val range: IntRange, val group: String, val varName: String?)
        val toks = mutableListOf<Tok>()
        Regex("\"[^\"]*\"").findAll(templateText).forEach { toks.add(Tok(it.range, "\"([^\"]*)\"", null)) }
        val quotedRanges = toks.map { it.range }
        Regex("<([^>]+)>").findAll(templateText)
            .filter { m -> quotedRanges.none { m.range.first in it } }
            .forEach { toks.add(Tok(it.range, "(\\S+)", it.groupValues[1])) }
        Regex("""(?<!\S)-?\d+\.\d+(?!\S)""").findAll(templateText)
            .filter { m -> toks.none { m.range.first in it.range } }
            .forEach { toks.add(Tok(it.range, "(-?\\d+\\.\\d+)", null)) }
        Regex("""(?<!\S)-?\d+(?!\S)""").findAll(templateText)
            .filter { m -> toks.none { m.range.first in it.range } }
            .forEach { toks.add(Tok(it.range, "(-?\\d+)", null)) }

        val sorted = toks.sortedBy { it.range.first }
        val varGroupIndices = sorted.withIndex().filter { it.value.varName != null }
        if (varGroupIndices.isEmpty()) return emptyMap()

        // Anchored regex from the template so only true instances of THIS step match.
        val pattern = buildString {
            append("^")
            var pos = 0
            for (tok in sorted) {
                if (tok.range.first > pos) append(Regex.escape(templateText.substring(pos, tok.range.first)))
                append(tok.group)
                pos = tok.range.last + 1
            }
            if (pos < templateText.length) append(Regex.escape(templateText.substring(pos)))
            append("$")
        }
        val regex = Regex(pattern)

        val valuesByVar = mutableMapOf<String, MutableList<String>>()
        for (instance in instanceTexts) {
            val match = regex.find(instance) ?: continue
            val groups = match.groupValues.drop(1) // group 0 is the whole match
            for ((idx, tok) in varGroupIndices) {
                val v = groups.getOrNull(idx) ?: continue
                valuesByVar.getOrPut(tok.varName!!) { mutableListOf() }.add(v)
            }
        }

        // A variable is typed only when ALL its concrete values agree on one non-String type.
        return valuesByVar.mapNotNull { (name, values) ->
            inferType(values)?.let { name to it }
        }.toMap()
    }

    /**
     * Infer the unified Kotlin type for a single set of concrete string values (e.g. one Examples
     * column). Returns `Int`/`Long`/`Double`/`Boolean` only when ALL values agree on that type;
     * returns null for an empty list, a String column, or a mix of kinds (caller treats null as
     * `String`). This is the value-level rule behind [inferVariableTypes] and is reused by IDE
     * tooling so hints match what KSP generates.
     */
    public fun inferType(values: List<String>): String? {
        if (values.isEmpty()) return null
        // Typed by the runtime matcher's own patterns, never by Kotlin's parsers: toDoubleOrNull() takes
        // "NaN", "5d" and "+5" as numbers that the {int}/{double} matchers then cannot match.
        val kotlinTypes = values.map { v ->
            when {
                v == "true" || v == "false" -> "Boolean"
                INT_VALUE.matches(v) && v.toIntOrNull() != null -> "Int"
                INT_VALUE.matches(v) && v.toLongOrNull() != null -> "Long"
                DOUBLE_VALUE.matches(v) && v.toDoubleOrNull() != null -> "Double"
                else -> "String"
            }
        }.toSet()
        return kotlinTypes.singleOrNull()?.takeIf { it != "String" }
    }
}
