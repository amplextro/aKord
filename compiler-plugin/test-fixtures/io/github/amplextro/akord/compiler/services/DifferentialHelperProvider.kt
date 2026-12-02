package io.github.amplextro.akord.compiler.services

import org.jetbrains.kotlin.test.directives.model.RegisteredDirectives
import org.jetbrains.kotlin.test.model.TestFile
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.AdditionalSourceProvider
import org.jetbrains.kotlin.test.services.TestModuleStructure
import org.jetbrains.kotlin.test.services.TestServices

/** Adds the file with the comparing functions (`testData/helpers/differential.kt`) to differential tests. */
class DifferentialHelperProvider(testServices: TestServices) : AdditionalSourceProvider(testServices) {
    override fun produceAdditionalFiles(
        globalDirectives: RegisteredDirectives,
        module: TestModule,
        testModuleStructure: TestModuleStructure,
    ): List<TestFile> {
        // In multi-module tests, add it only to the using side (main). Adding it to all of them puts the same functions
        // in the dependencies too, and calls become ambiguous
        if (module.name != "main") return emptyList()
        // testData is a test resource, so it can be read from the classpath
        val helper = javaClass.getResource("/helpers/differential.kt") ?: error("helpers/differential.kt is not on the classpath")
        return listOf(helper.toTestFile())
    }
}
