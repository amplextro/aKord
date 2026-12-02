// Compiler API differences for Kotlin 2.3.0 up to (not including) 2.3.20. compiler-plugin/build.gradle.kts picks the directory.
package io.github.amplextro.akord.compiler

import org.jetbrains.kotlin.generators.dsl.TestGroupSuite
import org.jetbrains.kotlin.generators.dsl.junit5.generateTestGroupSuiteWithJUnit5

/** Generates the JUnit 5 test classes. */
fun generateJUnit5Tests(init: TestGroupSuite.() -> Unit) = generateTestGroupSuiteWithJUnit5(init = init)
