Feature: Retry logic for flaky scenarios

  @flaky
  Scenario: Flaky scenario gets retried
    Given a flaky scenario counter
    When I fail the first time but succeed on retry
    Then the scenario passes

  @retry
  Scenario: Retry tag also triggers retry logic
    Given a retry counter at 0
    When I fail once then succeed
    Then the scenario passes

  Scenario: Non-flaky scenario does not retry
    Given a scenario without retry
    When a step fails
    Then no retry happens

  @flaky
  Scenario: Flaky scenario succeeds first try
    Given a flaky scenario counter
    When I succeed on first try
    Then the scenario passes
