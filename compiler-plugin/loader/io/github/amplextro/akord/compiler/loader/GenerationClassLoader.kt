package io.github.amplextro.akord.compiler.loader

/**
 * Loads the classes of one generation of the plugin from `META-INF/akord/<generation>/` in the plugin jar.
 *
 * The parent is the class loader of the jar, so the compiler and the loader classes are shared, and the classes under [prefix] are
 * found only here: they are not on the class path, which is what lets every generation keep the same class names.
 */
internal class GenerationClassLoader(parent: ClassLoader, private val prefix: String) : ClassLoader(parent) {
    override fun findClass(name: String): Class<*> {
        val bytes = parent.readResource(prefix + name.replace('.', '/') + ".class") ?: throw ClassNotFoundException(name)
        return defineClass(name, bytes, 0, bytes.size)
    }

    override fun toString(): String = "GenerationClassLoader($prefix)"
}

/**
 * Reads a resource of the plugin jar, or null if there is none.
 *
 * Not `getResourceAsStream`: that goes through the JVM-wide cache of open jar files. The compiler closes the class loader of the
 * plugin jar when a compilation ends, which closes the cached jar file under every other compilation in the same JVM (the Kotlin
 * daemon runs several at once) that is still reading from it: `ZipException: ZipFile closed`. Without the cache, every read
 * opens the jar for itself.
 */
internal fun ClassLoader.readResource(path: String): ByteArray? {
    val connection = (getResource(path) ?: return null).openConnection()
    connection.useCaches = false
    return connection.getInputStream().use { it.readBytes() }
}
