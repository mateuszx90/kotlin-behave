# Type-Safe Tables — Per-Feature Control

Control type-safe table generation at the feature level using the `@BehaveFeature` annotation flag.

## Global Setting + Per-Feature Override

### Global Default (Project-Wide)

```kotlin
// build.gradle.kts
behave {
    typeTableGeneration = false  // ← Default for all features
}
```

### Override Per Feature

```kotlin
// src/test/kotlin/features/UserSteps.kt
@BehaveFeature(
    value = "features/users.feature",
    typeTableGeneration = true  // ← Enable ONLY for this feature
)
class UserSteps : UserStepsSpec {
    override suspend fun givenUsersWith(users: UserTable) {  // ✅ Typed!
        // Implementation
    }
}

// src/test/kotlin/features/LegacySteps.kt
@BehaveFeature(
    value = "features/legacy.feature"
    // typeTableGeneration not set → uses global default (false)
)
class LegacySteps : LegacyStepsSpec {
    override suspend fun givenUsersWith(table: GherkinTable) {  // ❌ Still generic
        // Manual parsing
    }
}
```

---

## Use Cases

### Case 1: Global OFF, Enable Selectively

**Goal:** Start with current behavior, opt-in to type-safe tables per feature

```kotlin
// build.gradle.kts
behave {
    typeTableGeneration = false  // Default: off
}
```

```kotlin
// Gradual migration — enable one feature at a time

@BehaveFeature("features/users.feature", typeTableGeneration = true)
class UserSteps : UserStepsSpec { ... }  // Type-safe

@BehaveFeature("features/recipes.feature", typeTableGeneration = true)
class RecipeSteps : RecipeStepsSpec { ... }  // Type-safe

@BehaveFeature("features/auth.feature")
// No flag → uses global (false)
class AuthSteps : AuthStepsSpec { ... }  // Still manual
```

**Result:** Migrate at your own pace, one feature at a time.

---

### Case 2: Global ON, Disable Selectively

**Goal:** Use type-safe tables everywhere except legacy code

```kotlin
// build.gradle.kts
behave {
    typeTableGeneration = true  // Default: on
}
```

```kotlin
// Most features use typed tables

@BehaveFeature("features/users.feature")
// No flag → uses global (true)
class UserSteps : UserStepsSpec { ... }  // ✅ Type-safe

@BehaveFeature("features/recipes.feature")
// No flag → uses global (true)
class RecipeSteps : RecipeStepsSpec { ... }  // ✅ Type-safe

// Legacy feature — keep old style
@BehaveFeature("features/legacy.feature", typeTableGeneration = false)
class LegacySteps : LegacyStepsSpec { ... }  // ❌ Manual (exception)
```

**Result:** New features are type-safe by default, legacy code isolated.

---

### Case 3: Per-Feature Configuration

**Goal:** Different settings for different features

```kotlin
// build.gradle.kts
behave {
    typeTableGeneration = true  // Default
    typeTableValidateUnknownColumns = true  // Default: strict
}
```

```kotlin
// Most features: type-safe, strict validation
@BehaveFeature("features/users.feature")
class UserSteps : UserStepsSpec { ... }  // ✅ Type-safe, strict

// Some features: type-safe, lenient validation
@BehaveFeature(
    value = "features/reports.feature",
    typeTableValidateUnknownColumns = false  // Allow extra columns for docs
)
class ReportSteps : ReportStepsSpec { ... }  // ✅ Type-safe, lenient

// Legacy feature: no type-safe tables
@BehaveFeature(
    value = "features/legacy.feature",
    typeTableGeneration = false  // Disable for this feature only
)
class LegacySteps : LegacyStepsSpec { ... }  // ❌ Manual
```

---

## Annotation API

```kotlin
@Retention(AnnotationRetention.SOURCE)
@Target(AnnotationTarget.CLASS)
annotation class BehaveFeature(
    val value: String,  // Feature file path
    
    // Type-safe table control
    val typeTableGeneration: Boolean = USE_GLOBAL,  // Override global setting
    
    // Other optional settings
    val tags: String = "",  // "@smoke and not @wip"
    val language: String = "en",  // Gherkin language
    val timeout: Long = 30_000  // Scenario timeout
)

// Sentinel value
const val USE_GLOBAL = Boolean.MAX_VALUE  // Unset → use global default
```

---

## Examples

### Example 1: Quick Migration

Feature by feature, enable type-safe tables:

```kotlin
// Week 1: Enable for high-value feature
@BehaveFeature(
    "features/user-auth.feature",
    typeTableGeneration = true  // ← Start here
)
class AuthSteps : AuthStepsSpec {
    override suspend fun givenUsersExist(users: UserTable) { ... }
}

// Week 2: Enable for another feature
@BehaveFeature(
    "features/recipe-search.feature",
    typeTableGeneration = true
)
class RecipeSteps : RecipeStepsSpec {
    override suspend fun givenRecipesExist(recipes: RecipeTable) { ... }
}

// Remaining features: still manual (no flag)
@BehaveFeature("features/legacy-settings.feature")
class SettingsSteps : SettingsStepsSpec {
    override suspend fun givenConfigWith(table: GherkinTable) {
        // Manual parsing (old style)
    }
}
```

**Progress:**
```
Week 1: 1 feature type-safe, 9 manual
Week 2: 2 features type-safe, 8 manual
Week 3: 5 features type-safe, 5 manual
...
Week 10: All features type-safe, 0 manual
```

### Example 2: Selective Disabling

Global type-safe tables, but some features need lenient validation:

```kotlin
// build.gradle.kts
behave {
    typeTableGeneration = true  // All features are type-safe by default
    typeTableValidateUnknownColumns = true  // Strict by default
}
```

```kotlin
// Most features: strict
@BehaveFeature("features/users.feature")
class UserSteps { ... }  // ✅ Type-safe, strict

// Test data feature: lenient (allows extra columns for documentation)
@BehaveFeature(
    "features/seed-data.feature",
    typeTableValidateUnknownColumns = false  // Override: lenient
)
class SeedDataSteps { ... }  // ✅ Type-safe, lenient (allows extra columns)

// Legacy feature: disable type-safe tables entirely
@BehaveFeature(
    "features/old-api.feature",
    typeTableGeneration = false  # Override: off
)
class LegacyApiSteps { ... }  // ❌ Manual (exception)
```

---

## How KSP Resolves Flags

```
Feature: users.feature
    ↓
KSP processes UserSteps class
    ↓
Check: @BehaveFeature(typeTableGeneration = ?)
    ├─ If explicitly set (true/false) → use that
    ├─ If USE_GLOBAL (unset) → check build.gradle.kts setting
    └─ If no build.gradle setting either → default to false
    ↓
Generate step interface with appropriate parameter type:
    suspend fun givenUsersWith(users: UserTable)  // if enabled
    suspend fun givenUsersWith(table: GherkinTable)  // if disabled
```

---

## Migration Strategy Example

### Start: Everything Manual

```kotlin
// build.gradle.kts (no type-safe flag)
behave { /* default: typeTableGeneration = false */ }

// All features use manual parsing
@BehaveFeature("features/users.feature")
class UserSteps : UserStepsSpec {
    override suspend fun givenUsersWith(table: GherkinTable) {
        for (row in table.rows) {
            val name = row[0]
            val age = row[1].toInt()
        }
    }
}
```

### Phase 1: Enable for Priority Features

```kotlin
// build.gradle.kts (still default off)
behave { typeTableGeneration = false }

// High-priority features: enable type-safe
@BehaveFeature("features/users.feature", typeTableGeneration = true)
class UserSteps : UserStepsSpec {
    override suspend fun givenUsersWith(users: UserTable) {
        for (row in users.rows) {
            userService.create(row.name, row.age, ...)
        }
    }
}

// Other features: still manual
@BehaveFeature("features/legacy.feature")
class LegacySteps : LegacyStepsSpec {
    override suspend fun givenConfigWith(table: GherkinTable) { ... }
}
```

### Phase 2: Switch Global Default

```kotlin
// build.gradle.kts (now default on)
behave { typeTableGeneration = true }

// All new features: type-safe by default
@BehaveFeature("features/recipes.feature")
class RecipeSteps : RecipeStepsSpec { ... }  // ✅ Auto type-safe

// Legacy features: explicitly disable
@BehaveFeature("features/legacy.feature", typeTableGeneration = false)
class LegacySteps : LegacyStepsSpec { ... }  // ❌ Manual (exception)
```

### Phase 3: Full Adoption

```kotlin
// build.gradle.kts
behave { typeTableGeneration = true }

// All features: type-safe (no exceptions)
@BehaveFeature("features/users.feature")
class UserSteps : UserStepsSpec { ... }  // ✅ Type-safe

@BehaveFeature("features/recipes.feature")
class RecipeSteps : RecipeStepsSpec { ... }  // ✅ Type-safe

// No manual parsing anywhere
```

---

## Comparison Matrix

| Setting | Method | Scope | Precedence |
|---------|--------|-------|------------|
| Global | `build.gradle.kts` | All features | Lowest |
| Per-feature | `@BehaveFeature(typeTableGeneration = true)` | Single feature | Highest |
| Global override | Not set (`USE_GLOBAL`) | Falls back to global | Fallback |

**Precedence order:**
1. Per-feature flag (if explicitly set)
2. Global flag (if per-feature not set)
3. Default (false if neither set)

---

## Configuration Combinations

**All features type-safe, strict validation everywhere:**
```kotlin
behave {
    typeTableGeneration = true
    typeTableValidateUnknownColumns = true
}
// All @BehaveFeature annotations use defaults (inherit global)
```

**Mixed modes:**
```kotlin
behave {
    typeTableGeneration = true  // Default: type-safe
}

@BehaveFeature("features/users.feature")
class UserSteps { ... }  // Inherits: type-safe ✅

@BehaveFeature(
    "features/reports.feature",
    typeTableValidateUnknownColumns = false  // Override: lenient
)
class ReportSteps { ... }  // Inherits: type-safe ✅, overrides: lenient

@BehaveFeature(
    "features/legacy.feature",
    typeTableGeneration = false  // Override: disable
)
class LegacySteps { ... }  // Inherits: manual ❌
```

**Conservative migration:**
```kotlin
behave {
    typeTableGeneration = false  // Default: manual
}

@BehaveFeature("features/users.feature", typeTableGeneration = true)
class UserSteps { ... }  // Override: type-safe ✅

@BehaveFeature("features/recipes.feature", typeTableGeneration = true)
class RecipeSteps { ... }  // Override: type-safe ✅

@BehaveFeature("features/legacy.feature")
class LegacySteps { ... }  // Inherits: manual ❌
```

---

## Summary

**Per-feature control via `@BehaveFeature` flag enables:**

✅ **Gradual migration** — Enable one feature at a time
✅ **Selective disabling** — Override global settings per feature
✅ **Legacy coexistence** — Keep manual parsing for old code
✅ **Flexible validation** — Different strictness per feature
✅ **No all-or-nothing** — Mixed typed and untyped in same project

**Usage:**
```kotlin
@BehaveFeature("features/users.feature", typeTableGeneration = true)
class UserSteps : UserStepsSpec { ... }
```

**Without flag:**
```kotlin
@BehaveFeature("features/users.feature")
class UserSteps : UserStepsSpec { ... }  // Uses global setting
```

Perfect for teams that need flexibility! 🎯
