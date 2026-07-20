package io.mcol.behave.benchmarks

import io.mcol.behave.gherkin.GherkinParser
import org.openjdk.jmh.annotations.*
import java.util.concurrent.TimeUnit

@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@State(Scope.Thread)
@Fork(1)
@Warmup(iterations = 3, time = 1, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 1, timeUnit = TimeUnit.SECONDS)
open class GherkinParsingBenchmarks {

    private val smallFeature = """
        Feature: Calculator
          Scenario: Add two numbers
            Given I have 1
            When I add 2
            Then the result is 3
    """.trimIndent()

    private val mediumFeature = """
        Feature: User Management
          Background:
            Given the user database is initialized

          Scenario: Create a new user
            When I create a user with name "Alice"
            Then the user "Alice" exists
            And the user has default settings

          Scenario: Update user profile
            Given a user "Bob" exists
            When I update the name to "Bob Smith"
            Then the name is "Bob Smith"
            And the updated timestamp is recent

          Scenario Outline: User age validation
            Given a user with age <age>
            Then the user is <status>

            Examples:
              | age | status    |
              | 17  | minor     |
              | 18  | adult     |
              | 65  | senior    |
              | 100 | elderly   |

          Scenario: Delete user
            Given a user "Charlie" exists
            When I delete the user
            Then the user is no longer in the database
    """.trimIndent()

    private val largeFeature = """
        Feature: Recipe Management System
          Background:
            Given the recipe database is initialized
            And the ingredient catalog is loaded

          @smoke
          Scenario: Browse all recipes
            When I request all recipes
            Then I receive a list of recipes
            And each recipe has a name, description, and ingredients
            And the list is sorted by popularity

          @wip
          Scenario Outline: Filter recipes by cuisine
            Given <cuisine_count> recipes of <cuisine> cuisine exist
            When I filter by <cuisine>
            Then I receive <expected_count> recipes
            And all recipes are of <cuisine> cuisine

            Examples:
              | cuisine    | cuisine_count | expected_count |
              | Italian    | 10            | 10             |
              | Thai       | 8             | 8              |
              | Indian     | 12            | 12             |
              | Mexican    | 5             | 5              |

          Scenario: Create new recipe with steps
            Given I am logged in as "chef"
            When I create a recipe named "Pasta Carbonara"
            And I set the preparation time to "20 minutes"
            And I set the cooking time to "15 minutes"
            And I add ingredient "Spaghetti" with amount "400g"
            And I add ingredient "Eggs" with amount "4"
            And I add ingredient "Bacon" with amount "200g"
            And I add ingredient "Parmesan" with amount "100g"
            And I add step "Cook spaghetti according to package instructions"
            And I add step "Fry bacon until crispy, then chop"
            And I add step "Beat eggs and mix with grated Parmesan"
            And I add step "Combine hot pasta with bacon"
            And I add step "Remove from heat and mix in egg mixture"
            And I add step "Season with black pepper and serve immediately"
            Then the recipe is saved successfully
            And the recipe has 6 steps
            And the total cooking time is 35 minutes

          Scenario: Rate a recipe
            Given the recipe "Pasta Carbonara" exists
            And I have not rated this recipe before
            When I rate the recipe with 5 stars
            And I add comment "Delicious and simple!"
            Then the recipe has average rating of 5.0
            And the comment is visible

          Scenario: Share recipe
            Given the recipe "Pasta Carbonara" exists
            And I am logged in
            When I share the recipe with user "alice@example.com"
            Then "alice@example.com" receives a notification
            And the recipe appears in their shared recipes

          @slow
          Scenario Outline: Search recipes
            Given <recipe_count> recipes exist in the database
            When I search for "<query>"
            Then I receive <expected_results> results
            And each result matches the query
            And results are sorted by relevance

            Examples:
              | recipe_count | query      | expected_results |
              | 100          | pasta      | 15               |
              | 100          | vegetarian | 25               |
              | 100          | quick      | 40               |
              | 100          | dessert    | 20               |
    """.trimIndent()

    private val parser = GherkinParser()

    @Benchmark
    fun parseSmallFeature() {
        parser.parse("small.feature", smallFeature)
    }

    @Benchmark
    fun parseMediumFeature() {
        parser.parse("medium.feature", mediumFeature)
    }

    @Benchmark
    fun parseLargeFeature() {
        parser.parse("large.feature", largeFeature)
    }

    @Benchmark
    fun parseSmallFeatureMultipleTimes() {
        repeat(10) {
            parser.parse("small.feature", smallFeature)
        }
    }
}
