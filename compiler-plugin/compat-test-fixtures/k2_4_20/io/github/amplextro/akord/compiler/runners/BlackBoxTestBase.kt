// Compiler API differences for Kotlin 2.4.20 and later. compiler-plugin/build.gradle.kts picks the directory.
package io.github.amplextro.akord.compiler.runners

import org.jetbrains.kotlin.test.FirParser
import org.jetbrains.kotlin.test.runners.codegen.AbstractJvmBlackBoxCodegenTestBase

/** The base of box and differential tests. */
abstract class BlackBoxTestBase : AbstractJvmBlackBoxCodegenTestBase(FirParser.LightTree)
