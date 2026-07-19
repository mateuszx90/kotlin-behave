Feature: Gherkin table core functionality and API

  Scenario: Create table with headers
    Given headers "name" "age" "email"
    When I create a simple table
    Then table headers exist
    And headers count is 3

  Scenario: Table with single row data
    Given table headers "id" "status"
    And a single row "1" "active"
    When I build the table
    Then row 0 column 0 equals "1"
    And row 0 column 1 equals "active"

  Scenario: Table with multiple rows
    Given table headers "first" "last"
    And row 0 with "Alice" "Smith"
    And row 1 with "Bob" "Jones"
    When I build the table
    Then row count is 2
    And row 0 column 0 equals "Alice"
    And row 1 column 0 equals "Bob"

  Scenario: Access table cells by index
    Given a table with 3 rows and 2 columns
    When I access row 1
    Then row has 2 cells
    And first cell exists
    And last cell exists

  Scenario: Iterate table rows
    Given a table with 5 rows
    When I iterate all rows
    Then iteration completes
    And all rows accessible

  Scenario: Empty table creation
    Given only headers "x" "y" "z"
    When I create table with no rows
    Then header count is 3
    And row count is 0

  Scenario: Preserve empty string cells
    Given table row with "" "value" ""
    When I store in table
    Then empty strings preserved
    And null distinct from empty

  Scenario: Preserve whitespace in cells
    Given cell value "  spaced  "
    When stored in table
    Then whitespace intact

  Scenario: Special characters preserved
    Given cell "@example.com"
    And cell "/usr/bin"
    And cell "test&value"
    When stored in table
    Then characters unchanged

  Scenario: Unicode in table cells
    Given cell "café"
    And cell "日本語"
    And cell "Ñoño"
    When stored in table
    Then unicode preserved

  Scenario: Large table performance
    Given table with 100 rows and 10 columns
    When I populate and iterate
    Then all cells accessible
    And iteration fast

  Scenario: Row as list access
    Given table row ["Alice", "30", "NYC"]
    When I get as list
    Then list size is 3
    And list[0] equals "Alice"

  Scenario: Numeric strings preserved
    Given cell "123" (as string)
    And cell "0042" (leading zeros)
    And cell "3.14" (decimal)
    When stored in table
    Then no type conversion
    And leading zeros intact

  Scenario: Table with mixed content types
    Given row ["text", "123", "3.14", "true", ""]
    When I store in table
    Then all as strings
    And types not inferred

  Scenario: Empty table is valid
    Given headers only (no rows)
    When I validate table
    Then table is valid
    And can be used

  Scenario: Cell access boundaries
    Given table with 2 rows and 3 columns
    When I access valid cells
    Then row 0 accessible
    And row 1 accessible
    And row 2 not accessible
    And column 2 accessible
    And column 3 not accessible

  Scenario: Duplicate headers allowed
    Given headers "value" "value" "value"
    When I create table
    Then headers stored as-is
    And duplicates not deduplicated
