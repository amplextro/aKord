pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

rootProject.name = "akord"

// The published name (artifactId) comes from the project name, so prefix it with akord-.
// That way the jar file name alone tells what it is. Directory names stay short
for (name in listOf("compiler-plugin", "gradle-plugin")) {
    include("akord-$name")
    project(":akord-$name").projectDir = file(name)
}

// runtime is a separate build that uses the oldest supported Kotlin (see runtime/settings.gradle.kts).
// Its root project is named akord-runtime, so dependencies on io.github.amplextro.akord:akord-runtime resolve to it.
// The build gets the same name, so its tasks are :akord-runtime:jvmTest and so on
includeBuild("runtime") {
    name = "akord-runtime"
}
