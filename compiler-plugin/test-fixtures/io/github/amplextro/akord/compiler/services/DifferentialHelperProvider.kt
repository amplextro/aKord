package io.github.amplextro.akord.compiler.services

import org.jetbrains.kotlin.test.directives.model.RegisteredDirectives
import org.jetbrains.kotlin.test.model.TestFile
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.AdditionalSourceProvider
import org.jetbrains.kotlin.test.services.TestModuleStructure
import org.jetbrains.kotlin.test.services.TestServices

/** 差分テストに、比べる関数の入ったファイル（`testData/helpers/differential.kt`）を足す。 */
class DifferentialHelperProvider(testServices: TestServices) : AdditionalSourceProvider(testServices) {
    override fun produceAdditionalFiles(
        globalDirectives: RegisteredDirectives,
        module: TestModule,
        testModuleStructure: TestModuleStructure,
    ): List<TestFile> {
        // 複数モジュールのテストでは、使う側（main）にだけ足す。全部に足すと同じ関数が依存先にもあって呼び出しが曖昧になる
        if (module.name != "main") return emptyList()
        // testData はテストのリソースなので、クラスパスから読める
        val helper = javaClass.getResource("/helpers/differential.kt") ?: error("helpers/differential.kt is not on the classpath")
        return listOf(helper.toTestFile())
    }
}
