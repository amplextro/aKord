package io.github.amplextro.akord.compiler.loader

internal const val GENERATIONS_DIRECTORY = "META-INF/akord"

/** Written by the build from the directories in `compat/`: one line `<generation>=<first Kotlin version>` per generation. */
internal const val GENERATIONS_INDEX = "$GENERATIONS_DIRECTORY/generations"

/** A build of the plugin for one generation of the compiler API: it serves [firstVersion] up to the next generation's. */
internal class Generation(val name: String, val firstVersion: List<Int>)

internal fun parseGenerations(index: String): List<Generation> =
    index.lines().filter { it.isNotBlank() }.map { line ->
        Generation(line.substringBefore('='), line.substringAfter('=').split('.').map { it.toInt() })
    }

/**
 * The generation for a compiler: the one with the greatest first version that is not above the compiler's.
 *
 * A compiler newer than every generation gets the newest one: nothing says its API changed, and the Gradle plugin has already
 * stopped the build for an unsupported version unless the user asked to go on. A compiler older than every generation has no
 * plugin that could work.
 *
 * Only the leading `major.minor.patch` counts, so `2.4.20-RC` and the versions of the compiler inside the IDE
 * (`2.4.20-ij…`) are read as 2.4.20.
 */
internal fun selectGeneration(compilerVersion: String, generations: List<Generation>): String {
    val match = Regex("""^(\d+)\.(\d+)\.(\d+)""").find(compilerVersion)
        ?: error("aKord: cannot read the Kotlin compiler version '$compilerVersion'")
    val version = match.groupValues.drop(1).map { it.toInt() }
    return generations.filter { compare(it.firstVersion, version) <= 0 }.maxWithOrNull { a, b -> compare(a.firstVersion, b.firstVersion) }?.name
        ?: error(
            "aKord does not support Kotlin $compilerVersion: the oldest supported version is " +
                generations.minWithOrNull { a, b -> compare(a.firstVersion, b.firstVersion) }?.firstVersion?.joinToString(".")
        )
}

private fun compare(a: List<Int>, b: List<Int>): Int =
    a.zip(b).map { (x, y) -> x.compareTo(y) }.firstOrNull { it != 0 } ?: 0
