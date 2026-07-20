# Type-Safe Tables — Setup and Configuration

Type-safe table builders are **optional**. Enable them per-project with a setup flag.

## Quick Start

### 1. Enable in build.gradle.kts

```kotlin
// build.gradle.kts
plugins {
    id("io.mcol.kotlin-behave")
}

ksp {
    arg("behave.typeTableGeneration", "true")  // ← Enable type-safe tables
    arg("behave.typeTableDir", "src/test/kotlin/tables")  // ← Where to generate
    arg("behave.typeTableMappingFile", "tables.yml")  // ← Language mappings (optional)
}
```

### 2. Run KSP

```bash
./gradlew kspTest
```

KSP generates `*Table` classes from your feature files.

### 3. Use in steps

```kotlin
@BehaveFeature("features/users.feature")
class UserSteps : UserStepsSpec {
    override suspend fun givenUsersWith(users: UserTable) {  // ✅ Auto-generated!
        for (row in users.rows) {
            userService.create(row.name, row.age, row.role)
        }
    }
}
```

---

## Quick Control: Per-Feature Flag

Override the global setting for **specific features** using the `@BehaveFeature` annotation:

```kotlin
// Global default (build.gradle.kts)
behave { typeTableGeneration = false }

// Override for specific features
@BehaveFeature("features/users.feature", typeTableGeneration = true)
class UserSteps : UserStepsSpec { ... }  // ✅ Type-safe (overrides global)

@BehaveFeature("features/legacy.feature")
class LegacySteps : LegacyStepsSpec { ... }  // Uses global (false)
```

**See:** [TYPE_SAFE_TABLES_ANNOTATION.md](TYPE_SAFE_TABLES_ANNOTATION.md) for detailed per-feature control strategies.

---

## Configuration

### Gradle DSL (Plugin)

```kotlin
// build.gradle.kts
behave {
    // Enable type-safe table auto-generation
    typeTableGeneration = true
    
    // Where to generate table classes
    typeTableDir = "src/test/kotlin/tables"
    
    // Schema inheritance (optional)
    typeTableBasePackage = "com.example.tables"
    
    // Language mappings file (optional)
    typeTableMappingFile = "src/test/resources/tables.yml"
    
    // Validation strictness
    typeTableValidateUnknownColumns = true  // Fail if table has extra columns
}
```

### KSP Args (Manual)

```kotlin
// build.gradle.kts
ksp {
    arg("behave.typeTableGeneration", "true")
    arg("behave.typeTableDir", "src/test/kotlin/tables")
    arg("behave.typeTableBasePackage", "com.example.tables")
    arg("behave.typeTableMappingFile", "src/test/resources/tables.yml")
    arg("behave.typeTableValidateUnknownColumns", "true")
}
```

---

## Default Behavior

### Without Flag (Default)

```kotlin
// build.gradle.kts — NO typeTableGeneration flag
behave {
    // Defaults to: typeTableGeneration = false
}
```

**Result:**
```kotlin
// KSP generates (current behavior — no change)
interface UserStepsSpec {
    suspend fun givenUsersWith(table: GherkinTable)  // ❌ Generic
}

// You implement (manual parsing)
override suspend fun givenUsersWith(table: GherkinTable) {
    for (row in table.rows) {
        val name = row[0].trim()
        val age = row[1].toInt()
        val role = row[2]
    }
}
```

### With Flag Enabled

```kotlin
// build.gradle.kts
behave {
    typeTableGeneration = true
}
```

**Result:**
```kotlin
// KSP auto-generates from features
class UserTable : TypedTable {
    val name by string()
    val age by int()
    val role by enum<Role>()
}

// KSP generates (type-safe)
interface UserStepsSpec {
    suspend fun givenUsersWith(users: UserTable)  // ✅ Typed!
}

// You implement (type-safe)
override suspend fun givenUsersWith(users: UserTable) {
    for (row in users.rows) {
        userService.create(row.name, row.age, row.role)
    }
}
```

---

## How KSP Auto-Generates Tables

### Step 1: Analyze Feature Files

KSP scans feature files for tables:

```gherkin
Feature: User Management
  Scenario: Create users
    Given users with:
      | name  | age | role  |
      | Alice | 30  | admin |
      | Bob   | 25  | user  |
```

### Step 2: Infer Column Types

```
Column "name" → string (all values are text)
Column "age" → int (values "30", "25" look like integers)
Column "role" → string or enum? (values "admin", "user" could be enum)
```

### Step 3: Generate TypedTable Class

```kotlin
// Generated: src/test/kotlin/tables/UserTable.kt
data class UserTable : TypedTable {
    val name by string()
    val age by int()
    val role by string()  // Conservative: string unless configured as enum
}
```

### Step 4: Link to Steps

KSP updates generated interfaces:

```kotlin
interface UserStepsSpec {
    suspend fun givenUsersWith(users: UserTable)  // ← Generated from feature
}
```

---

## Type Inference

KSP infers types from table data. Conservative by default:

```gherkin
| value   |
| 30      | → int (numeric)
| 3.14    | → double (has decimal)
| true    | → boolean (true/false)
| active  | → string (text)
| 2024-01-15 | → string (could be date, but default to string)
```

### Hints for Type Inference

**Option 1: Column type hints (in Gherkin)**

```gherkin
Feature: User Management
  Scenario: Create users
    Given users with:
      | name:string | age:int(18,150) | role:enum |
      | Alice       | 30              | admin     |
```

KSP parses hints and generates:
```kotlin
class UserTable : TypedTable {
    val name by string()
    val age by int(min = 18, max = 150)
    val role by enum<Role>()  // Hint tells KSP: this is an enum
}
```

**Option 2: Explicit schema (you define)**

```kotlin
// src/test/kotlin/tables/UserTable.kt
class UserTable : TypedTable {
    val name by string()
    val age by int(min = 18, max = 150)
    val role by enum<Role>()  // You decide the type
}
```

**Option 3: Override generated (hybrid)**

```kotlin
// KSP generates first version
// You customize it

// Before (auto-generated, too conservative)
class UserTable : TypedTable {
    val name by string()
    val age by int()
    val role by string()  // ← Wrong! Should be enum
}

// After (you fix it)
class UserTable : TypedTable {
    val name by string()
    val age by int(min = 18, max = 150)  // ← Added validation
    val role by enum<Role>()  // ← Changed from string to enum
}
```

---

## Language Mappings (Optional)

For multi-language support, define column mappings:

```yaml
# src/test/resources/tables.yml
tables:
  UserTable:
    en: [name, age, role]
    pl: [nazwa, wiek, rola]
    fr: [nom, âge, rôle]
  
  RecipeTable:
    en: [name, prepTime, difficulty]
    pl: [nazwa, czasPrzygotowania, trudność]
    fr: [nom, tempsPréparation, difficulté]
```

```kotlin
// build.gradle.kts
behave {
    typeTableGeneration = true
    typeTableMappingFile = "src/test/resources/tables.yml"
}
```

KSP uses the mapping to resolve tables in any language.

---

## Generated Files

When enabled, KSP generates to `typeTableDir`:

```
src/test/kotlin/tables/
  ├── UserTable.kt          # Generated from "users with:" tables
  ├── RecipeTable.kt        # Generated from "recipes with:" tables
  ├── CategoryTable.kt      # Generated from "categories with:" tables
  └── ...
```

Each file contains:

```kotlin
// UserTable.kt (auto-generated)
package com.example.tables

import io.mcol.behave.gherkin.TypedTable

data class UserTable : TypedTable {
    val name by string()
    val age by int()
    val role by enum<Role>()
}

enum class Role { ADMIN, USER, GUEST }
```

---

## Migration Path (Gradual Adoption)

### Phase 1: Disable (Default)

```kotlin
behave {
    // typeTableGeneration = false  (default)
}
```

- KSP generates `GherkinTable` parameters (current)
- Steps do manual parsing

### Phase 2: Enable (Opt-In)

```kotlin
behave {
    typeTableGeneration = true
}
```

- KSP generates `*Table` classes
- KSP generates typed interfaces
- **Gradually convert steps** to use new types

### Phase 3: Full Adoption

- All steps use typed tables
- Remove manual parsing code
- Delete old `GherkinTable` usage

**You can migrate one feature at a time — no all-or-nothing requirement.**

---

## Coexistence: Typed and Untyped

Both can work in the same project:

```kotlin
// src/test/kotlin/old/OldUserSteps.kt (not migrated yet)
@BehaveFeature("features/old-users.feature")
class OldUserSteps : OldUserStepsSpec {
    override suspend fun givenUsersWith(table: GherkinTable) {
        // Manual parsing (old style)
        for (row in table.rows) {
            val name = row[0]
            val age = row[1].toInt()
        }
    }
}

// src/test/kotlin/new/NewRecipeSteps.kt (migrated)
@BehaveFeature("features/recipes.feature")
class NewRecipeSteps : RecipeStepsSpec {
    override suspend fun givenRecipesWith(recipes: RecipeTable) {
        // Type-safe (new style)
        for (row in recipes.rows) {
            val name: String = row.name
            val prepTime: Duration = row.prepTime
        }
    }
}
```

**Result:** Migrate incrementally without breaking existing tests.

---

## Validation Behavior

### Strict Mode (Default)

```kotlin
behave {
    typeTableGeneration = true
    typeTableValidateUnknownColumns = true  // ← Strict
}
```

Feature file must match schema exactly:

```gherkin
# Schema: UserTable [name, age, role]
Given users with:
  | name  | age | role  | email |  # ❌ ERROR: extra "email" column
  | Alice | 30  | admin |       |
```

**KSP fails at compile time** — catch mismatches immediately.

### Lenient Mode

```kotlin
behave {
    typeTableGeneration = true
    typeTableValidateUnknownColumns = false  # Allows extra columns
}
```

Feature file can have extra columns (ignored):

```gherkin
Given users with:
  | name  | age | role  | email |  # ✅ OK — email ignored
  | Alice | 30  | admin | alice@example.com |
```

**Use case:** When feature files have extra data for documentation.

---

## Example: Enable Type-Safe Tables

```kotlin
// build.gradle.kts (before)
plugins {
    id("io.mcol.kotlin-behave")
}

// No type-safe tables (default)
ksp {
    arg("behave.featureDir", "src/test/resources/features")
}
```

```kotlin
// build.gradle.kts (after)
plugins {
    id("io.mcol.kotlin-behave")
}

ksp {
    arg("behave.featureDir", "src/test/resources/features")
    arg("behave.typeTableGeneration", "true")
    arg("behave.typeTableDir", "src/test/kotlin/tables")
}
```

```bash
# KSP generates table classes
./gradlew kspTest

# Tables are ready to use
ls src/test/kotlin/tables/
# UserTable.kt, RecipeTable.kt, ...
```

---

## Disabling Type-Safe Tables

To turn off (revert to GherkinTable):

```kotlin
// build.gradle.kts
behave {
    // Remove or set to false
    // typeTableGeneration = false
}
```

```bash
./gradlew clean kspTest
```

KSP reverts to generating `GherkinTable` parameters. Steps still work.

---

## What Gets Generated vs What You Define

| What | Who | Where |
|-----|-----|-------|
| **Table classes** (`UserTable`, etc.) | KSP auto-generates | `src/test/kotlin/tables/` |
| **Step interfaces** (`UserStepsSpec`) | KSP auto-generates | `build/generated/ksp/.../` |
| **Step implementations** | You write | `src/test/kotlin/.../steps/` |
| **Feature files** | You write | `src/test/resources/features/` |
| **Language mappings** (optional) | You write | `src/test/resources/tables.yml` |
| **Custom validators** (optional) | You write | `src/test/kotlin/tables/` (alongside generated) |

---

## FAQ

**Q: Is type-safe table generation enabled by default?**
A: No. It's opt-in via `typeTableGeneration = true` flag.

**Q: Can I disable it later?**
A: Yes. Remove the flag and rebuild. Steps can revert to `GherkinTable` if needed.

**Q: What if I want custom table classes?**
A: Define them manually (don't use auto-generation). Both approaches work together.

**Q: Can I have typed tables in some features and untyped in others?**
A: Yes. Features without tables use `GherkinTable` regardless of the flag.

**Q: What if auto-generation gets the type wrong?**
A: Edit the generated class or provide type hints in the feature file/config.

**Q: Does this affect multi-language Gherkin?**
A: Yes, positively. Language mappings let one schema support all languages.

**Q: Is there a performance overhead?**
A: No. Type-safe tables have zero runtime overhead (all work happens at parse time).

---

## Next Steps

1. **Enable the flag** in your project
2. **Run KSP** to generate table classes
3. **Convert one step** to use the typed table
4. **Test it** — confirm types work
5. **Migrate incrementally** (one feature at a time)

Type-safe tables are optional, but highly recommended for:
- Projects with 10+ features (complexity pays off)
- Multi-language Gherkin (language mapping is powerful)
- Teams that value type safety (catch errors early)
