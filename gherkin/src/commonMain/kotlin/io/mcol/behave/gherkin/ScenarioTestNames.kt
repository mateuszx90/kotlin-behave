package io.mcol.behave.gherkin

/**
 * How a scenario is named in the generated test classes, per flavour. The KSP generator writes
 * these names and the IDE plugin filters a Gradle run by them (`--tests`, the Android
 * instrumentation `class` / `tests_regex` arguments), so both sides read them from here.
 */
public object ScenarioTestNames {

    /** JUnit 4 flavour (Android device): every scenario is a child `Description` named `Scenario: <name>`. */
    public const val JUNIT4_PREFIX: String = "Scenario: "

    public fun junit4TestName(scenarioName: String): String = "$JUNIT4_PREFIX$scenarioName"

    /**
     * kotlin.test flavour (Kotlin/Native): a scenario name as a backticked test function name.
     * Only letters, digits, spaces, `_` and `-` are kept — the JVM rejects `.;[]/<>:` in an
     * identifier and Kotlin/Native rejects `,` and more — runs of whitespace collapse, and a
     * clash with an earlier scenario of the same feature gets a numeric suffix.
     */
    public fun kotlinTestMethodName(scenarioName: String, used: MutableSet<String>): String {
        val base = scenarioName
            .replace(Regex("[^A-Za-z0-9 _\\-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifEmpty { "scenario" }
        var candidate = base
        var suffix = 2
        while (!used.add(candidate)) candidate = "$base ${suffix++}"
        return candidate
    }

    /** `test01_openingTheLoginScreen` — index-prefixed camel case of the scenario name, unique per feature. */
    public fun swiftTestName(index: Int, scenarioName: String, used: MutableSet<String>): String {
        val words = scenarioName.split(Regex("[^A-Za-z0-9]+")).filter { it.isNotEmpty() }
        val camel = words.mapIndexed { i, w -> if (i == 0) w.replaceFirstChar { it.lowercase() } else w.replaceFirstChar { it.uppercase() } }
            .joinToString("")
            .ifEmpty { "scenario" }
        val base = "test${(index + 1).toString().padStart(2, '0')}_$camel"
        var candidate = base
        var suffix = 2
        while (!used.add(candidate)) candidate = "${base}_${suffix++}"
        return candidate
    }
}
