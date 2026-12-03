// Compiler API differences for Kotlin 2.4.0 up to (not including) 2.4.20. compiler-plugin/build.gradle.kts picks the directory.
package io.github.amplextro.akord.compiler.fir

import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.KtDiagnosticFactoryToRendererMap
import org.jetbrains.kotlin.diagnostics.KtDiagnosticsContainer
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.DeclarationCheckers
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirDeclarationChecker
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirRegularClassChecker
import org.jetbrains.kotlin.fir.declarations.FirNamedFunction
import org.jetbrains.kotlin.fir.declarations.getBooleanArgument
import org.jetbrains.kotlin.fir.expressions.FirAnnotation
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.name.Name

/** A named function declaration. */
internal typealias CompatNamedFunction = FirNamedFunction

/** The registered declaration checkers. Function checkers are `simpleFunctionCheckers` before 2.4.20. */
internal fun akordDeclarationCheckers(): DeclarationCheckers = object : DeclarationCheckers() {
    override val regularClassCheckers: Set<FirRegularClassChecker> = setOf(GrammarChecker)
    override val simpleFunctionCheckers: Set<FirDeclarationChecker<CompatNamedFunction>> = setOf(MemoizeChecker, StartChecker)
}

/** Reads a Boolean annotation argument. 2.4.0 removed the overload that takes the session. */
@Suppress("UNUSED_PARAMETER")
internal fun FirAnnotation.booleanArgument(name: Name, session: FirSession): Boolean? = getBooleanArgument(name)

/** A reporter base that implements the abstract members other than `report` (which members are abstract differs by version). */
internal abstract class CompatDiagnosticReporter : DiagnosticReporter() {
    override val hasErrors: Boolean get() = false
    override val hasWarningsForWError: Boolean get() = false
}

/** The base of the diagnostics definition (registered with `registerDiagnosticContainers`). */
internal abstract class CompatDiagnosticsContainer : KtDiagnosticsContainer()

/** The renderer map of aKord's diagnostics. */
internal fun akordRendererMap(init: (KtDiagnosticFactoryToRendererMap) -> Unit): Lazy<KtDiagnosticFactoryToRendererMap> =
    KtDiagnosticFactoryToRendererMap("Akord", init)

/** Whether [symbol] encloses the declaration being checked. */
internal fun CheckerContext.isInside(symbol: FirBasedSymbol<*>): Boolean = containingDeclarations.any { it == symbol }
