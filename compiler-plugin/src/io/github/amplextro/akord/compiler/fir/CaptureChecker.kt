package io.github.amplextro.akord.compiler.fir

import io.github.amplextro.akord.compiler.grammar.CaptureType
import io.github.amplextro.akord.compiler.grammar.MatchCount
import io.github.amplextro.akord.compiler.grammar.RuleExpr
import io.github.amplextro.akord.compiler.grammar.RuleRef
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirProperty
import org.jetbrains.kotlin.fir.declarations.FirRegularClass
import org.jetbrains.kotlin.fir.declarations.hasAnnotation
import org.jetbrains.kotlin.fir.resolve.providers.symbolProvider
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.classId
import org.jetbrains.kotlin.fir.types.coneType
import org.jetbrains.kotlin.fir.types.isMarkedNullable
import org.jetbrains.kotlin.fir.types.type
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds

/**
 * Checks `interface Match` inside a `@Grammar`.
 *
 * Property names are rule names of the grammar itself. The element type is `String` or another grammar's `Match` (nested).
 * The shape is one of three, mirroring `String` / `String?` / `List<String>`. If it is narrower than the number of times the rule
 * matches, it is an error; if wider, a warning.
 *
 * Only a rule whose body just calls that grammar's `@Start` (`fun uri() = Uri.uri()`) can be nested (`val uri: Uri.Match`).
 * What to expose is decided by the called grammar through its own `Match`.
 */
internal object CaptureChecker {

    /** Checks `Match` by its declaration shape alone and returns the captured properties and types. Empty if there is no `Match`. */
    @OptIn(DirectDeclarationsAccess::class)
    context(context: CheckerContext, reporter: DiagnosticReporter)
    fun checkDeclaration(grammar: FirRegularClass, ruleNames: Set<Name>): List<Capture> {
        val match = grammar.declarations.filterIsInstance<FirRegularClass>().singleOrNull { it.name == MATCH_NAME }
            ?: return emptyList()

        // The plugin generates the implementing class, so this is limited to an interface that only lists properties
        val problem = when {
            match.classKind != ClassKind.INTERFACE -> "Match must be an interface"
            match.typeParameters.isNotEmpty() -> "Match cannot have type parameters"
            match.superTypeRefs.any { it.coneType.classId != StandardClassIds.Any } -> "Match cannot extend other types"
            // The generated class is not among the subclasses the compiler knows, so on the JVM it could not even be loaded
            match.status.modality == Modality.SEALED -> "Match cannot be sealed"
            else -> null
        }
        if (problem != null) {
            reporter.reportOn(match.source, AkordErrors.INVALID_MATCH_DECLARATION, problem)
            return emptyList()
        }

        return match.declarations.mapNotNull { member ->
            if (member !is FirProperty || member.isVar || member.receiverParameter != null ||
                member.getter?.body != null || member.typeParameters.isNotEmpty()
            ) {
                reporter.reportOn(member.source, AkordErrors.INVALID_MATCH_DECLARATION, "Match can only declare val properties")
                return@mapNotNull null
            }
            val capture = captureOf(member)
            when {
                member.name !in ruleNames -> {
                    reporter.reportOn(member.source, AkordErrors.UNKNOWN_CAPTURE, member.name.asString())
                    null
                }
                capture == null -> {
                    reporter.reportOn(member.returnTypeRef.source, AkordErrors.INVALID_CAPTURE_TYPE)
                    null
                }
                else -> capture
            }
        }
    }

    /**
     * Checks against the grammar's contents: the written type against the match count, and for nested captures,
     * whether the rule body is a call to the other grammar's `@Start`.
     *
     * @param ruleIdOf property name -> own rule
     * @param bodyOf rule -> body
     */
    context(context: CheckerContext, reporter: DiagnosticReporter)
    fun checkAgainstGrammar(
        captures: List<Capture>,
        ruleIdOf: (Name) -> CallableId?,
        bodyOf: (CallableId) -> RuleExpr?,
        counts: Map<CallableId, MatchCount>,
    ) {
        for (capture in captures) {
            val id = ruleIdOf(capture.property.name) ?: continue
            val name = capture.property.name.asString()
            val source = capture.property.returnTypeRef.source

            val nested = capture.nestedGrammar
            if (nested != null && isFromLibrary(nested) && !hasExposedStartMatcher(nested) && !context.session.compilesSharedSourceSet) {
                // The Match implementation for a library grammar is created here, but its records are taken by the library's
                // matcher function. If the matcher function is not visible (compiled with an older aKord), they cannot be taken.
                // The interpreter takes no records, so it cannot stand in.
                // In a shared source set, matcher functions are not in the metadata, so this is left to the per-target compilation
                reporter.reportOn(source, AkordErrors.NESTED_CAPTURE_FROM_LIBRARY, nested.shortClassName.asString())
                continue
            }
            if (nested != null && !callsStartOf(bodyOf(id), nested)) {
                reporter.reportOn(source, AkordErrors.INVALID_NESTED_CAPTURE, name, nested.shortClassName.asString())
                continue
            }

            val count = counts[id] ?: MatchCount.ZERO
            val narrowest = count.narrowestType.render(capture.elementName)
            when {
                !count.fitsIn(capture.type) ->
                    reporter.reportOn(source, AkordErrors.CAPTURE_TYPE_TOO_NARROW, name, count.describe(), narrowest)
                capture.type != count.narrowestType ->
                    reporter.reportOn(source, AkordErrors.CAPTURE_TYPE_TOO_WIDE, name, count.describe(), narrowest)
            }
        }
    }

    context(context: CheckerContext)
    private fun isFromLibrary(grammar: ClassId): Boolean {
        val owner = context.session.symbolProvider.getClassLikeSymbolByClassId(grammar) ?: return false
        return !owner.origin.fromSource
    }

    /**
     * Whether the matcher function (`ruleName$match`) of the `@Start` of library grammar [grammar] is in the metadata.
     * The symbol is visible even when `HIDDEN`.
     */
    @OptIn(DirectDeclarationsAccess::class)
    context(context: CheckerContext)
    private fun hasExposedStartMatcher(grammar: ClassId): Boolean {
        val owner = context.session.symbolProvider.getClassLikeSymbolByClassId(grammar) as? FirRegularClassSymbol ?: return false
        val functions = owner.declarationSymbols.filterIsInstance<FirNamedFunctionSymbol>()
        val start = functions.singleOrNull { it.hasAnnotation(AkordNames.START, context.session) } ?: return false
        return functions.any { it.name.asString() == "${start.name.asString()}\$match" }
    }

    /** Whether [body] is exactly a call to the `@Start` of [grammar]. */
    context(context: CheckerContext)
    private fun callsStartOf(body: RuleExpr?, grammar: ClassId): Boolean {
        val call = body as? RuleRef ?: return false
        if (call.rule.classId != grammar) return false
        val owner = context.session.symbolProvider.getClassLikeSymbolByClassId(grammar) as? FirRegularClassSymbol ?: return false
        @OptIn(DirectDeclarationsAccess::class)
        return owner.declarationSymbols.any {
            it is FirNamedFunctionSymbol && it.name == call.rule.callableName && it.hasAnnotation(AkordNames.START, context.session)
        }
    }

    context(context: CheckerContext)
    private fun captureOf(property: FirProperty): Capture? {
        val type = property.returnTypeRef.coneType
        if (type.classId == StandardClassIds.List && !type.isMarkedNullable) {
            val element = type.typeArguments.singleOrNull()?.type ?: return null
            if (element.isMarkedNullable) return null
            return elementOf(element)?.let { Capture(property, CaptureType.LIST, it) }
        }
        val kind = if (type.isMarkedNullable) CaptureType.OPTIONAL else CaptureType.SINGLE
        return elementOf(type)?.let { Capture(property, kind, it) }
    }

    /** `Element(null)` for `String`, `Element(grammar)` for a `@Grammar`'s `Match`, null for any other type (not allowed). */
    context(context: CheckerContext)
    private fun elementOf(type: ConeKotlinType): Element? {
        val classId = type.classId ?: return null
        if (classId == StandardClassIds.String) return Element(null)
        val grammar = classId.outerClassId ?: return null
        if (classId.shortClassName != MATCH_NAME) return null
        val owner = context.session.symbolProvider.getClassLikeSymbolByClassId(grammar) as? FirRegularClassSymbol ?: return null
        return if (owner.hasAnnotation(AkordNames.GRAMMAR, context.session)) Element(grammar) else null
    }

    val MATCH_NAME: Name = Name.identifier("Match")
}

/** Element of the type. `String` if [grammar] is null, otherwise that grammar's `Match`. */
internal class Element(val grammar: ClassId?)

internal class Capture(val property: FirProperty, val type: CaptureType, element: Element) {
    val nestedGrammar: ClassId? = element.grammar
    val elementName: String = nestedGrammar?.let { "${it.shortClassName}.Match" } ?: "String"
}
