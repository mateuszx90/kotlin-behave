Feature: Advanced Scenario Outline features and edge cases

  Scenario Outline: Substitute variables in step text
    Given an outline variable <input>
    When I process "<input>"
    Then output is <expected>

    Examples:
      | input | expected |
      | test  | TEST     |
      | demo  | DEMO     |

  Scenario Outline: Multiple tables in same outline
    Given a first table with <a>
    And a second table with <b>
    When I combine them
    Then result includes <combined>

    Examples: First set
      | a | b | combined |
      | 1 | 2 | 3        |
      | 5 | 5 | 10       |

    Examples: Second set
      | a | b | combined |
      | 0 | 1 | 1        |

  Scenario Outline: Variables in data table headers
    Given table for <user>:
      | property | value   |
      | name     | <name>  |
      | email    | <email> |
    When I process the table
    Then user <user> has email <email>

    Examples:
      | user  | name  | email         |
      | alice | Alice | alice@test.io |
      | bob   | Bob   | bob@test.io   |

  Scenario Outline: Numeric type conversion in outline
    Given numbers <int_val> and <float_val>
    When I add them
    Then sum is <sum>

    Examples:
      | int_val | float_val | sum   |
      | 10      | 5.5       | 15.5  |
      | -5      | 2.5       | -2.5  |
      | 0       | 0.0       | 0.0   |

  Scenario Outline: Empty cells in outline
    Given value "<value>"
    When I process it
    Then result is <result>

    Examples:
      | value | result |
      | test  | ok     |
      |       | empty  |
      | null  | null   |

  Scenario Outline: Special characters in outline values
    Given text with characters "<text>"
    When I encode it
    Then encoded result is correct

    Examples:
      | text           |
      | hello@world    |
      | test(1) + 2    |
      | "quoted"       |
      | path/to/file   |
      | table→data     |

  Scenario Outline: Outline with single example
    Given value {int}
    When I double it
    Then result is {int}

    Examples:
      | int |
      | 5   |

  Scenario Outline: Large number of examples
    Given example <id>
    When executed
    Then scenario <id> runs

    Examples:
      | id |
      | 1  |
      | 2  |
      | 3  |
      | 4  |
      | 5  |
      | 6  |
      | 7  |
      | 8  |
      | 9  |
      | 10 |
