Feature: Gherkin indentation validation and preservation

  Scenario: Feature with correct indentation
    Given a feature starting at column 0
    When I parse it
    Then indentation is preserved
    And structure is valid

  Scenario: Scenario indented under Feature
    Given a feature:
      """
      Feature: Test
        Scenario: Sub scenario
          Given a step
      """
    When I parse it
    Then feature starts at column 0
    And scenario at column 2
    And step at column 4

  Scenario: Steps at same indentation level
    Given steps:
      """
      Feature: Test
        Scenario: Test
          Given initial state
          When action happens
          Then result verified
      """
    When I parse it
    Then all steps at column 4
    And steps are same level

  Scenario: Data table indentation
    Given feature with table:
      """
      Feature: Table test
        Scenario: Parse table
          Given table with data:
            | name  | age |
            | Alice | 30  |
      """
    When I parse it
    Then step at column 4
    And table rows at column 6

  Scenario: Background indentation same as Scenario
    Given feature:
      """
      Feature: Test
        Background:
          Given setup step
        Scenario: Test
          When action
      """
    When I parse it
    Then background at column 2
    And scenario at column 2

  Scenario: Reject mixed indentation
    Given feature with inconsistent indentation:
      """
      Feature: Test
        Scenario: Mixed
          Given step A
            When step B
          Then step C
      """
    When I parse it
    Then parsing fails
    And error mentions "indentation"

  Scenario: Preserve exact whitespace in step text
    Given step text "  Given   multiple   spaces  "
    When I parse it
    Then whitespace inside step preserved
    But leading indentation extracted

  Scenario: Doc string indentation preserved
    Given doc string:
      """
      Given a document:
        \"\"\"
          Line 1
            Line 2
          Line 3
        \"\"\"
      """
    When I parse it
    Then relative indentation preserved
    And content unchanged

  Scenario: Empty lines don't break structure
    Given feature:
      """
      Feature: Test

        Scenario: After blank

          Given step after blank line
      """
    When I parse it
    Then scenario recognized
    And step recognized

  Scenario: Indentation error recovery
    Given feature with wrong indentation
    When I try to parse
    Then parsing fails gracefully
    And error indicates location

  Scenario: Tab equivalence to spaces
    Given steps indented with tabs
    And equivalent steps indented with spaces
    When I parse both
    Then both parse correctly
    And equivalent indentation levels

  Scenario: Reject indentation less than parent
    Given scenario:
      """
      Feature: Test
        Scenario: Sub
        Given step at wrong level
      """
    When I parse it
    Then parsing fails
    And error at step line

  Scenario: Outline indentation with Examples
    Given outline:
      """
      Feature: Test
        Scenario Outline: Parameterized
          Given value <v>
          Examples:
            | v |
            | 1 |
      """
    When I parse it
    Then scenario outline at column 2
    And examples at column 2
    And table at column 4

  Scenario: Multiple levels of nesting indentation
    Given complex feature:
      """
      Feature: Root
        Background:
          Given setup
        Scenario: First
          Given step 1
          When step 2
          Then step 3
        Scenario: Second
          Given different step
      """
    When I parse it
    Then background at level 1
    And both scenarios at level 1
    And steps at level 2

  Scenario: Indentation with special characters preserved
    Given step with tabs and spaces: "  \t  Given mixed  \t  content"
    When I preserve original formatting
    Then exact bytes preserved
    And no normalization applied

  Scenario: Line continuation indentation
    Given multiline step text
    When properly indented continuation
    Then recognized as single step
    And formatting preserved

  Scenario: Comment indentation validation
    Given comments at various levels:
      """
      Feature: Test  # comment at level 0
        Scenario: Test  # comment at level 1
          Given step  # comment at level 2
      """
    When I parse
    Then comments preserved with indentation
    And don't affect structure
