package io.github.amplextro.akord.compiler.services

/**
 * Whether the tests run on the primary Kotlin version. The format of FIR / IR dumps and of the full diagnostic text changes between
 * Kotlin versions, so those expected files are pinned for the primary version only (set by the Gradle build).
 */
val isPrimaryKotlin: Boolean = System.getProperty("akord.test.primary") != "false"
