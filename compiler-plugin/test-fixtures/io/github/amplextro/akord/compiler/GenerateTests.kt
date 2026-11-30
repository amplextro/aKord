package io.github.amplextro.akord.compiler

import io.github.amplextro.akord.compiler.runners.AbstractJvmDiagnosticTest
import org.jetbrains.kotlin.generators.dsl.junit5.generateTestGroupSuiteWithJUnit5

fun main(args: Array<String>) {
    generateTestGroupSuiteWithJUnit5 {
        testGroup(testsRoot = args[0], testDataRoot = args[1]) {
            testClass<AbstractJvmDiagnosticTest> {
                model("diagnostics")
            }
            // TODO: IR 側を作ったら box テスト（AbstractJvmBoxTest）を戻す
        }
    }
}
