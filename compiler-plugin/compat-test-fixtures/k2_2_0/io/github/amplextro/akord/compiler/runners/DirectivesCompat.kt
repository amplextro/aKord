// Compiler API differences for Kotlin 2.2.0 up to (not including) 2.2.20. compiler-plugin/build.gradle.kts picks the directory.
package io.github.amplextro.akord.compiler.runners

import org.jetbrains.kotlin.test.builders.RegisteredDirectivesBuilder

/** Keeps the test infrastructure from appending generated FIR tags to test files. Before 2.2.20 there are none. */
@Suppress("UnusedReceiverParameter")
fun RegisteredDirectivesBuilder.disableGeneratedFirTags() {}
