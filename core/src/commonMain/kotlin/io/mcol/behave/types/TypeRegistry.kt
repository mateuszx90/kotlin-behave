package io.mcol.behave.types

import kotlin.text.MatchResult
import kotlin.text.Regex

data class CompiledExpression(
    val regex: Regex,
    val convert: (MatchResult) -> List<Any>,
)

class TypeRegistry {
    private data class PlaceholderDef(
        val name: String,
        val pattern: String,
        val regexGroup: String,
        val convert: (String) -> Any,
    )

    private data class TableTypeDef(
        val name: String,
        val convert: (Map<String, String?>) -> Any,
    )

    private fun scalarPattern(name: String): String = io.mcol.behave.gherkin.GherkinTypes.builtinValuePatterns.getValue(name)

    // Scalar value regexes are shared with the KSP validator via GherkinTypes so the two never drift.
    // {string} owns its pattern here because the runtime matches the quoted token, not the bare value.
    private val builtins =
        listOf(
            PlaceholderDef("{int}", "{int}", scalarPattern("int"), { it.toInt() }),
            PlaceholderDef("{long}", "{long}", scalarPattern("long"), { it.toLong() }),
            PlaceholderDef("{float}", "{float}", scalarPattern("float"), { it.toFloat() }),
            PlaceholderDef("{double}", "{double}", scalarPattern("double"), { it.toDouble() }),
            PlaceholderDef("{string}", "{string}", """"[^"]*"""", { it.removeSurrounding("\"") }),
            PlaceholderDef("{word}", "{word}", scalarPattern("word"), { it }),
            // Anonymous: a quoted string or a bare word, quotes stripped. Emitted by KSP when one
            // step is written both as `user types "a"` and as `user types <login>` in an outline —
            // the outline row arrives unquoted at run time, which `{string}` alone would reject.
            PlaceholderDef("{}", "{}", """"[^"]*"|[^\s"]+""", { it.removeSurrounding("\"") }),
            PlaceholderDef("{boolean}", "{boolean}", scalarPattern("boolean"), { it.toBooleanStrict() }),
        )

    private val customScalar = mutableListOf<PlaceholderDef>()
    private val tableTypes = mutableListOf<TableTypeDef>()

    fun register(
        name: String,
        pattern: String,
        convert: (String) -> Any,
    ) {
        val placeholder = "{$name}"
        customScalar.removeAll { it.name == placeholder }
        customScalar.add(PlaceholderDef(placeholder, placeholder, pattern, convert))
    }

    fun registerTableType(
        name: String,
        convert: (Map<String, String?>) -> Any,
    ) {
        tableTypes.removeAll { it.name == name }
        tableTypes.add(TableTypeDef(name, convert))
    }

    fun findTableConverter(): ((Map<String, String?>) -> Any)? = tableTypes.firstOrNull()?.convert

    fun merge(other: TypeRegistry): TypeRegistry {
        val thisNames = (customScalar.map { it.name } + tableTypes.map { it.name }).toSet()
        val otherNames = (other.customScalar.map { it.name } + other.tableTypes.map { it.name }).toSet()
        val conflicts = thisNames intersect otherNames
        if (conflicts.isNotEmpty()) {
            error("TypeRegistry merge conflict: duplicate type name(s): ${conflicts.joinToString()}")
        }
        val merged = TypeRegistry()
        merged.customScalar.addAll(customScalar)
        merged.customScalar.addAll(other.customScalar)
        merged.tableTypes.addAll(tableTypes)
        merged.tableTypes.addAll(other.tableTypes)
        return merged
    }

    /** Active placeholders: custom scalars first (override builtins with same name), then builtins. */
    private fun activePlaceholders(): List<PlaceholderDef> {
        val customNames = customScalar.map { it.name }.toSet()
        return customScalar + builtins.filter { it.name !in customNames }
    }

    fun compile(expression: String): CompiledExpression {
        val active = activePlaceholders().distinctBy { it.pattern }
        val byPattern = active.associateBy { it.pattern }
        val placeholder = Regex(active.joinToString("|") { Regex.escape(it.pattern) })

        if (placeholder.containsMatchIn(expression)) {
            // One left-to-right pass: converters come out in the order the placeholders appear.
            // (Measuring positions in a string whose earlier placeholders were already expanded to
            // regex groups of different lengths mis-orders them once a pattern grows.)
            val converters = mutableListOf<(String) -> Any>()
            val pattern =
                placeholder.replace(expression) { m ->
                    val ph = byPattern.getValue(m.value)
                    converters.add(ph.convert)
                    "(${ph.regexGroup})"
                }
            val regex = Regex("^$pattern$")
            return CompiledExpression(regex) { match ->
                match.groupValues.drop(1).mapIndexed { i, v -> converters[i](v) }
            }
        } else {
            val regex = Regex("^$expression$")
            return CompiledExpression(regex) { match ->
                match.groupValues.drop(1).map { it }
            }
        }
    }
}
