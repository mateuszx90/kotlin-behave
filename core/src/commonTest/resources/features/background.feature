Feature: Background steps execution

  Background:
    Given a fresh counter starting at 0
    And the increment step size is 1

  Scenario: Background runs before each scenario
    When I increment the counter
    Then the counter value should be 1

  Scenario: Background resets for each scenario
    When I increment the counter
    When I increment the counter
    Then the counter value should be 2

  Scenario: Background with multiple steps
    When I increment the counter
    When I increment the counter
    When I increment the counter
    Then the counter value should be 3

  Scenario: Background context is fresh per scenario
    Given I set the counter to 10
    When I increment the counter
    Then the counter value should be 11
