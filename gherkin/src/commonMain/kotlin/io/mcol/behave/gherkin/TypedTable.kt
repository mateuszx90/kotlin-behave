package io.mcol.behave.gherkin

import kotlin.reflect.KClass

/**
 * Type-safe base class for Gherkin data tables.
 *
 * Provides strongly-typed access to table rows with automatic validation and type conversion.
 *
 * Example:
 * ```kotlin
 * class UserTable : TypedTable {
 *     val name by string()
 *     val age by int(min = 18, max = 150)
 *     val role by enum<Role>()
 * }
 *
 * // Parse from Gherkin table
 * val users = UserTable.fromGherkin(gherkinTable)
 * for (row in users.rows) {
 *     println("${row["name"]}, age ${row["age"]}, role ${row["role"]}")
 * }
 * ```
 */
public abstract class TypedTable {
    protected var _rows: List<TypedTableRow> = emptyList()

    public open val rows: List<TypedTableRow> get() = _rows

    /**
     * Convert from GherkinTable with validation.
     *
     * @param table The source Gherkin table
     * @return Parsed and validated TypedTable
     * @throws TableValidationException if table doesn't match schema
     */
    public companion object {
        public fun <T : TypedTable> fromGherkin(
            table: GherkinTable,
            schemaClass: KClass<T>,
        ): T = fromGherkin(table, schemaClass, strictValidation = true)

        public fun <T : TypedTable> fromGherkin(
            table: GherkinTable,
            schemaClass: KClass<T>,
            strictValidation: Boolean,
        ): T {
            val instance = schemaClass.constructors.first().call()
            instance.parseGherkin(table, strictValidation)
            return instance
        }
    }

    /**
     * Parse Gherkin table into this schema (internal API).
     */
    public fun parseGherkin(
        table: GherkinTable,
        strictValidation: Boolean = true,
    ): TypedTable {
        val schema = getSchemaColumns()

        if (strictValidation && table.headers.size != schema.size) {
            throw TableValidationException(
                "Column count mismatch: expected ${schema.size}, got ${table.headers.size}"
            )
        }

        if (strictValidation) {
            for ((idx, header) in table.headers.withIndex()) {
                if (idx < schema.size && schema[idx].name != header) {
                    throw TableValidationException(
                        "Column name mismatch at index $idx: expected '${schema[idx].name}', got '$header'"
                    )
                }
            }
        }

        val typedRows = mutableListOf<TypedTableRow>()
        for ((rowIdx, row) in table.rows.withIndex()) {
            typedRows.add(parseRow(row, rowIdx, schema, table.headers))
        }

        _rows = typedRows
        return this
    }

    protected open fun getSchemaColumns(): List<TypedColumnDefinition<*>> = emptyList()

    protected open fun parseRow(
        row: List<String>,
        rowIndex: Int,
        schema: List<TypedColumnDefinition<*>>,
        headers: List<String>,
    ): TypedTableRow {
        val values = mutableMapOf<String, Any?>()

        for ((idx, header) in headers.withIndex()) {
            if (idx >= row.size) break

            val columnDef = schema.find { it.name == header }
            if (columnDef != null) {
                try {
                    val value = columnDef.parse(row[idx])
                    values[header] = value
                } catch (e: Exception) {
                    throw TableValidationException(
                        "Row ${rowIndex + 1}: Invalid value for '$header': ${row[idx]}\n${e.message}"
                    )
                }
            }
        }

        return TypedTableRowImpl(values)
    }

    /**
     * Convert to GherkinTable for compatibility.
     */
    public fun toGherkin(): GherkinTable {
        val schemaHeaders = getSchemaColumns().map { it.name }
        val convertedRows = _rows.map { row ->
            schemaHeaders.map { header -> row[header]?.toString() ?: "" }
        }
        return GherkinTable(schemaHeaders, convertedRows)
    }
}

/**
 * Strongly-typed row accessor.
 */
public interface TypedTableRow {
    public operator fun get(fieldName: String): Any?
}

/**
 * Default implementation.
 */
internal class TypedTableRowImpl(private val values: Map<String, Any?>) : TypedTableRow {
    override fun get(fieldName: String): Any? = values[fieldName]
}

/**
 * Column definition with type and validation.
 */
public abstract class TypedColumnDefinition<T>(
    public val name: String,
    public val nullable: Boolean = false,
) {
    public abstract fun parse(value: String): T?

    public abstract fun validate(value: T?): String? // Returns null if valid, error message if invalid
}

/**
 * Validation exception with detailed error information.
 */
public class TableValidationException(message: String, cause: Throwable? = null) :
    Exception(message, cause)
