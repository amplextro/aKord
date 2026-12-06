// A project that uses aKord the way users do: through the Gradle plugin, with a library module (grammars) and an app module (app).
// It uses the artifacts published to ../build/test-repo, so publish them first:
//
//     ./gradlew publishToTestRepo && ./gradlew -p sample build
//
// -Pakord.kotlinVersion=2.2.0 (on the second command) uses another supported Kotlin version. The default is the primary version
// (the last of akord.kotlinVersions in ../gradle.properties)
pluginManagement {
    val rootProperties = java.util.Properties().apply { file("../gradle.properties").inputStream().use(::load) }
    val kotlinVersion = gradle.startParameter.projectProperties["akord.kotlinVersion"]
        ?: rootProperties.getProperty("akord.kotlinVersions").split(",").last().trim()

    repositories {
        // aKord itself comes only from the local repository. Once a version is released, a missing local artifact would
        // otherwise be found on Maven Central or the Plugin Portal, and the sample would pass against the release
        exclusiveContent {
            forRepository { maven(file("../build/test-repo")) }
            filter { includeGroup("io.github.amplextro.akord") }
        }
        mavenCentral()
        gradlePluginPortal()
    }
    plugins {
        kotlin("multiplatform") version kotlinVersion
        id("io.github.amplextro.akord") version rootProperties.getProperty("akord.version")
    }
}

dependencyResolutionManagement {
    repositories {
        exclusiveContent {
            forRepository { maven(file("../build/test-repo")) }
            filter { includeGroup("io.github.amplextro.akord") }
        }
        mavenCentral()
    }
}

rootProject.name = "akord-sample"

include("grammars", "app")
