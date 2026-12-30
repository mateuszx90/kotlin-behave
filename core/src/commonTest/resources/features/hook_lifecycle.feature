Feature: Hook lifecycle and execution order

  Scenario: Before hook runs before scenario
    Given a before hook counter at 0
    When I increment the counter
    Then the before hook ran

  Scenario: After hook runs after scenario
    Given an after hook counter at 0
    When I execute a step
    Then the after hook ran

  Scenario: Multiple before hooks run in order
    Given multiple before hooks registered
    When I execute a step
    Then all before hooks ran in order

  Scenario: After hooks run in reverse order
    Given multiple after hooks registered
    When I execute a step
    Then after hooks ran in reverse order

  @setup
  Scenario: BeforeAll hook runs once before all scenarios
    Given a beforeAll hook counter
    When I execute a step
    Then the beforeAll hook ran once

  @cleanup
  Scenario: AfterAll hook runs once after all scenarios
    Given an afterAll hook counter
    When I execute a step
    Then the afterAll hook will run once
