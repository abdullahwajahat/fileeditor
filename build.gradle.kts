plugins {
    java
    id("xyz.jpenilla.run-paper") version "3.1.0"
}

group = "io.github.abdullahwajahat"
version = "0.3.0-SNAPSHOT"

// Same Paper release as the AntiCheat plugin. Servers older than this refuse the jar
// with "Unsupported API version 26.3".
val apiVersion = "26.3"
val paperApi = "26.3.build.249-stable"
// Version used by `gradle runServer` for local testing.
val testServerVersion = "26.3"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:$paperApi")
    // Part of every Paper server; /console uses it to show what the console prints.
    compileOnly("org.apache.logging.log4j:log4j-core:2.26.0")

    // Tests build EditorConfig/FileAccess directly, which need the API classes on the classpath.
    testImplementation("io.papermc.paper:paper-api:$paperApi")
    testImplementation("org.apache.logging.log4j:log4j-core:2.26.0")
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
        options.release = 25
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
