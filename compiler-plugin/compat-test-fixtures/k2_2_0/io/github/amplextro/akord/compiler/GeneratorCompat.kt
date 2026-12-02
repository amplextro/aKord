// Compiler API differences for Kotlin 2.2.0 up to (not including) 2.2.20. compiler-plugin/build.gradle.kts picks the directory.
package io.github.amplextro.akord.compiler

import org.jetbrains.kotlin.generators.TestGroupSuite
import org.jetbrains.kotlin.generators.generateTestGroupSuiteWithJUnit5

/** Generates the JUnit 5 test classes. The DSL moved to `org.jetbrains.kotlin.generators.dsl` in 2.3.0. */
fun generateJUnit5Tests(init: TestGroupSuite.() -> Unit) = generateTestGroupSuiteWithJUnit5(init = init)
