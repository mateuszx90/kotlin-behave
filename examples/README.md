# kotlin-behave KSP — Examples

Runnable examples demonstrating every use case of the kotlin-behave KSP processor.
Each example is a `.feature` file + Kotlin step definitions + Kotest test runner.

## Run

```bash
./gradlew :examples:test
```

## Examples

| # | Package | Feature | Use cases |
|---|---------|---------|-----------|
| 1 | `ex01_basic` | Basic steps | Literal steps, `Background`, `Given`/`When`/`Then`/`And`/`But` |
| 2 | `ex02_strings` | String parameters | Quoted `"literal"` auto-detection, indexed `string0`/`string1` |
| 3 | `ex03_numbers` | Number parameters | Auto-detected `Int` and `Double` from inline numbers |
| 4 | `ex04_placeholders` | All parameter types | `{string}`, `{int}`, `{double}`, `{word}` via auto-detection and outlines |
| 5 | `ex05_outline` | Scenario Outline | `<variable>` tokens, `Examples` table, quoted vs unquoted |
| 6 | `ex06_tables` | Data Tables | `\| column \|` tables, auto-generated Row data class |
| 7 | `ex07_placeholder_type` | @BehaveType — placeholder | Single `{token}` → custom type with `parameterType()` |
| 8 | `ex08_multi_outline` | Multi-column outline | 4-column Examples, multiple outlines, quoted/unquoted vars |
| 9 | `ex09_table_mapping` | DataTable full mapping | `@BehaveType` covering all columns, DataTable + inline params, Background with table |
| 10 | `ex10_typed_table` | DataTable + @BehaveType | Typed DataTable rows with composite types |
| 11 | `ex11_cast` | @BehaveCast | Lossy conversion (`Int` receiving decimals) |
| 12 | `ex12_tags` | Tags | `@tag` filtering, boolean expressions (`and`/`or`/`not`) |
| 13 | `ex13_hooks` | Hooks | `Before`/`After` with context and `ScenarioInfo` |
| 14 | `ex14_collisions` | Method names | Similar steps with different names; when two do collide they get suffixes `0`, `1` |
| 15 | `ex15_integration` | Full integration | End-to-end: all features combined |
| 16 | `ex16_recipes_shared` | Shared steps | Steps that come from a `@StepsMixin` in another package |
| 17 | `ex17_checkout_shared` | Shared steps | A second feature using the same mixin |
| 18 | `ex18_shared_mixin` | `@StepsMixin` | Step bodies written once, two mixins in one spec |
| 19 | `ex19_divergent_steps` | `@DivergentStep` | The same step with a different body per feature |
| 20 | `ex20_outline_inference` | Outline types | `Int`, `Double`, `Boolean`, `Long`, `String` from the Examples values |
| 21 | `ex21_doc_strings` | Doc strings | `docString: String` parameter |
| 22 | `ex22_lifecycle_hooks` | Lifecycle hooks | Suite, scenario and step hooks |
| 23 | `ex23_gherkin_keywords` | Gherkin keywords | `Rule`, `Example`, `*` and other keywords |
| 24 | `ex24_outline_substitution` | Outline substitution | Variables in tables and doc strings |
| 25 | `ex25_localized_keywords` | `# language:` | Translated keywords |
| 26 | `ex26_retry` | `@Retry` | Extra attempts for a failing scenario |
| 27 | `ex27_tagged_hooks` | Tagged hooks | Hooks for scenarios with a tag |
| 28 | `ex28_builtin_types` | Built-in `@Type` | Enums and `Duration` without a converter |
| 29 | `ex29_keyvalue_tables` | Key-value tables | A vertical table as one object, `DataTable.diff` |
| 30 | `ex30_step_timeout` | Step timeout | A time limit for each step |
| 31 | `ex31_number_formats` | Number formats | Cucumber's float spellings |
| 32 | `ex32_quoting` | Quoted and bare values | `{string}`, `{word}` and `{}` |
| 33 | `ex33_one_step` | One step at a time | `runStep`, `suggestSignature`, `parseSteps`, `sharedBy`, `@StepIndex` |
