Feature: KSP code generation for step definitions

  Scenario: Generate step interface from feature
    Given a feature file with 5 unique steps
    When KSP processes the feature
    Then a *StepsSpec interface is generated
    And the interface has 5 methods

  Scenario: Method names are derived from step text
    Given a step "I have a shopping cart"
    When KSP generates the interface
    Then a method "iHaveAShoppingCart" is created
    And the method is suspend fun

  Scenario: Step parameters become method parameters
    Given a step "I add {int} items"
    When code is generated
    Then the method receives Params parameter
    And Params contains the extracted value

  Scenario: Step deduplication
    Given two scenarios with identical step text
    When KSP processes both
    Then only one method is generated
    And both scenarios share the implementation

  Scenario: BehaveFeature annotation required
    Given a class without @BehaveFeature annotation
    When KSP processes it
    Then the class is not recognized as steps
    And no interface is generated

  Scenario: Type validation for placeholders
    Given a step with {int} placeholder
    When a value "abc" is used in examples
    Then build-time validation catches the error
    And helpful error message is provided

  Scenario: Generate for multiple features
    Given three feature files with different steps
    When KSP processes all
    Then three *StepsSpec interfaces are generated
    And each is named after its feature

  Scenario: Handle placeholder types
    Given steps with {int}, {boolean}, {string}, {word}, {float}, {long}
    When generated
    Then each parameter type is handled correctly
    And type conversion helpers are available
