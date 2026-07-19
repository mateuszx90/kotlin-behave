Feature: Gherkin parsing and model construction

  Scenario: Parse minimal feature
    Given a feature file with name "Test Feature"
    When I parse it
    Then the feature name is "Test Feature"
    And the scenarios list is empty or populated

  Scenario: Parse scenarios with steps
    Given a feature with scenario containing Given/When/Then steps
    When I parse it
    Then scenario is parsed correctly
    And all steps are captured

  Scenario: Preserve step text exactly
    Given a step with special characters and spacing
    When I parse the feature
    Then the step text is preserved exactly
    And no normalization removes important text

  Scenario: Parse inline data tables
    Given a step with a data table
    When I parse it
    Then the table is attached to the step
    And column headers are extracted
    And row values are preserved

  Scenario: Parse doc strings
    Given a step with triple-quote doc string
    When I parse it
    Then the doc string is preserved
    And indentation is handled correctly

  Scenario: Extract tags from scenarios
    Given a scenario with tags @tag1 @tag2
    When I parse it
    Then tags are extracted as a set
    And tag order doesn't matter for matching

  Scenario: Feature-level tags apply to scenarios
    Given a feature with @feature-tag and scenario with @scenario-tag
    When I parse it
    Then scenario sees both tags
    And feature tags are accessible

  Scenario: Gherkin keywords are recognized
    Given steps with all keywords: Given, When, Then, And, But
    When I parse
    Then all keywords are recognized
    And steps are properly ordered
