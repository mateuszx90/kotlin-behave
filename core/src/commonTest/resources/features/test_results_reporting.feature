Feature: Test results reporting and status tracking

  Scenario: Successful scenario reports passed status
    Given all steps succeed
    When scenario executes
    Then result.passed = true
    And result.pending = false
    And result.skipped = false

  Scenario: Failed scenario reports error
    Given a step that throws exception
    When scenario executes
    Then result.passed = false
    And result.error is populated
    And result.failedStep contains step text

  Scenario: Pending scenario skips following steps
    Given a pending step in the middle
    When scenario executes
    Then result.pending = true
    And steps after pending don't execute
    And result includes step that was pending

  Scenario: Skipped scenarios report skipped status
    Given tag filter excludes this scenario
    When runner executes feature
    Then scenario result has skipped = true
    And result.passed = false

  Scenario: Feature result aggregates scenarios
    Given feature with 3 scenarios
    When all execute
    Then feature.scenarios.size = 3
    And feature results include all scenario results

  Scenario: Error includes stack trace
    Given a step that fails with exception
    When scenario executes
    Then result.error contains exception message
    And error includes relevant stack trace info

  Scenario: Results include timing information
    Given step that takes 100ms
    When scenario executes
    Then result includes execution duration
    And duration is approximately 100ms

  Scenario: Multiple failures in single feature
    Given feature with 5 scenarios
    And 2 scenarios fail
    And 1 scenario is pending
    When feature executes
    Then feature reports:
      - 2 passed
      - 2 failed
      - 1 pending
    And hasFailures = true

  Scenario: Retry attempts are tracked
    Given @flaky scenario that fails once then passes
    When executed with retries
    Then result includes:
      - Final status: passed
      - Attempt count: 2
      - Evidence of retry

  Scenario: Results preserve scenario order
    Given 5 scenarios
    When all execute
    Then results are in same order as defined
    And scenario 1 result is first
    And scenario 5 result is last
