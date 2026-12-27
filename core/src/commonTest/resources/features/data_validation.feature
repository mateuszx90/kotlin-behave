Feature: Data validation and conversion edge cases

  Scenario Outline: Parameter conversion with edge values
    Given a parameter value "{string}"
    When I convert to the appropriate type
    Then the conversion succeeds

    Examples:
      | string |
      | 0      |
      | -1     |
      | 999999 |
      | true   |
      | false  |
      | hello  |

  Scenario: Handle null values in data tables
    Given a data table with null cells:
      | name  | value |
      | item1 |       |
      | item2 | 10    |
    When I process the table
    Then null cells are preserved

  Scenario: Type mismatch detection
    Given a step expecting {int} parameter
    When a non-numeric value "abc" is provided
    Then type validation fails appropriately

  Scenario: Empty string vs null distinction
    Given a step parameter that is empty string ""
    Then it is treated as empty, not null
    And it is distinct from omitted value

  Scenario: Unicode and special characters
    Given a parameter with special chars "café@#$%"
    When I process the parameter
    Then special characters are preserved
    And unicode is handled correctly

  Scenario: Large number handling
    Given a large number {long}
      | number             |
      | 9223372036854775807|
    When I convert to Long
    Then the conversion preserves precision
