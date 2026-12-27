Feature: Step definition matching and parameter extraction

  Scenario: Match step with exact literal text
    Given a step definition "the user is logged in"
    When a scenario step "the user is logged in" is executed
    Then the step matches exactly
    And no parameters are extracted

  Scenario: Match step with single parameter
    Given a step definition "I have {int} items"
    When a scenario step "I have 42 items" is executed
    Then the step matches
    And the parameter 42 is extracted

  Scenario: Match step with multiple parameters
    Given a step definition "I add {int} to {int}"
    When a scenario step "I add 5 to 3" is executed
    Then the step matches
    And both parameters are extracted

  Scenario: Match step with string parameter
    Given a step definition "I enter the text \"{string}\""
    When a scenario step "I enter the text \"hello world\"" is executed
    Then the step matches
    And "hello world" is extracted

  Scenario: Case-insensitive step keyword matching
    Given step definitions for Given/When/Then
    When "Given", "given", "GIVEN" are used
    Then all match the same definition
    And keywords resolve to canonical form

  Scenario: No match for undefined step
    Given no step definition for "this step does not exist"
    When the scenario step is executed
    Then MissingStepException is raised
    And the step text is included in error

  Scenario: Parameter escaping in string values
    Given a step with escaped quotes "\\"text\\""
    When I process the step
    Then quotes are properly unescaped
    And the value is correct

  Scenario: Word vs string parameter distinction
    Given "{word}" matches non-space sequences
    When "hello" and "hello-world" are tested
    Then "hello" matches {word}
    And "hello-world" matches {word}
    But "hello world" does not match {word}
