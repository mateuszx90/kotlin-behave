Feature: Pending step handling

  Scenario: Pending step marks scenario as pending
    Given a valid step
    When a pending step is encountered
    Then the scenario is marked pending

  Scenario: Steps after pending are not executed
    Given a valid step
    When a pending step is encountered
    Then this step should not run

  @wip
  Scenario: WIP scenario with pending
    Given a step that indicates work in progress
    When the implementation is not complete
    Then the scenario is marked pending

  Scenario: Non-pending scenarios after pending scenario run normally
    Given a valid step
    Then the value equals 42
