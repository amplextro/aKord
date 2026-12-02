package io.github.amplextro.akord.gradle

import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.provider.Provider
import io.github.amplextro.akord.gradle.BuildConfig.ANNOTATIONS_LIBRARY_COORDINATES
import org.jetbrains.kotlin.gradle.plugin.KotlinBasePlugin
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerPluginSupportPlugin
import org.jetbrains.kotlin.gradle.plugin.SubpluginArtifact
import org.jetbrains.kotlin.gradle.plugin.SubpluginOption

@Suppress("unused") // Gradle instantiates it via reflection
class AkordGradlePlugin : KotlinCompilerPluginSupportPlugin {
    // Nothing to configure yet, so no `akord { }` extension
    override fun apply(target: Project) {
        // The compiler plugin API is not stable, so a compiler plugin built for one Kotlin version can break on another in
        // unpredictable ways. Stop with a clear message instead. To support several Kotlin versions later, this is where
        // the Gradle plugin would pick the compiler plugin artifact for the project's Kotlin version.
        // `akord.kotlinVersionCheck=false` lets users try another version (such as a patch release) at their own risk
        val check = target.providers.gradleProperty(VERSION_CHECK_PROPERTY).orNull != "false"
        target.plugins.withType(KotlinBasePlugin::class.java).configureEach { kotlin ->
            if (kotlin.pluginVersion == BuildConfig.KOTLIN_VERSION) return@configureEach
            val message = "aKord ${BuildConfig.KOTLIN_PLUGIN_VERSION} supports Kotlin ${BuildConfig.KOTLIN_VERSION} only, " +
                "but this project uses Kotlin ${kotlin.pluginVersion}."
            if (check) {
                throw GradleException(
                    "$message Use the aKord version built for your Kotlin version, " +
                        "or set $VERSION_CHECK_PROPERTY=false in gradle.properties to try anyway."
                )
            }
            target.logger.warn("w: $message $VERSION_CHECK_PROPERTY=false is set, so the build continues, but it may fail or misbehave.")
        }
    }

    override fun isApplicable(kotlinCompilation: KotlinCompilation<*>): Boolean = true

    override fun getCompilerPluginId(): String = BuildConfig.KOTLIN_PLUGIN_ID

    override fun getPluginArtifact(): SubpluginArtifact = SubpluginArtifact(
        groupId = BuildConfig.KOTLIN_PLUGIN_GROUP,
        artifactId = BuildConfig.KOTLIN_PLUGIN_NAME,
        version = BuildConfig.KOTLIN_PLUGIN_VERSION,
    )

    override fun applyToCompilation(
        kotlinCompilation: KotlinCompilation<*>
    ): Provider<List<SubpluginOption>> {
        val project = kotlinCompilation.target.project

        kotlinCompilation.defaultSourceSet.dependencies {
            // Add runtime (annotations and DSL) to every compilation
            implementation(ANNOTATIONS_LIBRARY_COORDINATES)
        }

        kotlinCompilation.compileTaskProvider.configure {
            // Run before the Compose compiler plugin
            it.compilerOptions.freeCompilerArgs.add("-Xcompiler-plugin-order=${BuildConfig.KOTLIN_PLUGIN_ID}>androidx.compose.compiler.plugins.kotlin")
        }

        // There are no options to pass to the plugin yet
        return project.provider { emptyList() }
    }

    private companion object {
        const val VERSION_CHECK_PROPERTY = "akord.kotlinVersionCheck"
    }
}
