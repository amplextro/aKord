package io.github.amplextro.akord.compiler.loader

import io.github.amplextro.akord.compiler.BuildConfig
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.KotlinCompilerVersion

/**
 * The entry point of the compiler plugin, the same class for every supported Kotlin version.
 *
 * The compiler plugin API changes between Kotlin releases, so the plugin itself is compiled once per API generation
 * (`compat/<first version>/`), and the jar holds all of them next to each other, under `META-INF/akord/<generation>/`. They are
 * not on the class path there. This class looks at the version of the compiler it runs in, and loads the plugin of the matching
 * generation with a class loader of its own ([GenerationClassLoader]).
 *
 * Only what is the same in every supported compiler may be used here: the members of [CompilerPluginRegistrar] below, and
 * [KotlinCompilerVersion]. It is compiled against the oldest supported compiler.
 */
@Suppress("unused") // The compiler instantiates this via reflection
class AkordPluginLoader : CompilerPluginRegistrar() {
    // Abstract in CompilerPluginRegistrar from Kotlin 2.3.0. The oldest compiler does not have it, so it cannot say `override`
    @Suppress("MemberVisibilityCanBePrivate")
    val pluginId: String
        get() = BuildConfig.KOTLIN_PLUGIN_ID

    override val supportsK2: Boolean
        get() = true

    override fun ExtensionStorage.registerExtensions(configuration: CompilerConfiguration) {
        plugin.register(this, configuration)
    }

    private companion object {
        /** One per class loader of the plugin jar: the compiler (or its daemon) can create this class many times. */
        val plugin: CompilerPluginRegistrar by lazy { loadPlugin(AkordPluginLoader::class.java.classLoader) }
    }
}

/** The registrar every generation has, under the same name. */
private const val PLUGIN_CLASS = "io.github.amplextro.akord.compiler.AkordCompilerPluginRegistrar"

/** The plugin of the generation for the running compiler, loaded from the plugin jar that [jar] is the class loader of. */
internal fun loadPlugin(jar: ClassLoader): CompilerPluginRegistrar {
    val index = jar.readResource(GENERATIONS_INDEX)?.toString(Charsets.UTF_8)
        ?: error("aKord: $GENERATIONS_INDEX is missing from the compiler plugin jar")
    val generation = selectGeneration(KotlinCompilerVersion.getVersion() ?: KotlinCompilerVersion.VERSION, parseGenerations(index))
    val loader = GenerationClassLoader(jar, "$GENERATIONS_DIRECTORY/$generation/")
    return loader.loadClass(PLUGIN_CLASS).getDeclaredConstructor().newInstance() as CompilerPluginRegistrar
}

/** `registerExtensions` is a member extension, so calling it on another registrar needs that registrar as the receiver. */
private fun CompilerPluginRegistrar.register(storage: CompilerPluginRegistrar.ExtensionStorage, configuration: CompilerConfiguration) {
    with(storage) { registerExtensions(configuration) }
}
