package io.mcol.behave.examples

import io.mcol.behave.annotations.BehaveFeature
import io.mcol.behave.gherkin.GherkinTable
import io.mcol.behave.gherkin.StringColumn
import io.mcol.behave.gherkin.IntColumn
import io.mcol.behave.gherkin.EmailColumn
import io.mcol.behave.gherkin.EnumColumn
import io.mcol.behave.gherkin.DurationColumn
import io.mcol.behave.gherkin.LocalDateColumn
import io.mcol.behave.gherkin.LocalTimeColumn
import io.mcol.behave.gherkin.TypedTable
import io.mcol.behave.gherkin.TypedColumnDefinition
import kotlin.test.assertEquals

enum class UserRole { ADMIN, USER, GUEST }

/** Example: User table with type validation */
class UserTable : TypedTable() {
    override fun getSchemaColumns(): List<TypedColumnDefinition<*>> = listOf(
        StringColumn("name", minLength = 1),
        IntColumn("age", min = 0, max = 150),
        EmailColumn("email"),
        EnumColumn("role", UserRole::class),
    )
}

/** Example: Recipe table with duration validation */
class RecipeTable : TypedTable() {
    override fun getSchemaColumns(): List<TypedColumnDefinition<*>> = listOf(
        StringColumn("name"),
        DurationColumn("prepTime"),
        IntColumn("servings", min = 1, max = 100),
    )
}

/** Example: Event table with date/time validation */
class EventTable : TypedTable() {
    override fun getSchemaColumns(): List<TypedColumnDefinition<*>> = listOf(
        StringColumn("name"),
        LocalDateColumn("date"),
        LocalTimeColumn("time"),
        StringColumn("location"),
    )
}

/**
 * Step implementations demonstrating TypedTable usage.
 *
 * TypedTable provides:
 * - Type-safe parsing of Gherkin tables
 * - Automatic validation based on column type
 * - Easy access to parsed values with proper types
 * - Detailed error messages with row/column info
 */
@BehaveFeature("features/18_type_safe_tables.feature")
class TypeSafeTableSteps {
    private lateinit var users: UserTable
    private lateinit var recipes: RecipeTable
    private lateinit var events: EventTable

    suspend fun givenTheFollowingUsers(table: GherkinTable) {
        users = UserTable().parseGherkin(table)
    }

    suspend fun thenUsersAreRegisteredWithCorrectTypes(count: Int) {
        assertEquals(count, users.rows.size)
    }

    suspend fun andNameIsARole(name: String, role: String) {
        val userRole = UserRole.valueOf(role)
        val user = users.rows.find { it["name"] as String == name }
        assertEquals(userRole, user?.get("role") as UserRole)
    }

    suspend fun andNameIsAgeCount(name: String, age: Int) {
        val user = users.rows.find { it["name"] as String == name }
        assertEquals(age, user?.get("age") as Int)
    }

    suspend fun givenTheFollowingRecipes(table: GherkinTable) {
        recipes = RecipeTable().parseGherkin(table)
    }

    suspend fun thenRecipeNameTakesMinutesToPrepare(name: String, minutes: Int) {
        val recipe = recipes.rows.find { it["name"] as String == name }
        val duration = recipe?.get("prepTime") as kotlin.time.Duration
        assertEquals(minutes * 60 * 1000L, duration.inWholeMilliseconds)
    }

    suspend fun andRecipeNameServesCount(name: String, servings: Int) {
        val recipe = recipes.rows.find { it["name"] as String == name }
        assertEquals(servings, recipe?.get("servings") as Int)
    }

    suspend fun givenTheFollowingEvents(table: GherkinTable) {
        events = EventTable().parseGherkin(table)
    }

    suspend fun thenEventNameIsScheduledForDateAtTime(name: String, date: String, time: String) {
        val event = events.rows.find { it["name"] as String == name }
        assertEquals(date, event?.get("date") as String)
        assertEquals(time, event?.get("time") as String)
    }
}
