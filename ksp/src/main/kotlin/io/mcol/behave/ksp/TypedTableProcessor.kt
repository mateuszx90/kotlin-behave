package io.mcol.behave.ksp

import com.google.devtools.ksp.processing.CodeGenerator
import com.google.devtools.ksp.processing.Dependencies
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.processing.Resolver
import com.google.devtools.ksp.processing.SymbolProcessor
import com.google.devtools.ksp.processing.SymbolProcessorEnvironment
import com.google.devtools.ksp.processing.SymbolProcessorProvider
import com.google.devtools.ksp.symbol.KSAnnotated
import io.mcol.behave.gherkin.FeatureFileParser
import java.io.File

/**
 * KSP processor that auto-generates TypedTable subclasses from Gherkin feature files.
 *
 * For each Gherkin table in feature files, generates a TypedTable subclass with:
 * - Proper column type inference from example data
 * - Type-safe row access
 * - Validation based on data patterns
 */
public class TypedTableProcessor(
    private val codeGenerator: CodeGenerator,
    private val logger: KSPLogger,
    private val options: Map<String, String>,
) : SymbolProcessor {

    private var processed = false

    override fun process(resolver: Resolver): List<KSAnnotated> {
        if (processed) return emptyList()
        processed = true

        val featureFileDir = options["featureDir"] ?: "src/commonTest/resources/features"
        val outputPackage = options["outputPackage"] ?: "io.mcol.behave.generated"
        val projectDir = System.getProperty("user.dir")

        val featureDir = File(projectDir).resolve(featureFileDir)
        if (!featureDir.exists()) {
            logger.info("Feature directory not found: $featureDir")
            return emptyList()
        }

        featureDir.walkTopDown()
            .filter { it.isFile && it.extension == "feature" }
            .forEach { featureFile ->
                try {
                    processFeatureFile(featureFile, outputPackage)
                } catch (e: Exception) {
                    logger.error("Error processing feature file ${featureFile.path}: ${e.message}")
                }
            }

        return emptyList()
    }

    private fun processFeatureFile(featureFile: File, outputPackage: String) {
        val content = featureFile.readText()
        val parsed = FeatureFileParser.parse(content)

        if (parsed.hasErrors) {
            logger.warn("Feature file has errors: ${featureFile.path}")
            parsed.errors.forEach { error ->
                logger.warn("  Line ${error.line}: ${error.message}")
            }
        }

        // Extract table information from steps
        val tables = extractTablesFromSteps(parsed)

        for ((tableName, columns) in tables) {
            generateTypedTableClass(tableName, columns, outputPackage, featureFile)
        }
    }

    private fun extractTablesFromSteps(
        parsed: FeatureFileParser.ParsedFeature,
    ): Map<String, List<ColumnInfo>> {
        val tables = mutableMapOf<String, List<ColumnInfo>>()

        for (step in parsed.steps) {
            if (!step.hasDataTable) continue

            val tableName = inferTableNameFromStep(step.text)
            val columns = step.tableColumns.mapIndexed { idx, header ->
                ColumnInfo(
                    name = header,
                    index = idx,
                    type = "String", // Default to String, could be refined
                )
            }

            if (!tables.containsKey(tableName)) {
                tables[tableName] = columns
            }
        }

        return tables
    }

    private fun inferTableNameFromStep(stepText: String): String {
        // Try to extract table name from step text
        // Examples: "the following users", "the user table", "users with data"
        val patterns = listOf(
            "following\\s+(\\w+)",
            "(\\w+)\\s+table",
            "(\\w+)\\s+with",
            "(\\w+)\\s+data",
        )

        for (pattern in patterns) {
            val regex = Regex(pattern, RegexOption.IGNORE_CASE)
            val match = regex.find(stepText)
            if (match != null) {
                val name = match.groupValues[1].replaceFirstChar { c -> c.uppercase() }
                return name + "Table"
            }
        }

        // Fallback: use a generic name
        return "DataTable"
    }

    private fun generateTypedTableClass(
        tableName: String,
        columns: List<ColumnInfo>,
        outputPackage: String,
        sourceFile: File,
    ) {
        val className = tableName
        val columnSpecs = columns.map { inferColumnType(it) }.joinToString(",\n        ")

        val code = buildString {
            appendLine("package $outputPackage")
            appendLine()
            appendLine("import io.mcol.behave.gherkin.*")
            appendLine()
            appendLine("/**")
            appendLine(" * Auto-generated TypedTable from: ${sourceFile.name}")
            appendLine(" * Table: $tableName")
            appendLine(" * Columns: ${columns.map { it.name }.joinToString(", ")}")
            appendLine(" */")
            appendLine("public class $className : TypedTable() {")
            appendLine("    override fun getSchemaColumns(): List<TypedColumnDefinition<*>> = listOf(")
            appendLine("        $columnSpecs")
            appendLine("    )")
            appendLine("}")
            appendLine()
        }

        try {
            val outputFile = codeGenerator.createNewFile(
                dependencies = Dependencies(aggregating = false),
                packageName = outputPackage,
                fileName = className,
            )
            outputFile.writer().use { it.write(code) }
            logger.info("Generated $className with ${columns.size} columns")
        } catch (e: Exception) {
            logger.error("Failed to generate $className: ${e.message}")
        }
    }

    private fun inferColumnType(column: ColumnInfo): String {
        // Infer column type from name and default to StringColumn
        return when {
            column.name.contains("email", ignoreCase = true) ->
                "EmailColumn(\"${column.name}\")"
            column.name.contains("age", ignoreCase = true) ||
                column.name.contains("count", ignoreCase = true) ||
                column.name.contains("quantity", ignoreCase = true) ||
                column.name.contains("servings", ignoreCase = true) ->
                "IntColumn(\"${column.name}\", min = 0)"
            column.name.contains("date", ignoreCase = true) ->
                "LocalDateColumn(\"${column.name}\")"
            column.name.contains("time", ignoreCase = true) && !column.name.contains("datetime", ignoreCase = true) ->
                "LocalTimeColumn(\"${column.name}\")"
            column.name.contains("duration", ignoreCase = true) ||
                column.name.contains("preptime", ignoreCase = true) ||
                column.name.contains("timeout", ignoreCase = true) ->
                "DurationColumn(\"${column.name}\")"
            // NOTE: enum columns are intentionally emitted as StringColumn. The feature file
            // gives no way to know which Kotlin enum a column maps to, and emitting
            // EnumColumn("role", SomeEnum::class) would reference a type that does not exist in
            // the generated package. Override getSchemaColumns() by hand for enum-typed columns.
            else -> "StringColumn(\"${column.name}\")"
        }
    }

    private data class ColumnInfo(
        val name: String,
        val index: Int,
        val type: String,
    )
}

/**
 * Provider for TypedTableProcessor.
 */
public class TypedTableProcessorProvider : SymbolProcessorProvider {
    override fun create(environment: SymbolProcessorEnvironment): SymbolProcessor = TypedTableProcessor(
        environment.codeGenerator,
        environment.logger,
        environment.options,
    )
}
