# Type-Safe Table Builders — Proposal

Current Gherkin tables are **stringly typed**. This proposal adds **type-safe builders** for programmatic table construction.

> **Ready to enable?** See [TYPE_SAFE_TABLES_SETUP.md](TYPE_SAFE_TABLES_SETUP.md) for configuration, migration path, and examples.

## Problem: Current Approach (Stringly Typed)

### 1. Feature Files (Always Strings)

```gherkin
Feature: User Management
  Scenario Outline: Create users
    Given users with:
      | name  | age | status    | email                |
      | Alice | 30  | active    | alice@example.com    |
      | Bob   | 25  | inactive  | bob@example.com      |
    When I create them
    Then all are created

    Examples:
      | name    | age | status | email            |
      | Charlie | 35  | active | charlie@example  |  # <- Typo: missing .com
      | Dave    | 40  | banned | dave@example.com |  # <- What is "banned"?
```

**Problems:**
- ❌ Typo in email — not caught until runtime
- ❌ Invalid enum "banned" — not caught until runtime
- ❌ Type mismatch (age as string "abc") — not caught until runtime
- ❌ IDE has no autocomplete for valid enum values

### 2. Programmatic Construction (Current)

```kotlin
@BehaveFeature("features/users.feature")
class UserSteps : UserStepsSpec {
    override suspend fun givenUsersWith(table: GherkinTable) {
        for (row in table.rows) {
            val name = row[0]           // What column is this?
            val age = row[1].toInt()    // Might fail at runtime
            val status = row[2]         // Is this "active" or "ACTIVE"?
            val email = row[3]          // No validation
            
            // No compile-time guarantee these are correct
            createUser(name, age, status, email)
        }
    }
}
```

**Problems:**
- ❌ Magic indices (row[0], row[1]) — easy to get wrong
- ❌ Manual type conversion — error-prone
- ❌ No validation at compile time
- ❌ IDE can't help (column names unknown)
- ❌ Renaming columns requires manual updates

---

## Solution: Type-Safe Table Builders

### 1. Define Table Schema (Once)

```kotlin
// Define the shape of a user table
class UserTable : TypedTable {
    val name by string()
    val age by int(min = 18, max = 150)
    val status by enum<UserStatus>()
    val email by email()  // Built-in email validator
}

enum class UserStatus {
    ACTIVE, INACTIVE, BANNED
}
```

### 2. Construct Tables with Type Safety

```kotlin
// Fluent builder — type-checked at compile time
val users = userTable {
    row {
        name = "Alice"
        age = 30                           // Type-checked: Int
        status = UserStatus.ACTIVE        // Type-checked: Enum, autocomplete
        email = "alice@example.com"       // Type-checked: Email format
    }
    row {
        name = "Bob"
        age = 25
        status = UserStatus.INACTIVE
        email = "bob@example.com"
    }
    row {
        name = "Charlie"
        age = 35
        status = UserStatus.ACTIVE
        email = "charlie@example.com"    // ✅ Valid format
    }
}
```

**Benefits:**
- ✅ Type-safe at compile time (age is Int, not String)
- ✅ Enum validation — only valid `UserStatus` values accepted
- ✅ Email validation — format checked automatically
- ✅ IDE autocomplete for column names and enum values
- ✅ Refactoring friendly — renaming columns is safe

### 3. Use in Steps (Type-Safe)

```kotlin
@BehaveFeature("features/users.feature")
class UserSteps : UserStepsSpec {
    override suspend fun givenUsersWith(table: GherkinTable) {
        // Parse and validate all rows at once
        val users = UserTable.fromGherkin(table)
        
        // Each row is strongly typed
        for (row in users.rows) {
            val name = row.name        // String (no casting)
            val age = row.age          // Int (already an int!)
            val status = row.status    // UserStatus (enum, not string)
            val email = row.email      // String (validated format)
            
            createUser(name, age, status, email)
        }
    }
}

// Or directly in tests without feature files
@BehaveFeature("features/users.feature")
class UserStepsTest : FreeSpec({
    gherkin("features/users.feature", generatedSteps) { _, run ->
        val users = userTable {
            row { name = "Alice"; age = 30; status = ACTIVE; email = "alice@example.com" }
            row { name = "Bob"; age = 25; status = INACTIVE; email = "bob@example.com" }
        }
        // users.toGherkinTable() converts back to GherkinTable for steps
        // Or steps accept TypedTable directly (if we extend them)
    }
})
```

### 4. Compile-Time Validation

**Before (Current — Runtime Errors)**
```kotlin
val table = GherkinTable(
    headers = listOf("name", "age", "status", "email"),
    rows = listOf(
        listOf("Alice", "abc", "UNKNOWN", "not-an-email")  // All wrong!
    )
)
// No error until runtime when parsing...
table.rows[0][1].toInt()  // NumberFormatException
```

**After (Proposal — Compile-Time Errors)**
```kotlin
val users = userTable {
    row {
        name = "Alice"
        age = "abc"                    // ❌ COMPILE ERROR: Expected Int
        status = UserStatus.UNKNOWN    // ❌ COMPILE ERROR: No such enum value
        email = "not-an-email"         // ❌ COMPILE ERROR: Invalid email format
    }
}
```

---

## API Design

### 1. Table Schema Definition

```kotlin
// Reusable schema
class RecipeTable : TypedTable {
    val name by string(minLength = 1, maxLength = 100)
    val servings by int(min = 1, max = 100)
    val prepTime by duration()              // "30m", "1h30m"
    val difficulty by enum<Difficulty>()
    val tags by stringList(delimiter = ",") // "pasta, italian, quick"
    val isVegetarian by boolean()
    val calories by int().optional()        // nullable
}

enum class Difficulty { EASY, MEDIUM, HARD }
```

### 2. Builder DSL

```kotlin
val recipes = recipeTable {
    row {
        name = "Pasta Carbonara"
        servings = 4
        prepTime = Duration.parseIso("PT30M")  // or "30m"
        difficulty = MEDIUM
        tags = listOf("pasta", "italian", "quick")
        isVegetarian = false
        calories = 450  // optional, can omit
    }
    row {
        name = "Vegetable Stir-Fry"
        servings = 2
        prepTime = "20m"  // String conversion works
        difficulty = EASY
        tags = listOf("vegetarian", "quick")
        isVegetarian = true
        // calories omitted (optional)
    }
}
```

### 3. Conversion to/from Gherkin

```kotlin
// Gherkin → TypedTable (in steps)
val recipes = RecipeTable.fromGherkin(gherkinTable)

// TypedTable → Gherkin (for compatibility)
val gherkin = recipes.toGherkin()

// Direct access (type-safe)
for (row in recipes.rows) {
    val name: String = row.name
    val servings: Int = row.servings
    val prepTime: Duration = row.prepTime
    val difficulty: Difficulty = row.difficulty
}
```

### 4. Validation Errors (Descriptive)

```kotlin
// Validation at parse time
try {
    val recipes = RecipeTable.fromGherkin(invalidTable)
} catch (e: TableValidationException) {
    println(e.message)
    // Row 2: Invalid value for 'difficulty': "UNKNOWN"
    //   Expected one of: EASY, MEDIUM, HARD
    // Row 3: Invalid value for 'prepTime': "not a duration"
    //   Expected format: "30m", "1h30m", "PT30M"
}
```

---

## Real-World Examples

### Example 1: User Registration

**Current (Stringly Typed)**
```kotlin
override suspend fun givenUsersExist(table: GherkinTable) {
    for (row in table.rows) {
        val username = row[0]
        val email = row[1]
        val role = row[2]  // Is it "admin" or "ADMIN"?
        val verified = row[3].toBoolean()  // Might throw
        createUser(username, email, role, verified)
    }
}
```

**Proposed (Type-Safe)**
```kotlin
// Schema defined once
class UserTable : TypedTable {
    val username by string(minLength = 3)
    val email by email()
    val role by enum<Role>()
    val verified by boolean()
}

enum class Role { ADMIN, USER, GUEST }

// Usage in steps
override suspend fun givenUsersExist(table: GherkinTable) {
    val users = UserTable.fromGherkin(table)
    for (row in users.rows) {
        val username: String = row.username  // No casting
        val email: String = row.email        // Validated format
        val role: Role = row.role            // Strongly typed
        val verified: Boolean = row.verified // Already parsed
        createUser(username, email, role, verified)
    }
}
```

**Benefits:**
- ✅ Email format validated automatically
- ✅ Role enum checked at parse time (fails fast if invalid)
- ✅ Boolean parsed correctly (not left as string)
- ✅ IDE shows field names (autocomplete works)
- ✅ Compile-time safety

### Example 2: Recipe Search

**Feature File (No Change)**
```gherkin
Scenario Outline: Search recipes
  Given recipes with:
    | name           | cuisine | difficulty | prepTime |
    | Pasta          | Italian | medium     | 30m      |
    | Stir Fry       | Thai    | easy       | 20m      |
  When I search for "<cuisine>"
  Then I find <count> recipes
```

**Type-Safe Steps**
```kotlin
class RecipeTable : TypedTable {
    val name by string()
    val cuisine by enum<Cuisine>()
    val difficulty by enum<Difficulty>()
    val prepTime by duration()  // Parses "30m", "1h30m", etc.
}

enum class Cuisine { ITALIAN, THAI, FRENCH, MEXICAN }
enum class Difficulty { EASY, MEDIUM, HARD }

@BehaveFeature("features/recipes.feature")
class RecipeSteps : RecipeStepsSpec {
    override suspend fun givenRecipesWith(table: GherkinTable) {
        val recipes = RecipeTable.fromGherkin(table)
        for (row in recipes.rows) {
            // All fields are properly typed
            recipeService.create(
                name = row.name,
                cuisine = row.cuisine,  // Enum, not string
                difficulty = row.difficulty,
                prepTime = row.prepTime  // Duration, not string
            )
        }
    }
}
```

**Why This Matters:**
- ❌ Old: `table[2]` — is this difficulty or cuisine? (magic index)
- ✅ New: `row.prepTime` — obvious which field, type is known
- ❌ Old: Parse duration manually in step (error-prone)
- ✅ New: `Duration` parsed automatically by schema
- ❌ Old: Runtime error if cuisine is "ITAL" (typo)
- ✅ New: Compile-time error if invalid enum value used

---

## Implementation Path

### Phase 1: Core API (Simple)

```kotlin
abstract class TypedTable {
    protected fun string(
        minLength: Int = 0,
        maxLength: Int = Int.MAX_VALUE
    ): StringColumn
    
    protected fun int(
        min: Int = Int.MIN_VALUE,
        max: Int = Int.MAX_VALUE
    ): IntColumn
    
    protected fun <T : Enum<T>> enum(enumClass: KClass<T>): EnumColumn<T>
    protected fun boolean(): BooleanColumn
    protected fun duration(): DurationColumn
    protected fun email(): StringColumn
    
    companion object {
        fun <T : TypedTable> fromGherkin(
            table: GherkinTable,
            schemaClass: KClass<T>
        ): T
    }
}
```

### Phase 2: Builder DSL

```kotlin
inline fun <T : TypedTable> typedTable(
    block: TypedTableBuilder<T>.() -> Unit
): T = TypedTableBuilder<T>().apply(block).build()
```

### Phase 3: KSP Integration (Optional)

```kotlin
@GenerateTableSchema
data class User(
    val name: String,
    val age: Int,
    val status: UserStatus,
    val email: String
)
// KSP auto-generates UserTable schema from data class
```

---

## Comparison Matrix

| Feature | Current | Proposed |
|---------|---------|----------|
| **Column access** | `row[0]` (magic index) | `row.name` (typed property) |
| **Type safety** | None (runtime errors) | Compile-time validation |
| **IDE support** | No autocomplete | Full autocomplete |
| **Enum validation** | Manual string check | Automatic |
| **Type conversion** | Manual `.toInt()`, etc. | Automatic |
| **Email validation** | None | Built-in |
| **Duration parsing** | Manual regex | Built-in |
| **Refactoring** | Breaks silently | Catches at compile time |
| **Error messages** | Generic "not an int" | "Expected ACTIVE, INACTIVE, BANNED" |
| **Boilerplate** | None | Define schema once |

---

## Should We Build This?

### ✅ Pros
- Eliminates entire category of bugs (type mismatches, enum typos)
- Better IDE support (autocomplete, refactoring)
- Clearer intent (field names vs magic indices)
- Reusable schemas (DRY principle)
- Fail-fast (compile time vs runtime)

### ❌ Cons
- Requires schema definition (small boilerplate)
- One more concept to learn (builders, schemas)
- Doesn't apply to feature files (still raw strings)
- Complexity for simple 2-3 column tables

### 💡 Middle Ground
- **Make it optional** — raw GherkinTable still works
- **Start small** — predefined schemas for common types (User, Recipe, etc.)
- **KSP integration** — auto-generate from data classes (zero boilerplate)
- **Integration with feature files** — use with steps that accept tables

---

## Example Usage in Tests (Complete)

```kotlin
// 1. Define schema once
class UserTable : TypedTable {
    val username by string(minLength = 3)
    val email by email()
    val role by enum<Role>()
    val active by boolean()
}

enum class Role { ADMIN, USER }

// 2. Use in steps
@BehaveFeature("features/auth.feature")
class AuthSteps : AuthStepsSpec {
    override suspend fun givenUsersExist(table: GherkinTable) {
        val users = UserTable.fromGherkin(table)
        for (row in users.rows) {
            userService.create(
                username = row.username,   // String, validated length
                email = row.email,         // String, validated format
                role = row.role,           // Role enum, validated
                active = row.active        // Boolean, parsed
            )
        }
    }
}

// 3. Or use directly in test (no feature file needed)
class AuthIntegrationTest : FreeSpec({
    test("users can login") {
        val users = userTable {
            row {
                username = "alice"
                email = "alice@example.com"
                role = Role.ADMIN
                active = true
            }
        }
        // users.rows[0].username = "alice"
        // users.rows[0].role = Role.ADMIN
        // All types guaranteed at compile time
    }
})
```

---

## Conclusion

Type-safe table builders would:
1. **Eliminate entire bug classes** (type mismatches, enum typos)
2. **Improve IDE support** (autocomplete, refactoring)
3. **Make intent clear** (field names, not indices)
4. **Enable validation** (formats, ranges, enums)
5. **Keep feature files unchanged** (backward compatible)

**Recommendation:** Start with Phase 1 (core API) and Phase 3 (KSP generation from data classes). Feature file support can come later if there's demand.
