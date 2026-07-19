Feature: Gradle plugin behavior and tasks

  Scenario: Plugin applies successfully
    Given a build.gradle with KotlinBehavePlugin
    When the build is configured
    Then the plugin applies without errors

  Scenario: Feature registry task is created
    Given the plugin is applied
    When I list Gradle tasks
    Then a generateTestFeatures task exists

  Scenario: Feature discovery finds feature files
    Given feature files in src/test/resources/features/
    When the plugin scans
    Then all feature files are discovered
    And feature count is accurate

  Scenario: Generate feature registry
    Given multiple feature files
    When generateTestFeatures task runs
    Then a GeneratedFeatures.kt file is created
    And it contains all feature paths

  Scenario: Feature registry installation
    Given a generated GeneratedFeatures class
    When install() is called
    Then features are registered in FeatureRegistry
    And they're accessible at runtime

  Scenario: Supports project configuration
    Given plugin extension configured
    When I set feature directory
    Then custom directory is used
    And default features are skipped

  Scenario: Works with KMP projects
    Given a Kotlin Multiplatform project
    When the plugin is applied
    Then it works for multiple targets
    And feature files work across platforms

  Scenario: Integrates with test tasks
    Given the plugin configured
    When test task runs
    Then BDD tests execute
    And feature scenarios are included
