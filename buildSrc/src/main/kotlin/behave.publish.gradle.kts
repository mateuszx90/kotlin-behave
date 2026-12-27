plugins {
    `maven-publish`
    signing
}

// The multiplatform plugin registers a publication per target on its own and
// `java-gradle-plugin` registers `pluginMaven` + the marker, but a plain Kotlin/JVM module
// (:ksp — the processor every consumer needs on its KSP classpath) registers nothing, so it
// silently published no artifact at all.
plugins.withId("org.jetbrains.kotlin.jvm") {
    extensions.configure<JavaPluginExtension> { withSourcesJar() }

    afterEvaluate {
        if (publishing.publications.isEmpty()) {
            publishing.publications.create<MavenPublication>("maven") {
                from(components["java"])
            }
        }
    }
}

publishing {
    repositories {
        // Sonatype staging repository (only when publishing a release)
        if (project.hasProperty("build.release")) {
            maven {
                name = "sonatypeStaging"
                url = uri("https://s01.oss.sonatype.org/service/local/staging/deploy/maven2/")
                credentials {
                    username = System.getenv("SONATYPE_USERNAME") ?: ""
                    password = System.getenv("SONATYPE_PASSWORD") ?: ""
                }
            }
        }
        // SNAPSHOT repository for canary/development builds
        maven {
            name = "sonatypeSnapshots"
            url = uri("https://s01.oss.sonatype.org/content/repositories/snapshots/")
            credentials {
                username = System.getenv("SONATYPE_USERNAME") ?: ""
                password = System.getenv("SONATYPE_PASSWORD") ?: ""
            }
        }
    }

    publications.withType<MavenPublication> {
        pom {
            description = "BDD testing framework for Kotlin Multiplatform"
            url = "https://github.com/mateuszx90/kotlin-behave"
            licenses {
                license {
                    name = "Apache License, Version 2.0"
                    url = "https://www.apache.org/licenses/LICENSE-2.0"
                    distribution = "repo"
                }
            }
            developers {
                developer {
                    id = "mateuszx90"
                    name = "Mateusz Maciołek"
                    email = "mateuszx90@gmail.com"
                }
            }
            scm {
                url = "https://github.com/mateuszx90/kotlin-behave"
                connection = "scm:git:git://github.com/mateuszx90/kotlin-behave.git"
                developerConnection = "scm:git:ssh://github.com/mateuszx90/kotlin-behave.git"
            }
        }
    }
}

// GPG signing configuration (only when publishing)
signing {
    // Read from environment variables (set by CI/GitHub Actions) or gradle.properties
    val signingKeyId = System.getenv("SIGNING_KEY_ID") ?: ""
    val signingPassword = System.getenv("SIGNING_PASSWORD") ?: ""
    val signingSecretKeyRingFile = System.getenv("SIGNING_SECRET_KEY_RING_FILE") ?: ""

    // Only require (and perform) signing when a key is configured — releases sign, while local
    // builds like `publishToMavenLocal` publish unsigned instead of failing on a missing key.
    isRequired = signingKeyId.isNotEmpty()
    if (signingKeyId.isNotEmpty()) {
        useInMemoryPgpKeys(signingKeyId, signingSecretKeyRingFile, signingPassword)
    }

    // Sign all publications
    sign(publishing.publications)
}
