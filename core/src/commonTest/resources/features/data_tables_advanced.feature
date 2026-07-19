Feature: Advanced data table handling and transformations

  Scenario: Simple data table parsing
    Given a data table:
      | header1 | header2 |
      | value1  | value2  |
      | value3  | value4  |
    When I parse the table
    Then table has 2 rows
    And headers are extracted

  Scenario: Data table with multiple types
    Given a data table:
      | name  | age | active | balance |
      | Alice | 30  | true   | 100.50  |
      | Bob   | 25  | false  | 200.00  |
    When I process the table
    Then names are strings
    And ages are converted to int
    And active values are boolean
    And balances are float

  Scenario: Data table with empty cells
    Given a data table:
      | field | value |
      | name  |       |
      | email | test  |
      |       | value |
    When I process
    Then empty cells are preserved
    And null values are distinct from empty

  Scenario: Data table row access by header
    Given a table with headers name and email
    When I access row by column name
    Then I can get value by header name
    And I can get value by header email

  Scenario: Data table transformation to objects
    Given a table:
      | id | product | quantity | price |
      | 1  | Apple   | 5        | 0.50  |
      | 2  | Banana  | 3        | 0.30  |
    When I transform to objects
    Then objects have id, product, quantity, price fields
    And types are correct for each field

  Scenario: Data table with special characters
    Given a table:
      | description   | value       |
      | email         | test@ex.com |
      | path          | /usr/lib    |
      | encoded       | test%20val  |
      | unicode       | café☕      |
    When I process
    Then special characters are preserved
    And unicode is handled correctly

  Scenario: Nested table structure
    Given a complex table:
      | category | items          | count |
      | Fruit    | Apple,Banana   | 2     |
      | Veggie   | Carrot,Spinach | 2     |
    When I parse and split items
    Then items are split correctly
    And count matches split count

  Scenario: Large data table performance
    Given a data table with 100 rows
    And 10 columns
    When I parse it
    Then parsing completes quickly
    And all rows are accessible

  Scenario: Table with calculated values
    Given a table:
      | quantity | unit_price | total   |
      | 5        | 10.00      | 50.00   |
      | 3        | 20.00      | 60.00   |
    When I validate calculations
    Then total = quantity × unit_price
    And all calculations are correct

  Scenario: Data table column ordering
    Given a table with columns in order: a, b, c
    When I access by index
    Then column 0 is a
    And column 1 is b
    And column 2 is c
    And order is preserved
