Feature: Step execution timeouts and timeout handling

  Scenario: Step completes within timeout
    Given a step timeout of 5000ms
    When a step completes in 100ms
    Then the step succeeds

  Scenario: Step exceeds timeout
    Given a step timeout of 100ms
    When a step takes 500ms
    Then timeout exception is raised
    And execution stops

  Scenario: Timeout applies to all steps
    Given step timeout 200ms set for feature
    When I have multiple steps
    Then each step has 200ms budget
    And any step exceeding 200ms fails

  Scenario: Zero timeout disables timeout
    Given step timeout 0ms (disabled)
    When a step takes any duration
    Then it completes without timeout

  Scenario: Timeout per scenario
    Given scenarios with different timeouts
    When scenario A has 100ms timeout
    And scenario B has 5000ms timeout
    Then scenario A uses 100ms
    And scenario B uses 5000ms

  Scenario: Long-running step fails with timeout
    Given a step that sleeps 1000ms
    And timeout of 100ms
    When the step executes
    Then TimeoutException is thrown
    And error message includes timeout info

  Scenario: Timeout includes hook execution
    Given Before hook that takes 500ms
    And step timeout 300ms
    When scenario runs
    Then timeout includes hook time
    And execution stops if exceeded

  Scenario: Multiple sequential steps respect timeout
    Given 3 steps each taking 50ms
    And total timeout 200ms
    When all steps execute
    Then first two steps succeed
    And third step times out if total exceeds 200ms

  Scenario: Timeout does not prevent error message
    Given a step that times out
    When timeout occurs
    Then error message includes:
      - Original step text
      - Timeout duration
      - Actual execution time
