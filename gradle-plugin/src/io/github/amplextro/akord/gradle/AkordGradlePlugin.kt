package io.github.amplextro.akord.gradle

import io.github.amplextro.akord.gradle.BuildConfig.ANNOTATIONS_LIBRARY_COORDINATES
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.gradle.plugin.KotlinBasePlugin
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerPluginSupportPlugin
import org.jetbrains.kotlin.gradle.plugin.SubpluginArtifact
import org.jetbrains.kotlin.gradle.plugin.SubpluginOption

@Suppress("unused") // Gradle instantiates it via reflection
class AkordGradlePlugin : KotlinCompilerPluginSupportPlugin {
    /** The Kotlin version whose compiler plugin artifact is used. Set when the Kotlin plugin is applied to the project. */
    private var compilerPluginKotlinVersion: String? = null

    // Nothing to configure yet, so no `akord { }` extension
    override fun apply(target: Project) {
        // The compiler plugin API is not stable, so a compiler plugin is built for each supported Kotlin version, and one built for
        // another version can break in unpredictable ways. Pick the one for the project's Kotlin version, or stop with a clear
        // message. `akord.kotlinVersionCheck=false` lets users try an unsupported version (such as a new patch release) at their
        // own risk, with the compiler plugin of the nearest older supported version
        val check = target.providers.gradleProperty(VERSION_CHECK_PROPERTY).orNull != "false"
        target.plugins.withType(KotlinBasePlugin::class.java).configureEach { kotlin ->
            compilerPluginKotlinVersion = selectKotlinVersion(kotlin.pluginVersion, check, target)
        }
    }

    private fun selectKotlinVersion(projectVersion: String, check: Boolean, project: Project): String {
        if (projectVersion in SUPPORTED_KOTLIN_VERSIONS) return projectVersion
        val supported = "aKord ${BuildConfig.AKORD_VERSION} supports Kotlin ${SUPPORTED_KOTLIN_VERSIONS.joinToString()}"
        val nearest = SUPPORTED_KOTLIN_VERSIONS.lastOrNull { compareVersions(it, projectVersion) < 0 }
        if (check || nearest == null) {
            val hint = if (nearest == null) "" else
                " To try anyway with the compiler plugin for Kotlin $nearest, set $VERSION_CHECK_PROPERTY=false in gradle.properties."
            throw GradleException("$supported, but this project uses Kotlin $projectVersion.$hint")
        }
        project.logger.warn(
            "w: $supported, but this project uses Kotlin $projectVersion. $VERSION_CHECK_PROPERTY=false is set, so the build " +
                "continues with the compiler plugin for Kotlin $nearest, but it may fail or misbehave."
        )
        return nearest
    }

    override fun isApplicable(kotlinCompilation: KotlinCompilation<*>): Boolean = true

    override fun getCompilerPluginId(): String = BuildConfig.KOTLIN_PLUGIN_ID

    override fun getPluginArtifact(): SubpluginArtifact = SubpluginArtifact(
        groupId = BuildConfig.KOTLIN_PLUGIN_GROUP,
        artifactId = BuildConfig.KOTLIN_PLUGIN_NAME,
        // The Kotlin plugin asks for the artifact only after it has been applied, so the version is known by then
        version = "${checkNotNull(compilerPluginKotlinVersion) { "The Kotlin plugin has not been applied" }}-${BuildConfig.AKORD_VERSION}",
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
        val SUPPORTED_KOTLIN_VERSIONS: List<String> = BuildConfig.KOTLIN_VERSIONS.split(",")

        /**
         * Compares release versions like 2.2.20. Pre-release suffixes are dropped, so 2.4.20-RC compares equal to 2.4.20; as it is not
         * in the supported list itself, it falls back to the version before (2.4.10).
         */
        fun compareVersions(a: String, b: String): Int {
            fun parts(version: String) = version.substringBefore('-').split(".").map { it.toIntOrNull() ?: 0 }
            return parts(a).zip(parts(b)).map { (x, y) -> x.compareTo(y) }.firstOrNull { it != 0 } ?: 0
        }
    }
}
