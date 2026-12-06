plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.buildconfig) apply false
}

allprojects {
    group = "io.github.amplextro.akord"
    version = providers.gradleProperty("akord.version").get()
}

// runtime is an included build, so tie its checks into this build's lifecycle tasks
for (lifecycle in listOf("build", "check", "assemble")) {
    tasks.register(lifecycle) {
        group = "build"
        dependsOn(gradle.includedBuild("akord-runtime").task(":$lifecycle"))
    }
}

// Publishes everything sample/ needs to build/test-repo. The compiler plugin is one artifact for every Kotlin version
tasks.register("publishToTestRepo") {
    group = "publishing"
    dependsOn(":akord-compiler-plugin:publishAllPublicationsToTestRepository")
    dependsOn(":akord-gradle-plugin:publishAllPublicationsToTestRepository")
    dependsOn(gradle.includedBuild("akord-runtime").task(":publishAllPublicationsToTestRepository"))
}
