Feature: Annotation support and processing

  Scenario: BehaveFeature annotation marks step class
    Given a class with @BehaveFeature("path.feature")
    When KSP processes it
    Then the class is recognized as step definitions

  Scenario: StepsMixin shares step implementations
    Given a mixin interface with default step implementations
    When a steps class implements the mixin
    Then the implementations are inherited
    And can be overridden locally

  Scenario: DivergentStep marks intentional differences
    Given two step classes with same step text but @DivergentStep
    When compilation happens
    Then no "duplicate step" error occurs
    And both implementations coexist

  Scenario: Api annotation marks public declarations
    Given declarations marked with @Api
    When explicit-API mode is on
    Then they are treated as public

  Scenario: StepsMixin validation
    Given a mixin with abstract method without default
    When a steps class implements it
    Then the method must be implemented
    Or compile error is raised

  Scenario: Multiple mixins can be combined
    Given two different mixins with non-overlapping methods
    When a steps class implements both
    Then all methods from both mixins are available

  Scenario: Annotation target validation
    Given @BehaveFeature on non-class declaration
    When processed
    Then appropriate error is raised
    And helpful message is shown
