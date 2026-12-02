package io.github.amplextro.akord.compiler

import io.github.amplextro.akord.compiler.runners.AbstractJvmBoxTest
import io.github.amplextro.akord.compiler.runners.AbstractJvmDiagnosticTest
import io.github.amplextro.akord.compiler.runners.AbstractJvmDifferentialTest

fun main(args: Array<String>) {
    generateJUnit5Tests {
        testGroup(testsRoot = args[0], testDataRoot = args[1]) {
            testClass<AbstractJvmDiagnosticTest> {
                model("diagnostics")
            }
            testClass<AbstractJvmBoxTest> {
                model("box")
            }
            testClass<AbstractJvmDifferentialTest> {
                model("differential")
            }
        }
    }
}
