package io.mcol.behave.examples

import io.mcol.behave.annotations.BehaveFeature
import io.mcol.behave.gherkin.DurationColumn
import io.mcol.behave.gherkin.EmailColumn
import io.mcol.behave.gherkin.EnumColumn
import io.mcol.behave.gherkin.GherkinTable
import io.mcol.behave.gherkin.IntColumn
import io.mcol.behave.gherkin.LocalDateColumn
import io.mcol.behave.gherkin.LocalTimeColumn
import io.mcol.behave.gherkin.StringColumn
import io.mcol.behave.gherkin.TypedColumnDefinition
import io.mcol.behave.gherkin.TypedTable
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration

/**
 * ## Example 18: Type-safe data tables
 *
 * Demonstrates the [TypedTable] runtime: a table schema is declared once via
 * [TypedTable.getSchemaColumns], and [TypedTable.parseGherkin] then converts the raw
 * String cells into strongly-typed, validated values (Int, Enum, Duration, date/time).
 *
 * The KSP-generated `*Row` classes expose every column as a `String`; here each step
 * feeds those cells into a [TypedTable] so the assertions can work with real types
 * (`Role.ADMIN`, `Int`, `Duration`) instead of re-parsing strings by hand.
 */
@BehaveFeature("features/18_type_safe_tables.feature")
class TypeSafeTableSteps : TypeSafeTableStepsSpec {

    enum class Role { ADMIN, USER, GUEST }

    class UserTable : TypedTable() {
        override fun getSchemaColumns(): List<TypedColumnDefinition<*>> = listOf(
            StringColumn("name", minLength = 1),
            IntColumn("age", min = 0, max = 150),
            EmailColumn("email"),
            EnumColumn<Role>("role"),
        )
    }

    class RecipeTable : TypedTable() {
        override fun getSchemaColumns(): List<TypedColumnDefinition<*>> = listOf(
            StringColumn("name"),
            DurationColumn("prepTime"),
            IntColumn("servings", min = 1, max = 100),
        )
    }

    class EventTable : TypedTable() {
        override fun getSchemaColumns(): List<TypedColumnDefinition<*>> = listOf(
            StringColumn("name"),
            LocalDateColumn("date"),
            LocalTimeColumn("time"),
            StringColumn("location"),
        )
    }

    private lateinit var users: UserTable
    private lateinit var recipes: RecipeTable
    private lateinit var events: EventTable

    override suspend fun theFollowingRegisteredUsers(rows: List<TheFollowingRegisteredUsersRow>) {
        val table = GherkinTable(
            headers = listOf("name", "age", "email", "role"),
            rows = rows.map { listOf(it.name, it.age, it.email, it.role) },
        )
        users = UserTable().also { it.parseGherkin(table) }
    }

    override suspend fun usersAreRegisteredWithCorrectTypes(int: Int) {
        assertEquals(int, users.rows.size)
        // Columns come back as their declared types, not raw strings.
        users.rows.forEach { row ->
            assertTrue(row["age"] is Int, "age should be parsed as Int")
            assertTrue(row["role"] is Role, "role should be parsed as Role enum")
        }
    }

    override suspend fun aliceIsAnADMIN() {
        val alice = users.rows.first { it["name"] == "Alice" }
        assertEquals(Role.ADMIN, alice["role"])
    }

    override suspend fun bobIsAge(int: Int) {
        val bob = users.rows.first { it["name"] == "Bob" }
        assertEquals(int, bob["age"])
    }

    override suspend fun theFollowingRecipes(rows: List<TheFollowingRecipesRow>) {
        val table = GherkinTable(
            headers = listOf("name", "prepTime", "servings"),
            rows = rows.map { listOf(it.name, it.prepTime, it.servings) },
        )
        recipes = RecipeTable().also { it.parseGherkin(table) }
    }

    override suspend fun recipeTakesMinutesToPrepare(string: String, int: Int) {
        val recipe = recipes.rows.first { it["name"] == string }
        assertEquals(int.toLong(), (recipe["prepTime"] as Duration).inWholeMinutes)
    }

    override suspend fun recipeServesPeople(string: String, int: Int) {
        val recipe = recipes.rows.first { it["name"] == string }
        assertEquals(int, recipe["servings"])
    }

    override suspend fun theFollowingEvents(rows: List<TheFollowingEventsRow>) {
        val table = GherkinTable(
            headers = listOf("name", "date", "time", "location"),
            rows = rows.map { listOf(it.name, it.date, it.time, it.location) },
        )
        events = EventTable().also { it.parseGherkin(table) }
    }

    override suspend fun eventIsScheduledFor20260721At143000(string: String) {
        val event = events.rows.first { it["name"] == string }
        assertEquals("2026-07-21", event["date"])
        assertEquals("14:30:00", event["time"])
    }
}
