package io.github.amplextro.akord.compiler

/**
 * The id of the compiler plugin, the same as the id of the Gradle plugin. The compiler asks the loader for it
 * (`BuildConfig.KOTLIN_PLUGIN_ID`, from the build); this one is for the tests, which register the plugin without the loader.
 * The build checks that the two are the same.
 */
internal const val KOTLIN_PLUGIN_ID = "io.github.amplextro.akord"
