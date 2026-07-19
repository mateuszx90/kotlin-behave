Feature: Feature file parsing and validation

  Scenario: Parse feature with single scenario
    Given a feature file with one scenario
    When I parse the feature
    Then the feature is successfully parsed
    And the scenario count is 1

  Scenario: Parse feature with multiple scenarios
    Given a feature file with three scenarios
    When I parse the feature
    Then the feature is successfully parsed
    And the scenario count is 3

  Scenario: Parse Scenario Outline with Examples
    Given a feature file with a Scenario Outline
    When I parse the feature
    Then the outline is parsed correctly
    And example rows are extracted

  Scenario: Parse feature with Background
    Given a feature file with Background steps
    When I parse the feature
    Then Background steps are extracted
    And Background steps apply to all scenarios

  Scenario: Parse feature with tags
    Given a feature file with tagged scenarios
    When I parse the feature
    Then scenario tags are captured
    And feature tags are captured

  Scenario: Handle invalid feature file
    Given an invalid feature file
    When I parse the feature
    Then parsing fails with appropriate error

  Scenario: Parse feature with doc strings
    Given a feature file with doc strings
    When I parse the feature
    Then doc strings are preserved
    And doc string content is accurate
