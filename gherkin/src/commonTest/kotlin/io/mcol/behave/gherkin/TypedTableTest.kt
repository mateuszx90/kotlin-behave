package io.mcol.behave.gherkin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

enum class Role { ADMIN, USER, GUEST }

// Minimal test schemas
class UserTable : TypedTable() {
    override fun getSchemaColumns(): List<TypedColumnDefinition<*>> = listOf(
        StringColumn("name", minLength = 1),
        IntColumn("age", min = 0, max = 150),
        EmailColumn("email"),
        EnumColumn("role", Role::class),
    )
}

class RecipeTable : TypedTable() {
    override fun getSchemaColumns(): List<TypedColumnDefinition<*>> = listOf(
        StringColumn("name"),
        DurationColumn("prepTime"),
        IntColumn("servings", min = 1, max = 100),
    )
}

class TypedTableTest {

    @Test
    fun parseStringColumn() {
        val schema = StringColumn("name")
        val result = schema.parse("Alice")
        assertEquals("Alice", result)
    }

    @Test
    fun stringColumnValidatesLength() {
        val schema = StringColumn("name", minLength = 3, maxLength = 10)
        val error = schema.validate("ab")
        assertEquals("Length must be >= 3", error)
    }

    @Test
    fun stringColumnEmptyWhenNullable() {
        val schema = StringColumn("name", nullable = true)
        val result = schema.parse("")
        assertEquals(null, result)
    }

    @Test
    fun parseIntColumn() {
        val schema = IntColumn("age")
        val result = schema.parse("30")
        assertEquals(30, result)
    }

    @Test
    fun intColumnValidatesRange() {
        val schema = IntColumn("age", min = 18, max = 150)
        val error = schema.validate(200)
        assertEquals("Value must be <= 150", error)
    }

    @Test
    fun intColumnThrowsOnInvalid() {
        val schema = IntColumn("age")
        assertFailsWith<IllegalArgumentException> {
            schema.parse("abc")
        }
    }

    @Test
    fun parseLongColumn() {
        val schema = LongColumn("id")
        val result = schema.parse("9223372036854775807")
        assertEquals(9223372036854775807L, result)
    }

    @Test
    fun parseDoubleColumn() {
        val schema = DoubleColumn("price")
        val result = schema.parse("3.14")
        assertEquals(3.14, result)
    }

    @Test
    fun parseBooleanColumn() {
        val schema = BooleanColumn("active")
        assertEquals(true, schema.parse("true"))
        assertEquals(true, schema.parse("yes"))
        assertEquals(true, schema.parse("1"))
        assertEquals(false, schema.parse("false"))
        assertEquals(false, schema.parse("no"))
        assertEquals(false, schema.parse("0"))
    }

    @Test
    fun booleanColumnThrowsOnInvalid() {
        val schema = BooleanColumn("active")
        assertFailsWith<IllegalArgumentException> {
            schema.parse("maybe")
        }
    }

    @Test
    fun parseEnumColumn() {
        val schema = EnumColumn("role", Role::class)
        assertEquals(Role.ADMIN, schema.parse("ADMIN"))
        assertEquals(Role.USER, schema.parse("USER"))
    }

    @Test
    fun enumColumnCaseInsensitive() {
        val schema = EnumColumn("role", Role::class)
        assertEquals(Role.ADMIN, schema.parse("admin"))
        assertEquals(Role.ADMIN, schema.parse("Admin"))
    }

    @Test
    fun enumColumnThrowsOnInvalid() {
        val schema = EnumColumn("role", Role::class)
        val ex = assertFailsWith<IllegalArgumentException> {
            schema.parse("UNKNOWN")
        }
        assertTrue(ex.message?.contains("ADMIN") ?: false)
        assertTrue(ex.message?.contains("USER") ?: false)
    }

    @Test
    fun parseDurationColumn() {
        val schema = DurationColumn("time")
        val result30m = schema.parse("30m")
        val result1h = schema.parse("1h")
        val resultComplex = schema.parse("1h30m45s")

        assertEquals(1800000L, result30m?.inWholeMilliseconds)
        assertEquals(3600000L, result1h?.inWholeMilliseconds)
        assertEquals(5445000L, resultComplex?.inWholeMilliseconds)
    }

    @Test
    fun parseEmailColumn() {
        val schema = EmailColumn("email")
        assertEquals("alice@example.com", schema.parse("alice@example.com"))
    }

    @Test
    fun emailColumnValidatesFormat() {
        val schema = EmailColumn("email")
        val error = schema.validate("not-an-email")
        assertEquals("'not-an-email' is not a valid email address", error)
    }

    @Test
    fun parseStringListColumn() {
        val schema = StringListColumn("tags", delimiter = ",")
        val result = schema.parse("python,testing,automation")
        assertEquals(listOf("python", "testing", "automation"), result)
    }

    @Test
    fun stringListTrimsPadding() {
        val schema = StringListColumn("tags", delimiter = ",")
        val result = schema.parse("python , testing , automation")
        assertEquals(listOf("python", "testing", "automation"), result)
    }

    @Test
    fun fromGherkinParsesTable() {
        val table = GherkinTable(
            headers = listOf("name", "age", "email", "role"),
            rows = listOf(
                listOf("Alice", "30", "alice@example.com", "ADMIN"),
                listOf("Bob", "25", "bob@example.com", "USER"),
            ),
        )

        val users = UserTable().parseGherkin(table)
        assertEquals(2, users.rows.size)

        val row0 = users.rows[0]
        assertEquals("Alice", row0["name"] as String)
        assertEquals(30, row0["age"] as Int)
        assertEquals("alice@example.com", row0["email"] as String)
        assertEquals(Role.ADMIN, row0["role"] as Role)
    }

    @Test
    fun fromGherkinValidatesColumnNames() {
        val table = GherkinTable(
            headers = listOf("username", "age", "email", "role"),
            rows = listOf(listOf("Alice", "30", "alice@example.com", "ADMIN")),
        )

        val ex = assertFailsWith<TableValidationException> {
            UserTable().parseGherkin(table)
        }
        assertTrue(ex.message?.contains("Column name mismatch") ?: false)
    }

    @Test
    fun fromGherkinValidatesColumnCount() {
        val table = GherkinTable(
            headers = listOf("name", "age", "email"),
            rows = listOf(listOf("Alice", "30", "alice@example.com")),
        )

        val ex = assertFailsWith<TableValidationException> {
            UserTable().parseGherkin(table)
        }
        assertTrue(ex.message?.contains("Column count mismatch") ?: false)
    }

    @Test
    fun fromGherkinValidatesRowValues() {
        val table = GherkinTable(
            headers = listOf("name", "age", "email", "role"),
            rows = listOf(
                listOf("Alice", "abc", "alice@example.com", "ADMIN"),
            ),
        )

        val ex = assertFailsWith<TableValidationException> {
            UserTable().parseGherkin(table)
        }
        assertTrue(ex.message?.contains("Row 1") ?: false)
        assertTrue(ex.message?.contains("age") ?: false)
    }

    @Test
    fun fromGherkinErrorIncludesRowNumber() {
        val table = GherkinTable(
            headers = listOf("name", "age", "email", "role"),
            rows = listOf(
                listOf("Alice", "30", "alice@example.com", "ADMIN"),
                listOf("Bob", "25", "invalid-email", "USER"),
            ),
        )

        val ex = assertFailsWith<TableValidationException> {
            UserTable().parseGherkin(table)
        }
        assertTrue(ex.message?.contains("Row 2") ?: false)
    }

    @Test
    fun toGherkinConvertsBack() {
        val table = GherkinTable(
            headers = listOf("name", "age", "email", "role"),
            rows = listOf(listOf("Alice", "30", "alice@example.com", "ADMIN")),
        )

        val users = UserTable().parseGherkin(table)
        val converted = users.toGherkin()

        assertEquals(table.headers, converted.headers)
        assertEquals(table.rows.size, converted.rows.size)
    }

    @Test
    fun multipleRowsWithMixedData() {
        val table = GherkinTable(
            headers = listOf("name", "age", "email", "role"),
            rows = listOf(
                listOf("Alice", "30", "alice@example.com", "admin"),
                listOf("Bob", "25", "bob@example.com", "USER"),
                listOf("Charlie", "35", "charlie@example.com", "Guest"),
            ),
        )

        val users = UserTable().parseGherkin(table)
        assertEquals(3, users.rows.size)

        assertEquals(Role.ADMIN, users.rows[0]["role"] as Role)
        assertEquals(Role.USER, users.rows[1]["role"] as Role)
        assertEquals(Role.GUEST, users.rows[2]["role"] as Role)
    }

    @Test
    fun durationColumnsInTable() {
        val table = GherkinTable(
            headers = listOf("name", "prepTime", "servings"),
            rows = listOf(
                listOf("Pasta", "30m", "4"),
                listOf("Stir Fry", "20m", "2"),
                listOf("Stew", "2h", "6"),
            ),
        )

        val recipes = RecipeTable().parseGherkin(table)
        assertEquals(3, recipes.rows.size)

        val row0 = recipes.rows[0]
        assertEquals("Pasta", row0["name"])
        assertEquals(1800000L, (row0["prepTime"] as kotlin.time.Duration).inWholeMilliseconds)
        assertEquals(4, row0["servings"] as Int)
    }

    @Test
    fun validationExceptionHasDetailedMessage() {
        val table = GherkinTable(
            headers = listOf("name", "age", "email", "role"),
            rows = listOf(listOf("Alice", "200", "alice@example.com", "ADMIN")),
        )

        val ex = assertFailsWith<TableValidationException> {
            UserTable().parseGherkin(table)
        }
        val message = ex.message ?: ""
        assertTrue(message.contains("Row 1"))
        assertTrue(message.contains("age"))
        assertTrue(message.contains("200"))
    }

    @Test
    fun emptyStringOnNullableField() {
        val schema = StringColumn("optional", nullable = true)
        val result = schema.parse("")
        assertEquals(null, result)
    }

    @Test
    fun emptyStringOnRequiredFieldThrows() {
        val schema = StringColumn("required")
        assertFailsWith<IllegalArgumentException> {
            schema.parse("")
        }
    }

    @Test
    fun tableLenientMode() {
        val table = GherkinTable(
            headers = listOf("name", "age", "email", "role", "extra"),
            rows = listOf(listOf("Alice", "30", "alice@example.com", "ADMIN", "ignored")),
        )

        val users = UserTable().parseGherkin(table, strictValidation = false)
        assertEquals(1, users.rows.size)
    }

    @Test
    fun localDateColumnParsesIsoFormat() {
        val schema = LocalDateColumn("date")
        val result = schema.parse("2024-03-15")
        assertEquals("2024-03-15", result)
    }

    @Test
    fun localDateColumnRejectsInvalidFormat() {
        val schema = LocalDateColumn("date")
        assertFailsWith<IllegalArgumentException> {
            schema.parse("03/15/2024")
        }
    }

    @Test
    fun localDateColumnNullable() {
        val schema = LocalDateColumn("date", nullable = true)
        assertEquals(null, schema.parse(""))
    }

    @Test
    fun localTimeColumnParsesIsoFormat() {
        val schema = LocalTimeColumn("time")
        val result1 = schema.parse("14:30:45")
        val result2 = schema.parse("14:30:45.123")
        assertEquals("14:30:45", result1)
        assertEquals("14:30:45.123", result2)
    }

    @Test
    fun localTimeColumnRejectsInvalidFormat() {
        val schema = LocalTimeColumn("time")
        assertFailsWith<IllegalArgumentException> {
            schema.parse("2:30 PM")
        }
    }

    @Test
    fun zonedDateTimeColumnParsesIsoFormat() {
        val schema = ZonedDateTimeColumn("datetime")
        val result = schema.parse("2024-03-15T14:30:45+01:00")
        assertEquals("2024-03-15T14:30:45+01:00", result)
    }

    @Test
    fun zonedDateTimeColumnRejectsInvalidFormat() {
        val schema = ZonedDateTimeColumn("datetime")
        assertFailsWith<IllegalArgumentException> {
            schema.parse("2024-03-15 14:30:45")
        }
    }

    @Test
    fun customConverterForLocalDate() {
        val customConverter = object : ColumnConverter<String> {
            override fun parse(value: String): String? = if (value.matches(Regex("\\d{1,2}/\\d{1,2}/\\d{4}"))) {
                value
            } else {
                null
            }
        }

        val schema = LocalDateColumn("date", format = "MM/dd/yyyy", converter = customConverter)
        val result = schema.parse("03/15/2024")
        assertEquals("03/15/2024", result)
    }

    @Test
    fun customConverterThrowsOnInvalidDate() {
        val customConverter = object : ColumnConverter<String> {
            override fun parse(value: String): String? = if (value.matches(Regex("\\d{1,2}/\\d{1,2}/\\d{4}"))) {
                value
            } else {
                null
            }
        }

        val schema = LocalDateColumn("date", format = "MM/dd/yyyy", converter = customConverter)
        assertFailsWith<IllegalArgumentException> {
            schema.parse("2024-03-15")
        }
    }
}
