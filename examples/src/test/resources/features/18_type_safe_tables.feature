# Example 18: Type-safe Gherkin tables
# Demonstrates: TypedTable for strongly-typed table parsing with validation

Feature: Type-safe data tables with validation

  Scenario: Register users with validation
    Given the following registered users:
      | name  | age | email              | role  |
      | Alice | 30  | alice@example.com  | ADMIN |
      | Bob   | 25  | bob@example.com    | USER  |
      | Carol | 35  | carol@example.com  | GUEST |
    Then 3 users are registered with correct types
    And Alice is an ADMIN
    And Bob is age 25

  Scenario: Parse recipes with duration and integers
    Given the following recipes:
      | name        | prepTime | servings |
      | Pasta       | 30m      | 4        |
      | Stir Fry    | 20m      | 2        |
      | Beef Stew   | 2h       | 6        |
    Then recipe "Pasta" takes 30 minutes to prepare
    And recipe "Stir Fry" serves 2 people

  Scenario: Validate date and time columns
    Given the following events:
      | name          | date       | time     | location |
      | Team Meeting  | 2026-07-21 | 14:30:00 | Room A   |
      | Lunch Break   | 2026-07-21 | 12:00:00 | Cafeteria|
    Then event "Team Meeting" is scheduled for 2026-07-21 at 14:30:00
