Feature: FreeSpec integration with Gherkin

  Scenario: Generate test tree from feature
    Given a feature file with 2 scenarios
    When I call gherkin() in FreeSpec
    Then a test tree is generated
    And the Feature container exists
    And Scenario children exist

  Scenario: Feature name becomes container name
    Given a feature named "User Login"
    When I call gherkin()
    Then the test tree has "Feature: User Login" container

  Scenario: Each scenario becomes a test
    Given a feature with 3 scenarios
    When I call gherkin()
    Then each scenario becomes a leaf test

  Scenario: Per-scenario runner receives fresh context
    Given multiple scenarios
    When I call gherkin with per-scenario runner
    Then each scenario gets a fresh context instance
    And contexts are not shared between scenarios

  Scenario: Hooks run in correct context
    Given Before and After hooks
    When scenarios execute with per-scenario runner
    Then Before hook runs before the scenario
    And the context is isolated per scenario
    And After hook runs after the scenario

  Scenario: Test failure includes step information
    Given a scenario with failing step
    When the scenario is executed
    Then the test failure message includes step text
    And the failure is attributed to the step

  Scenario: Pending step is reported
    Given a scenario with pending step
    When executed
    Then the test is marked as skipped
    And "[PENDING]" is printed
