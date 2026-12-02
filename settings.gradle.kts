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
for (name in listOf("compiler-plugin", "gradle-plugin", "runtime")) {
    include("akord-$name")
    project(":akord-$name").projectDir = file(name)
}
