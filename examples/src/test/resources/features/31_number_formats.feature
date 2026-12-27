# Example 31: Number formats in outline columns
#
# The runtime {int} / {double} matchers follow Cucumber Expressions: {int} is -?\d+ ; {double}
# (like {float}) also takes a leading plus, a leading-dot fraction and an exponent. An Examples
# column is typed from its values by the SAME rule, so a column is never typed with a placeholder
# its own values cannot match; anything else (NaN, 5d, 0x10) stays a String. A decimal comma
# ("1,5") is not a number here - Cucumber's JS/Ruby ports read it as text too.

Feature: Number formats

  Scenario Outline: a decimal column accepts every Cucumber float spelling
    When I read the amount <amount>
    Then the amount is <expected>

    Examples:
      | amount  | expected |
      | .5      | 0.5      |
      | +1.5    | 1.5      |
      | -2.5E-1 | -0.25    |
      | 1e3     | 1000.0   |

  # "+5" is no Cucumber {int}, so the column is a {double}, not an Int the runtime cannot match.
  Scenario Outline: a signed integer column is a decimal, never an Int
    When I read the signed amount <signed>
    Then the signed amount is <expected>

    Examples:
      | signed | expected |
      | +5     | 5.0      |
      | +7     | 7.0      |

  # Kotlin's toDoubleOrNull() accepts all three; a Cucumber number matcher accepts none.
  Scenario Outline: spellings only Kotlin parses stay text
    When I read the label <label>
    Then the label is "<label>"

    Examples:
      | label    |
      | NaN      |
      | Infinity |
      | 5d       |

  Scenario: a decimal comma is text, not a number
    When I read the note 1,5
    Then the note is "1,5"
