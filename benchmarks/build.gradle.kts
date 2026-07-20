plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.jmh)
}

dependencies {
    implementation(project(":gherkin"))
    implementation(project(":core"))
    implementation(project(":kotest"))

    implementation(libs.kotlin.stdlib)
    implementation(libs.kotlin.reflect)

    jmhImplementation(libs.jmh.core)
    jmhImplementation(libs.jmh.generator.annprocess)
}

jmh {
    includes.add("io.mcol.behave.benchmarks.*")
    fork.set(1)
    warmupIterations.set(3)
    iterations.set(5)
    timeOnIteration.set("1s")
    resultFormat.set("json")
    resultsFile.set(layout.buildDirectory.file("benchmarks-results.json"))
}

tasks.register("benchmarkReport") {
    description = "Run benchmarks and generate a summary report"
    dependsOn("jmh")
    doLast {
        val resultsFile =
            layout.buildDirectory
                .file("benchmarks-results.json")
                .get()
                .asFile
        if (resultsFile.exists()) {
            println("\n📊 Benchmark Results: ${resultsFile.absolutePath}")
            println("Parse with JMH CLI tool or open in JMH visualizer")
        }
    }
}

kotlin {
    jvmToolchain(21)
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}
