Feature: Comprehensive tag filtering and selection

  @smoke
  Scenario: Run only @smoke tagged scenarios
    Given scenarios with @smoke and @regression tags
    When I run with tag filter "@smoke"
    Then only @smoke scenarios run
    And @regression scenarios are skipped

  @regression
  Scenario: Exclude @wip scenarios
    Given scenarios with @wip and @regression tags
    When I run with tag filter "not @wip"
    Then @regression scenarios run
    And @wip scenarios are skipped

  @smoke @critical
  Scenario: Complex tag expression - AND
    Given scenarios with various tag combinations
    When I run with filter "@smoke and @critical"
    Then only scenarios with BOTH tags run

  @smoke @unit
  Scenario: Complex tag expression - OR
    Given scenarios with @smoke, @unit, @integration tags
    When I run with filter "@smoke or @unit"
    Then @smoke and @unit scenarios run
    But @integration scenarios are skipped

  @critical
  Scenario: Negation with parentheses
    Given mixed tagged scenarios
    When I run with filter "not (@wip or @skip)"
    Then only non-wip, non-skip scenarios run

  @smoke @fast
  Scenario: Multiple scenario tags are conjunctive
    Given a scenario with both @smoke and @fast tags
    When I filter by "@smoke"
    Then this scenario runs
    And filtering by "@fast" also runs this scenario
    And filtering by "@slow" skips this scenario

  @tag-with-dash
  Scenario: Support tags with special characters
    Given scenarios with tags @tag-with-dash @tag_with_underscore
    When I run with filter "@tag-with-dash"
    Then the scenario runs

  Scenario: Scenarios without tags match general filter
    Given a scenario with no tags
    And other scenarios with @wip tag
    When I run with filter "not @wip"
    Then the untagged scenario runs

  @feature-tag
  Scenario: Feature tags apply to all scenarios
    Given feature with @feature-tag
    And scenario with @scenario-tag
    When I run with filter "@feature-tag"
    Then this scenario runs
    And scenario sees both feature and scenario tags

  Scenario: Empty tag filter runs all scenarios
    Given scenarios with various tags
    When I run with empty tag filter
    Then all scenarios run including @wip
