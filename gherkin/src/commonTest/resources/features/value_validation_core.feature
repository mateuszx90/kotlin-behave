Feature: Gherkin value validation core functionality

  Scenario: Validate enum with matching case
    Given enum "Color" with constants "RED" "GREEN" "BLUE"
    When I validate "RED" as enum
    Then validation succeeds

  Scenario: Validate enum case-insensitive
    Given enum "Color" with constants "RED" "GREEN" "BLUE"
    When I validate "red" as enum
    Then validation succeeds
    And resolved value is "RED"

  Scenario: Validate enum case-insensitive mixed
    Given enum "Size" with constants "SMALL" "MEDIUM" "LARGE"
    When I validate "MeDiUm" as enum
    Then validation succeeds
    And resolved value is "MEDIUM"

  Scenario: Reject invalid enum value
    Given enum "Color" with constants "RED" "GREEN" "BLUE"
    When I validate "YELLOW" as enum
    Then validation fails
    And error contains "not a constant"

  Scenario: Reject empty enum value
    Given enum "Status" with constants "ACTIVE" "INACTIVE"
    When I validate "" as enum
    Then validation fails

  Scenario: Duration parsing valid milliseconds
    Given duration value "500ms"
    When I validate as duration
    Then validation succeeds
    And duration is 500 milliseconds

  Scenario: Duration parsing valid seconds
    Given duration value "2.5s"
    When I validate as duration
    Then validation succeeds
    And duration is 2500 milliseconds

  Scenario: Duration parsing valid hours
    Given duration value "1h"
    When I validate as duration
    Then validation succeeds
    And duration is 3600000 milliseconds

  Scenario: Duration parsing complex format
    Given duration value "1h30m45s"
    When I validate as duration
    Then validation succeeds

  Scenario: Reject invalid duration format
    Given duration value "5xyz"
    When I validate as duration
    Then validation fails
    And error mentions "valid Duration"

  Scenario: Duration accepts decimal seconds
    Given duration value "1.5s"
    When I validate as duration
    Then validation succeeds

  Scenario: Integer range validation in bounds
    Given integer value "42"
    When I validate as Int type
    Then validation succeeds
    And value equals 42

  Scenario: Integer range validation negative
    Given integer value "-100"
    When I validate as Int type
    Then validation succeeds
    And value equals -100

  Scenario: Integer range validation zero
    Given integer value "0"
    When I validate as Int type
    Then validation succeeds
    And value equals 0

  Scenario: Integer range validation overflow
    Given integer value "9999999999999999999"
    When I validate as Int type
    Then validation fails
    And error contains "does not fit in Int"

  Scenario: Long range validation in bounds
    Given long value "9223372036854775807"
    When I validate as Long type
    Then validation succeeds

  Scenario: Long range validation overflow
    Given long value "99999999999999999999"
    When I validate as Long type
    Then validation fails
    And error contains "does not fit in Long"

  Scenario: Numeric range with leading zeros
    Given integer value "0042"
    When I validate as Int type
    Then validation succeeds
    And value equals 42

  Scenario: Numeric range with spaces fails
    Given integer value " 42 "
    When I validate as Int type
    Then validation fails

  Scenario: Enum constant enumeration in error
    Given enum "Priority" with constants "LOW" "MEDIUM" "HIGH"
    When I validate "CRITICAL" as enum
    Then error lists available constants
    And error contains "LOW"
    And error contains "MEDIUM"
    And error contains "HIGH"
