// runtime is a separate build, included by the root build, so that it can be built with the oldest supported Kotlin (the first of
// akord.kotlinVersions in ../gradle.properties). A compiler reads only metadata and klibs at most one version newer than itself,
// and the runtime's stdlib dependency becomes the user's stdlib, so a runtime built with newer Kotlin breaks older projects
pluginManagement {
    val rootProperties = java.util.Properties().apply { file("../gradle.properties").inputStream().use(::load) }
    val oldestKotlin = rootProperties.getProperty("akord.kotlinVersions").split(",").first().trim()
    // Other plugin versions come from the root build's version catalog, so that they are kept in one place
    val catalog = file("../gradle/libs.versions.toml").readText()
    fun catalogVersion(name: String) = Regex("""(?m)^$name = "([^"]+)"""").find(catalog)!!.groupValues[1]
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
    plugins {
        kotlin("multiplatform") version oldestKotlin
        id("com.vanniktech.maven.publish") version catalogVersion("maven-publish")
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

// The same as the published artifactId, so builds that include this build substitute the dependency automatically
rootProject.name = "akord-runtime"
