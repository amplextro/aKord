package io.github.amplextro.akord.compiler.loader

import org.junit.jupiter.api.Test
import java.io.File
import java.net.URLClassLoader
import java.util.ServiceLoader
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Loads the plugin from the jar that is published, the way the compiler does: through the services file and the loader.
 *
 * The other plugin tests register the plugin of a generation directly, so this is what checks the jar itself: the services files,
 * the place of the generations in the jar, their index, and that the loader picks the generation of the Kotlin version under test
 * and can create its registrar in that compiler.
 */
class PluginJarTest {
    /** The plugin jar and the compiler, without the classes of this build: those would be found before the ones in the jar. */
    private fun compilerWithPluginJar(): URLClassLoader {
        val pluginJar = File(System.getProperty("akord.test.pluginJar"))
        val buildDirectory = File(System.getProperty("akord.test.buildDirectory")).path + File.separator
        val compiler = System.getProperty("java.class.path").split(File.pathSeparator).map(::File).filterNot { it.path.startsWith(buildDirectory) }
        return URLClassLoader((listOf(pluginJar) + compiler).map { it.toURI().toURL() }.toTypedArray(), ClassLoader.getPlatformClassLoader())
    }

    @Test
    fun loaderPicksTheGenerationOfTheCompiler() {
        compilerWithPluginJar().use { jar ->
            val registrarClass = jar.loadClass("org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar")
            val entry = ServiceLoader.load(registrarClass, jar).single()
            assertEquals("io.github.amplextro.akord.compiler.loader.AkordPluginLoader", entry.javaClass.name)

            val loadPlugin = jar.loadClass("io.github.amplextro.akord.compiler.loader.AkordPluginLoaderKt")
                .getDeclaredMethod("loadPlugin", ClassLoader::class.java)
            val plugin = loadPlugin.invoke(null, jar)
            assertTrue(registrarClass.isInstance(plugin), "the plugin is a CompilerPluginRegistrar of this compiler")
            assertEquals("io.github.amplextro.akord.compiler.AkordCompilerPluginRegistrar", plugin.javaClass.name)
            val generation = System.getProperty("akord.test.generation")
            assertEquals("GenerationClassLoader(META-INF/akord/$generation/)", plugin.javaClass.classLoader.toString())
        }
    }

    @Test
    fun commandLineProcessorIsFound() {
        compilerWithPluginJar().use { jar ->
            val processorClass = jar.loadClass("org.jetbrains.kotlin.compiler.plugin.CommandLineProcessor")
            val processor = ServiceLoader.load(processorClass, jar).single()
            assertEquals("io.github.amplextro.akord", processorClass.getMethod("getPluginId").invoke(processor))
        }
    }
}
