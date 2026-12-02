import org.gradle.plugin.compatibility.compatibility

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.buildconfig)
    alias(libs.plugins.gradle.plugin)
    // Published to the Gradle Plugin Portal by the release workflow (.github/workflows/release.yml)
    alias(libs.plugins.plugin.publish)
}

sourceSets {
    main {
        java.setSrcDirs(listOf("src"))
        resources.setSrcDirs(listOf("resources"))
    }
    test {
        java.setSrcDirs(listOf("test"))
        resources.setSrcDirs(listOf("testResources"))
    }
}

// The plugin runs in the user's build, next to the Kotlin Gradle plugin of the oldest supported version, so it uses only the stdlib of
// that version. The Kotlin DSL of older Gradle (7.6 embeds Kotlin 1.7) cannot read the metadata of newer Kotlin in the build script
// classpath ("Protocol message contained an invalid tag"), so the language version is the lowest this compiler supports
val oldestKotlin: String = providers.gradleProperty("akord.kotlinVersions").get().split(",").first().trim()

// Java 8, like the Kotlin Gradle plugin: it runs in the user's build, on whatever JDK that build uses
java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
}

kotlin {
    coreLibrariesVersion = oldestKotlin
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_1_8)
        languageVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_0)
        apiVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_0)
    }
}

dependencies {
    // The project's own Kotlin Gradle plugin provides it. As a dependency it would drag that API to this build's Kotlin version
    compileOnly(libs.kotlin.gradle.plugin.api)
    testImplementation(libs.kotlin.test.junit5)
}

buildConfig {
    packageName("io.github.amplextro.akord.gradle")

    buildConfigField("String", "KOTLIN_PLUGIN_ID", "\"${rootProject.group}\"")
    buildConfigField("String", "AKORD_VERSION", "\"${rootProject.version}\"")
    // A compiler plugin artifact is published for each of these Kotlin versions, as <Kotlin version>-<aKord version>
    buildConfigField("String", "KOTLIN_VERSIONS", "\"${providers.gradleProperty("akord.kotlinVersions").get().replace(" ", "")}\"")

    val pluginProject = project(":akord-compiler-plugin")
    buildConfigField("String", "KOTLIN_PLUGIN_GROUP", "\"${pluginProject.group}\"")
    buildConfigField("String", "KOTLIN_PLUGIN_NAME", "\"${pluginProject.name}\"")

    buildConfigField(
        type = "String",
        name = "ANNOTATIONS_LIBRARY_COORDINATES",
        expression = "\"${rootProject.group}:akord-runtime:${rootProject.version}\""
    )
}

gradlePlugin {
    website.set("https://github.com/amplextro/aKord")
    vcsUrl.set("https://github.com/amplextro/aKord.git")
    plugins {
        create("Akord") {
            id = rootProject.group.toString()
            displayName = "aKord"
            description = "Write PEG grammars as Kotlin functions, with mistakes found at compile time and generated matching code. " +
                "Applies the aKord compiler plugin for the project's Kotlin version and adds the aKord runtime."
            tags.set(listOf("kotlin", "compiler-plugin", "peg", "parser", "grammar", "kotlin-multiplatform"))
            implementationClass = "io.github.amplextro.akord.gradle.AkordGradlePlugin"
            compatibility {
                features {
                    // Checked with sample/. Isolated projects could not be checked: the Kotlin Gradle plugin itself is not compatible yet
                    configurationCache.set(true)
                    isolatedProjects.set(false)
                }
            }
        }
    }
}

publishing {
    repositories {
        // A local repository for sample/, which uses the published artifacts the way users do
        maven(rootProject.layout.buildDirectory.dir("test-repo")) {
            name = "test"
        }
    }
}
