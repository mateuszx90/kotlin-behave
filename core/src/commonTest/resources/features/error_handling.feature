#noinspection CucumberUndefinedStep
Feature: Error handling and step failures

  Scenario: Missing step definition stops scenario
    Given a valid step
    When a step is not defined
    Then this step should not run

  Scenario: Step assertion failure stops scenario
    Given a valid step
    When a step fails with assertion error
    Then this step should not run

  Scenario: Step exception is caught and reported
    Given a valid step
    When a step throws an exception
    Then this step should not run

  Scenario: Multiple scenarios continue despite failure in previous
    Given a valid step
    Then the value equals 42

  Scenario: Step with different step keyword works
    And I can use and keyword
    Then it should work
