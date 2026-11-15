plugins {
    java
    id("xyz.jpenilla.run-paper") version "3.1.0"
}

group = "io.github.abdullahwajahat"
version = "0.1.0-SNAPSHOT"

// Lowest version the plugin supports. Servers accept plugins whose api-version is the
// same as or older than their own, so building against an old API makes one jar that
// runs on every Paper from 1.20.6 up to the newest 26.x. (api-version 26.3 was refused
// with "Unsupported API version" by older servers.)
val apiVersion = "1.20"
val paperApi = "1.20.6-R0.1-SNAPSHOT"
// Version used by `gradle runServer` for local testing.
val testServerVersion = "1.20.6"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:$paperApi")

    // Tests build EditorConfig/FileAccess directly, which need the API classes on the classpath.
    testImplementation("io.papermc.paper:paper-api:$paperApi")
    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks {
    compileJava {
        options.encoding = "UTF-8"
        // Java 21 bytecode loads on servers running Java 21 or newer (Paper 1.20.6+ needs 21 anyway).
        options.release = 21
    }

    compileTestJava {
        options.encoding = "UTF-8"
    }

    test {
        useJUnitPlatform()
    }

    processResources {
        val props = mapOf("version" to project.version, "apiVersion" to apiVersion)
        inputs.properties(props)
        filesMatching("plugin.yml") {
            expand(props)
        }
    }

    // Local test server: `gradle runServer` (needs Java 25 and Gradle on your PC).
    runServer {
        minecraftVersion(testServerVersion)
    }
}
