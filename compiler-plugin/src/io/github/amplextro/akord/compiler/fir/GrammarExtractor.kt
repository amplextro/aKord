package io.github.amplextro.akord.compiler.fir

import io.github.amplextro.akord.compiler.grammar.Choice
import io.github.amplextro.akord.compiler.grammar.EndOfInput
import io.github.amplextro.akord.compiler.grammar.GrammarModel
import io.github.amplextro.akord.compiler.grammar.LibraryRuleBody
import io.github.amplextro.akord.compiler.grammar.Literal
import io.github.amplextro.akord.compiler.grammar.Lookahead
import io.github.amplextro.akord.compiler.grammar.Repetition
import io.github.amplextro.akord.compiler.grammar.RuleDef
import io.github.amplextro.akord.compiler.grammar.RuleExpr
import io.github.amplextro.akord.compiler.grammar.RuleRef
import io.github.amplextro.akord.compiler.grammar.Sequence
import io.github.amplextro.akord.compiler.grammar.SingleChar
import io.github.amplextro.akord.compiler.grammar.decodeLeftCalls
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.diagnostics.DiagnosticContext
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.KtDiagnostic
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.moduleData
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.containingClassLookupTag
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirDeclarationOrigin
import org.jetbrains.kotlin.fir.declarations.FirRegularClass
import org.jetbrains.kotlin.fir.declarations.getAnnotationByClassId
import org.jetbrains.kotlin.fir.declarations.hasAnnotation
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.expressions.FirLiteralExpression
import org.jetbrains.kotlin.fir.expressions.FirReturnExpression
import org.jetbrains.kotlin.fir.expressions.arguments
import org.jetbrains.kotlin.fir.expressions.unwrapArgument
import org.jetbrains.kotlin.fir.references.FirResolvedErrorReference
import org.jetbrains.kotlin.fir.references.FirResolvedNamedReference
import org.jetbrains.kotlin.fir.references.toResolvedNamedFunctionSymbol
import org.jetbrains.kotlin.fir.resolve.providers.symbolProvider
import org.jetbrains.kotlin.fir.resolve.toRegularClassSymbol
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.fir.types.classId
import org.jetbrains.kotlin.fir.types.isMarkedNullable
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.platform.isMultiPlatform

/**
 * Whether the return type is `Rule`. Even when the type is omitted, as in `fun digit() = charIn(...)`, the inferred type decides.
 * `Rule?` is not `Rule`: a function that may return no rule is an ordinary function (the class id alone does not tell them apart).
 */
internal fun FirNamedFunctionSymbol.returnsRule(): Boolean =
    resolvedReturnType.let { it.classId == AkordNames.RULE && !it.isMarkedNullable }

/**
 * Whether the function is written in its class, as opposed to a member the class inherits or delegates (`object G : Base`,
 * `object G : Shared by impl`). Those are not rules: there is no grammar expression in the object to read. A delegated member, and
 * an inherited one when the compiler has to make a copy of it for the class, says that the object is its containing class,
 * so the containing class alone does not tell.
 */
internal fun FirNamedFunctionSymbol.isWrittenInItsClass(): Boolean =
    !origin.fromSupertypes && origin != FirDeclarationOrigin.Delegated

/**
 * If this function is written in a class annotated with @Grammar / @Ruleset, that class.
 *
 * Every function in it that returns `Rule` is treated as a rule (no per-rule annotation is needed).
 */
internal fun FirNamedFunctionSymbol.ruleContainer(session: FirSession): FirRegularClassSymbol? =
    takeIf { it.isWrittenInItsClass() }?.containingClassLookupTag()?.toRegularClassSymbol(session)?.takeIf {
        it.hasAnnotation(AkordNames.GRAMMAR, session) || it.hasAnnotation(AkordNames.RULESET, session)
    }

/**
 * Builds a [GrammarModel] from the FIR of an object annotated with `@Grammar` / `@Ruleset`.
 *
 * Unlike KSP, FIR shows the (resolved) expressions in function bodies,
 * so a call tree like `term() + many(...)` can be walked as is and converted into [RuleExpr].
 *
 * If a rule calls a rule of another object, that body is also read and put into the same model.
 * Left recursion can cross objects, so all connected rules should be analyzed together.
 */
internal class GrammarExtractor(private val session: FirSession, private val ownClass: FirRegularClass) {

    // We want to read bodies (expressions), so walk the FIR declarations directly instead of going through symbols.
    // TODO: In the IDE there is apparently no guarantee that other functions' bodies are resolved. Check later (KT-75498)
    @OptIn(DirectDeclarationsAccess::class)
    val ruleFunctions: List<CompatNamedFunction> = ownClass.declarations
        .filterIsInstance<CompatNamedFunction>()
        .filter { it.symbol.returnsRule() || it.hasAnnotation(AkordNames.START, session) }

    /** Rules of other objects found during conversion. Their bodies are read later. */
    private val foreignRules = LinkedHashMap<CallableId, FirNamedFunctionSymbol>()

    /** Compiled rules found during conversion. Their bodies cannot be read, so only the `@AkordRuleInfo` properties are kept. */
    private val libraryRules = LinkedHashMap<CallableId, RuleDef>()

    /** If something cannot be read as the DSL, reports a diagnostic on the spot and returns null. */
    context(context: CheckerContext, reporter: DiagnosticReporter)
    fun extractModel(): GrammarModel? {
        val rules = LinkedHashMap<CallableId, RuleDef>()

        val ownRules = ruleFunctions.map { extractRule(it, isOwn = true) }
        if (ownRules.any { it == null }) return null
        ownRules.filterNotNull().associateByTo(rules) { it.id }

        // Load rules of other objects until no new ones are found.
        // Mistakes there are reported by the check of that object, so diagnostics are discarded here.
        val silent = SilentReporter()
        val loaded = mutableSetOf<CallableId>()
        while (true) {
            val (id, symbol) = foreignRules.entries.firstOrNull { it.key !in loaded } ?: break
            loaded += id
            @OptIn(SymbolInternals::class)
            val rule = context(context, silent) { extractRule(symbol.fir, isOwn = false) }
            if (rule == null || silent.reported) return null
            rules[id] = rule
        }
        rules.putAll(libraryRules)

        return GrammarModel(rules)
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun extractRule(function: CompatNamedFunction, isOwn: Boolean): RuleDef? {
        if (!function.symbol.returnsRule()) {
            // Annotated with @Start but does not return Rule
            reporter.reportOn(function.source, AkordErrors.INVALID_RULE_DECLARATION, "a rule must return Rule")
            return null
        }
        val takesSomething = function.valueParameters.isNotEmpty() ||
                function.receiverParameter != null ||
                function.contextParameters.isNotEmpty() ||
                function.typeParameters.isNotEmpty()
        if (takesSomething) {
            reporter.reportOn(function.source, AkordErrors.INVALID_RULE_DECLARATION, "a rule cannot take parameters")
            return null
        }
        if (function.status.isSuspend) {
            // A rule body only builds a description of the grammar, and the generated code calls rules from places that cannot suspend
            reporter.reportOn(function.source, AkordErrors.INVALID_RULE_DECLARATION, "a rule cannot be a suspend function")
            return null
        }

        // Both `fun expr() = e` and `fun expr() { return e }` become "a block with only return e" in FIR
        val returned = (function.body?.statements?.singleOrNull() as? FirReturnExpression)?.result
        if (returned == null) {
            reporter.reportOn(
                function.source,
                AkordErrors.INVALID_RULE_DECLARATION,
                "the body of a rule must be a single grammar expression",
            )
            return null
        }

        val body = convert(returned) ?: return null
        return RuleDef(function.symbol.callableId, body, isOwn, function.source)
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun convert(expr: FirExpression): RuleExpr? {
        fun unsupported(): RuleExpr? {
            reporter.reportOn(expr.source, AkordErrors.UNSUPPORTED_GRAMMAR_EXPRESSION)
            return null
        }

        val call = expr as? FirFunctionCall ?: return unsupported()
        val callee = call.calleeReference
        if (callee !is FirResolvedNamedReference || callee is FirResolvedErrorReference) {
            // Unresolved references and the like. The compiler itself has already reported an error, so stay silent
            return null
        }
        val symbol = callee.toResolvedNamedFunctionSymbol() ?: return unsupported()
        val source = call.source

        // DSL functions such as lit() also return Rule, but they are top-level functions, so container is null and they fall through below
        val container = symbol.ruleContainer(session)
        if (container != null && symbol.returnsRule()) {
            if (container != ownClass.symbol) {
                // RuleAccessChecker decides whether this rule may be called from outside, so it is not a concern here
                @OptIn(SymbolInternals::class)
                if (symbol.fir.body == null) {
                    // The body of a compiled rule cannot be read: a rule of a library or, in an incremental build, a rule of
                    // this module in a file that is not compiled again. Use the properties the plugin attached when the rule
                    // was compiled. If they are missing (e.g. compiled without the plugin), it cannot be analyzed
                    val info = readRuleInfo(symbol, source) ?: when {
                        // The metadata klib of a shared source set does not go through IR, so the properties are missing
                        // even if the library went through aKord. The same source is checked again with the properties
                        // in the per-target compilation, so here we continue with values that avoid false positives
                        session.compilesSharedSourceSet ->
                            LibraryRuleBody(nullable = false, alwaysSucceeds = false, leftCalls = emptyList(), source)
                        else -> {
                            reporter.reportOn(source, AkordErrors.RULE_FROM_LIBRARY)
                            return null
                        }
                    }
                    addCompiledRule(symbol.callableId, info)
                    return RuleRef(symbol.callableId, source)
                }
                foreignRules[symbol.callableId] = symbol
            }
            return RuleRef(symbol.callableId, source)
        }

        val receiver = call.extensionReceiver
        val arguments = call.arguments.map { it.unwrapArgument() }

        return when (symbol.callableId) {
            AkordNames.LIT -> {
                val argument = arguments.single()
                when (val value = (argument as? FirLiteralExpression)?.value) {
                    is Char -> Literal(value.toString(), source)
                    is String -> Literal(value, source)
                    else -> {
                        reporter.reportOn(argument.source, AkordErrors.NON_LITERAL_ARGUMENT)
                        null
                    }
                }
            }
            AkordNames.CHAR_IN -> {
                // The range must be a literal. A range to reuse can be made a rule, and IR can generate it as constant comparisons
                val argument = arguments.single()
                val range = readCharRange(argument)
                when {
                    range == null -> {
                        reporter.reportOn(argument.source, AkordErrors.NON_LITERAL_ARGUMENT)
                        null
                    }
                    range.isEmpty() -> {
                        // A range written in the wrong direction matches no character. The message shows how to fix it
                        reporter.reportOn(argument.source, AkordErrors.EMPTY_CHAR_RANGE, range.last, range.first)
                        null
                    }
                    else -> SingleChar(range, source)
                }
            }
            AkordNames.ANY_CHAR -> SingleChar(range = null, source)
            AkordNames.EOF -> EndOfInput(source)
            AkordNames.PLUS, AkordNames.OR -> {
                // Even if one side is invalid, we still want diagnostics for the other, so convert both before deciding
                val first = receiver?.let { convert(it) }
                val second = convert(arguments.single())
                when {
                    first == null || second == null -> null
                    symbol.callableId == AkordNames.PLUS -> Sequence(first, second, source)
                    else -> Choice(first, second, source)
                }
            }
            AkordNames.MANY -> convert(arguments.single())?.let { Repetition(it, min = 0, max = null, source) }
            AkordNames.SOME -> convert(arguments.single())?.let { Repetition(it, min = 1, max = null, source) }
            AkordNames.OPT -> convert(arguments.single())?.let { Repetition(it, min = 0, max = 1, source) }
            AkordNames.TIMES -> {
                val body = receiver?.let { convert(it) }
                val count = readRepeatCount(arguments.single())
                if (count == null) reporter.reportOn(arguments.single().source, AkordErrors.INVALID_REPEAT_COUNT)
                if (body == null || count == null) null else Repetition(body, count.first, count.last, source)
            }
            AkordNames.AHEAD -> convert(arguments.single())?.let { Lookahead(it, negated = false, source) }
            AkordNames.NOT_AHEAD -> convert(arguments.single())?.let { Lookahead(it, negated = true, source) }
            // A function that returns Rule but is neither a rule nor the DSL: an inherited or delegated member, or a function
            // outside a @Grammar / @Ruleset object. It looks like a rule to the person who wrote it, so say why it is not
            else -> if (symbol.returnsRule()) {
                reporter.reportOn(expr.source, AkordErrors.NOT_A_RULE, symbol.name.asString())
                null
            } else {
                unsupported()
            }
        }
    }

    /** Reads `3`, `2..4`, `2..<5`. null if it is not a literal or does not make sense as a count. */
    private fun readRepeatCount(expr: FirExpression): IntRange? {
        readIntLiteral(expr)?.let { count ->
            return if (count >= 1) count..count else null
        }
        val call = expr as? FirFunctionCall ?: return null
        val callableId = call.calleeReference.toResolvedNamedFunctionSymbol()?.callableId
        if (callableId != INT_RANGE_TO && callableId != INT_RANGE_UNTIL) return null
        val first = readIntLiteral(call.dispatchReceiver ?: call.explicitReceiver) ?: return null
        val end = readIntLiteral(call.arguments.singleOrNull()?.unwrapArgument()) ?: return null
        // `..<` is treated as an IntRange, as in the runtime (`2..<5` is `2..4`). `until` also handles overflow at the end value
        val range = if (callableId == INT_RANGE_TO) first..end else first until end
        return if (range.first >= 0 && !range.isEmpty() && range.last >= 1) range else null
    }

    private fun readRuleInfo(symbol: FirNamedFunctionSymbol, source: KtSourceElement?): LibraryRuleBody? {
        val annotation = symbol.getAnnotationByClassId(AkordNames.RULE_INFO, session) ?: return null
        val nullable = annotation.booleanArgument(Name.identifier("nullable"), session) ?: return null
        val alwaysSucceeds = annotation.booleanArgument(Name.identifier("alwaysSucceeds"), session) ?: return null
        val leftCalls = (annotation.argumentMapping.mapping[Name.identifier("leftCalls")] as? FirLiteralExpression)?.value as? String
        return LibraryRuleBody(nullable, alwaysSucceeds, decodeLeftCalls(leftCalls.orEmpty()), source)
    }

    /**
     * Puts a compiled rule into the model, together with the rules it can call before consuming input.
     *
     * In an incremental build the rules of this module in files that are not compiled again come compiled too, and unlike library
     * rules they can call back into the rules being checked. Left recursion through them is found only if those calls are followed.
     */
    private fun addCompiledRule(id: CallableId, info: LibraryRuleBody) {
        libraryRules[id] = RuleDef(id, info, isOwn = false, info.source)
        val pending = ArrayDeque(info.leftCalls)
        while (pending.isNotEmpty()) {
            val called = pending.removeFirst()
            // The rules of the object being checked are read from their source
            if (called.classId == ownClass.symbol.classId || called in libraryRules || called in foreignRules) continue
            // Not found: the info was written by an earlier compilation, and the rule may be gone by now
            val symbol = findRule(called) ?: continue
            @OptIn(SymbolInternals::class)
            if (symbol.fir.body != null) {
                foreignRules[called] = symbol
            } else {
                val calledInfo = readRuleInfo(symbol, info.source) ?: continue
                libraryRules[called] = RuleDef(called, calledInfo, isOwn = false, info.source)
                pending += calledInfo.leftCalls
            }
        }
    }

    @OptIn(DirectDeclarationsAccess::class)
    private fun findRule(id: CallableId): FirNamedFunctionSymbol? {
        val owner = id.classId?.let { session.symbolProvider.getClassLikeSymbolByClassId(it) } as? FirRegularClassSymbol ?: return null
        return owner.declarationSymbols.filterIsInstance<FirNamedFunctionSymbol>()
            .firstOrNull { it.name == id.callableName && it.returnsRule() && it.ruleContainer(session) != null }
    }

    /** Reads `'0'..'9'`. null unless both ends are char literals. */
    private fun readCharRange(expr: FirExpression): CharRange? {
        val call = expr as? FirFunctionCall ?: return null
        if (call.calleeReference.toResolvedNamedFunctionSymbol()?.callableId != CHAR_RANGE_TO) return null
        val first = ((call.dispatchReceiver ?: call.explicitReceiver) as? FirLiteralExpression)?.value as? Char ?: return null
        val last = (call.arguments.singleOrNull()?.unwrapArgument() as? FirLiteralExpression)?.value as? Char ?: return null
        return first..last
    }

    private fun readIntLiteral(expr: FirExpression?): Int? =
        ((expr as? FirLiteralExpression)?.value as? Number)?.toInt()

    private companion object {
        val INT_RANGE_TO = CallableId(StandardClassIds.Int, Name.identifier("rangeTo"))
        val INT_RANGE_UNTIL = CallableId(StandardClassIds.Int, Name.identifier("rangeUntil"))
        val CHAR_RANGE_TO = CallableId(StandardClassIds.Char, Name.identifier("rangeTo"))
    }
}

/**
 * Whether this compiles a KMP shared source set (`commonMain` etc.). Only then are there multiple targets.
 * Only FIR runs here, and a library's `@AkordRuleInfo` and matcher functions (both added in IR) are not in the metadata.
 */
internal val FirSession.compilesSharedSourceSet: Boolean
    get() = moduleData.platform.isMultiPlatform()

/** A reporter that discards diagnostics and only remembers whether anything was reported. */
private class SilentReporter : CompatDiagnosticReporter() {
    var reported = false
        private set

    override fun report(diagnostic: KtDiagnostic?, context: DiagnosticContext) {
        reported = true
    }
}
