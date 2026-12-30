Feature: Test context management and isolation

  Scenario: Each scenario gets fresh context
    Given I initialize context with value 0
    When I increment the value
    Then the value is 1

  Scenario: Context is isolated between scenarios
    Given I initialize context with value 0
    When I check the value
    Then the value is 0
    And previous scenario's changes don't affect this

  Scenario: Context persists within single scenario
    Given I set context.name to "Alice"
    When I set context.age to 30
    And I check context values
    Then name is still "Alice"
    And age is still 30

  Scenario: Multiple context fields
    Given context has fields: id, name, email, status
    When I set all fields
    Then all fields retain their values
    And no cross-contamination occurs

  Scenario: Context state in hooks
    Given a Before hook sets context.initialized = true
    When a step checks context.initialized
    Then it is true
    And After hook can access the same context

  Scenario: Nested context access
    Given context.user has fields name and email
    When I set context.user.name = "Bob"
    Then I can access context.user.name
    And I can access context.user.email

  Scenario: Context modification visibility
    Given context.counter = 0
    When step A increments counter to 1
    And step B increments counter to 2
    Then step C sees context.counter = 2

  Scenario: Background doesn't affect context isolation
    Given Background sets context.setup = true
    When I modify context in Scenario A
    Then Scenario B starts with fresh context
    But context.setup is still true from Background

  Scenario: Multiple scenarios don't share state
    Given 3 scenarios modifying same context field
    When each scenario increments a counter
    Then each scenario has independent counter value
    And final value in last scenario doesn't affect next

  Scenario: Context type safety
    Given context.value typed as Int
    When I set context.value = 42
    Then context.value is Int type
    And I can safely use it in arithmetic
