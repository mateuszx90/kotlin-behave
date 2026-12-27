Feature: Parameter type conversion and validation

  Scenario: Integer type parameter parsing
    Given the number {int}
      | number |
      | 42     |
    Then the number is an integer

  Scenario: Negative integer parsing
    Given the number {int}
      | number |
      | -100   |
    Then the number is negative

  Scenario: Boolean type parameter parsing
    Given the flag is {boolean}
      | flag  |
      | true  |
      | false |
    Then the boolean is parsed correctly

  Scenario: String with spaces
    Given the text "{string}"
      | text           |
      | hello world    |
      | with spaces    |
    Then the string contains spaces

  Scenario: Word parameter (no spaces)
    Given the word {word}
      | word       |
      | hello      |
      | world      |
    Then the word is valid

  Scenario: Float type parsing
    Given the decimal {float}
      | decimal |
      | 3.14    |
      | 0.5     |
    Then the decimal is parsed as float

  Scenario: Long type parsing
    Given the large number {long}
      | number           |
      | 9999999999999999 |
    Then the number is a long

  Scenario: Empty string handling
    Given an empty string "{string}"
      | empty |
      |       |
    Then the string is empty
