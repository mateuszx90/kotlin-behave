Feature: Scenario Outline with Examples

  Scenario Outline: Add two numbers
    Given I have a calculator
    When I add <a> and <b>
    Then the result should be <sum>

    Examples:
      | a | b | sum |
      | 1 | 2 | 3   |
      | 5 | 3 | 8   |
      | 0 | 0 | 0   |
      | -1 | 1 | 0   |

  Scenario Outline: String length validation
    Given I have a string "<input>"
    When I check the length
    Then the length should be <expected_length>

    Examples:
      | input    | expected_length |
      | hello    | 5               |
      | ""       | 0               |
      | a        | 1               |
      | testing  | 7               |
