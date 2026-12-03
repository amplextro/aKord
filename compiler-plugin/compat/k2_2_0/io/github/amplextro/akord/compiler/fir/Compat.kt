// Compiler API differences for Kotlin 2.2.0 up to (not including) 2.2.20. compiler-plugin/build.gradle.kts picks the directory.
package io.github.amplextro.akord.compiler.fir

import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.KtDiagnosticFactoryToRendererMap
import org.jetbrains.kotlin.diagnostics.rendering.BaseDiagnosticRendererFactory
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.DeclarationCheckers
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirDeclarationChecker
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirRegularClassChecker
import org.jetbrains.kotlin.fir.declarations.FirSimpleFunction
import org.jetbrains.kotlin.fir.declarations.getBooleanArgument
import org.jetbrains.kotlin.fir.expressions.FirAnnotation
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.name.Name

/** A named function declaration. Called `FirSimpleFunction` before 2.3.20. */
internal typealias CompatNamedFunction = FirSimpleFunction

/** The registered declaration checkers. Function checkers are `simpleFunctionCheckers` before 2.4.20. */
internal fun akordDeclarationCheckers(): DeclarationCheckers = object : DeclarationCheckers() {
    override val regularClassCheckers: Set<FirRegularClassChecker> = setOf(GrammarChecker)
    override val simpleFunctionCheckers: Set<FirDeclarationChecker<CompatNamedFunction>> = setOf(MemoizeChecker, StartChecker)
}

/** Reads a Boolean annotation argument. */
internal fun FirAnnotation.booleanArgument(name: Name, session: FirSession): Boolean? = getBooleanArgument(name, session)

/** A reporter base that implements the abstract members other than `report` (which members are abstract differs by version). */
internal abstract class CompatDiagnosticReporter : DiagnosticReporter()

/** The base of the diagnostics definition. There is no `KtDiagnosticsContainer` before 2.2.20; see CompatFirExtensionRegistrar. */
internal abstract class CompatDiagnosticsContainer {
    abstract fun getRendererFactory(): BaseDiagnosticRendererFactory
}

/** The renderer map of aKord's diagnostics. */
internal fun akordRendererMap(init: (KtDiagnosticFactoryToRendererMap) -> Unit): Lazy<KtDiagnosticFactoryToRendererMap> =
    lazy { KtDiagnosticFactoryToRendererMap("Akord").also(init) }

/**
 * Whether [symbol] encloses the declaration being checked. Before 2.2.20 `containingDeclarations` holds declarations, not symbols
 * (comparing a declaration with a symbol still compiles, and is always false).
 */
internal fun CheckerContext.isInside(symbol: FirBasedSymbol<*>): Boolean = containingDeclarations.any { it.symbol == symbol }
