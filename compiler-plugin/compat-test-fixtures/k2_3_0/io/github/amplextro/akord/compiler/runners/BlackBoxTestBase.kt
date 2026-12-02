// Compiler API differences for Kotlin 2.3.0 up to (not including) 2.3.20. compiler-plugin/build.gradle.kts picks the directory.
package io.github.amplextro.akord.compiler.runners

import org.jetbrains.kotlin.test.FirParser
import org.jetbrains.kotlin.test.runners.codegen.AbstractFirBlackBoxCodegenTestBase

/** The base of box and differential tests. `AbstractJvmBlackBoxCodegenTestBase` takes a type parameter before 2.4.20. */
abstract class BlackBoxTestBase : AbstractFirBlackBoxCodegenTestBase(FirParser.LightTree)
