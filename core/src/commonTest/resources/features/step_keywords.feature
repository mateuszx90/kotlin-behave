Feature: Step keyword variations (And, But, *)

  Scenario: Given-When-Then with And
    Given the starting value is 10
    And I have an increment of 5
    When I apply the increment
    And I double the result
    Then the result should be 30

  Scenario: Using But keyword for negative conditions
    Given I have a number 100
    When I divide by 2
    But I don't divide by 4
    Then the result should be 50

  Scenario: Multiple And steps in sequence
    Given a list with first element
    And a list with second element
    And a list with third element
    When I combine the lists
    Then the combined list has 3 elements

  Scenario: Mixing Given, When, Then with And/But
    Given I have a context value
    And the context is initialized
    When I perform an operation
    And I perform another operation
    But I skip some operations
    Then the result is correct

  Scenario: Bullet (*) keyword resolves to last keyword
    Given a starting point
    * I take a step forward
    * I take another step forward
    When I measure the distance
    Then the distance is correct
