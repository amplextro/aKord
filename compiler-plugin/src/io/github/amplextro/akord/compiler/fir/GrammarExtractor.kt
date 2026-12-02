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
import org.jetbrains.kotlin.fir.declarations.FirNamedFunction
import org.jetbrains.kotlin.fir.declarations.FirRegularClass
import org.jetbrains.kotlin.fir.declarations.getAnnotationByClassId
import org.jetbrains.kotlin.fir.declarations.getBooleanArgument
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
import org.jetbrains.kotlin.fir.resolve.toRegularClassSymbol
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.fir.types.classId
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.platform.isMultiPlatform

/** 戻り値の型が `Rule` か。型を省略して `fun digit() = charIn(...)` と書いてあっても推論結果で判定できる。 */
internal fun FirNamedFunctionSymbol.returnsRule(): Boolean = resolvedReturnType.classId == AkordNames.RULE

/**
 * この関数が @Grammar / @Ruleset のついたクラスのメンバーなら、そのクラス。
 *
 * その中で `Rule` を返す関数はすべて規則として扱う（規則ごとのアノテーションは要らない）。
 */
internal fun FirNamedFunctionSymbol.ruleContainer(session: FirSession): FirRegularClassSymbol? =
    containingClassLookupTag()?.toRegularClassSymbol(session)?.takeIf {
        it.hasAnnotation(AkordNames.GRAMMAR, session) || it.hasAnnotation(AkordNames.RULESET, session)
    }

/**
 * `@Grammar` / `@Ruleset` のついた object の FIR から [GrammarModel] を組み立てる。
 *
 * KSP と違って FIR では関数本体の式が（解決済みで）見えるので、
 * `term() + many(...)` のような呼び出し木をそのままたどって [RuleExpr] に変換できる。
 *
 * 規則が他の object の規則を呼んでいたら、そっちの本体も読み込んで同じモデルに入れる。
 * 左再帰は object をまたいで起きうるので、つながっている規則は全部まとめて解析したい。
 */
internal class GrammarExtractor(private val session: FirSession, private val ownClass: FirRegularClass) {

    // 本体（式）を読みたいのでシンボル経由ではなく FIR の宣言を直接たどる。
    // TODO: IDE では「他の関数の本体が解決済み」という保証がないらしいので、あとで要確認（KT-75498）
    @OptIn(DirectDeclarationsAccess::class)
    val ruleFunctions: List<FirNamedFunction> = ownClass.declarations
        .filterIsInstance<FirNamedFunction>()
        .filter { it.symbol.returnsRule() || it.hasAnnotation(AkordNames.START, session) }

    /** 変換中に見つけた、他の object の規則。あとで本体を読みにいく。 */
    private val foreignRules = LinkedHashMap<CallableId, FirNamedFunctionSymbol>()

    /** 変換中に見つけた、別モジュールの規則。本体は読めないので、`@AkordRuleInfo` の性質だけを持つ。 */
    private val libraryRules = LinkedHashMap<CallableId, RuleDef>()

    /** DSL として読めないものがあったら、その場で診断を出して null を返す。 */
    context(context: CheckerContext, reporter: DiagnosticReporter)
    fun extractModel(): GrammarModel? {
        val rules = LinkedHashMap<CallableId, RuleDef>()

        val ownRules = ruleFunctions.map { extractRule(it, isOwn = true) }
        if (ownRules.any { it == null }) return null
        ownRules.filterNotNull().associateByTo(rules) { it.id }

        // 他の object の規則を、新しく見つからなくなるまで読み込む。
        // そっちの間違いはその object の検査で報告されるので、ここでは診断を捨てる。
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
    private fun extractRule(function: FirNamedFunction, isOwn: Boolean): RuleDef? {
        if (!function.symbol.returnsRule()) {
            // @Start をつけたのに Rule を返していない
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

        // `fun expr() = e` も `fun expr() { return e }` も、FIR では「return e だけのブロック」になる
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
            // 未解決の参照など。コンパイラ本体がすでにエラーを出しているので黙っておく
            return null
        }
        val symbol = callee.toResolvedNamedFunctionSymbol() ?: return unsupported()
        val source = call.source

        // lit() などの DSL 関数も Rule を返すが、トップレベル関数なので container が null になって下に流れる
        val container = symbol.ruleContainer(session)
        if (container != null && symbol.returnsRule()) {
            if (container != ownClass.symbol) {
                // 「この規則を外から呼んでいいか」は RuleAccessChecker が見るので、ここでは気にしない
                @OptIn(SymbolInternals::class)
                if (symbol.fir.body == null) {
                    // コンパイル済みライブラリの規則は本体が読めない。ライブラリのコンパイル時にプラグインが付けた性質を使う。
                    // 付いていなければ（プラグインを通さずにコンパイルされたなど）解析できない
                    val info = readRuleInfo(symbol, source) ?: when {
                        // 共有ソースセットのメタデータ用 klib は IR を通らないので、ライブラリが aKord を通っていても性質が載らない。
                        // 同じソースはターゲットごとのコンパイルで性質を読んで検査し直すので、ここでは誤検出しない側に倒して続ける
                        session.compilesSharedSourceSet -> LibraryRuleBody(nullable = false, alwaysSucceeds = false, source)
                        else -> {
                            reporter.reportOn(source, AkordErrors.RULE_FROM_LIBRARY)
                            return null
                        }
                    }
                    libraryRules[symbol.callableId] = RuleDef(symbol.callableId, info, isOwn = false, source)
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
                // 範囲はリテラルに限る。使い回したい範囲は規則にすればいいし、IR で定数の比較として生成できる
                val argument = arguments.single()
                val range = readCharRange(argument)
                when {
                    range == null -> {
                        reporter.reportOn(argument.source, AkordErrors.NON_LITERAL_ARGUMENT)
                        null
                    }
                    range.isEmpty() -> {
                        // 向きを間違えた範囲はどの文字にもマッチしない。直し方をメッセージで示す
                        reporter.reportOn(argument.source, AkordErrors.EMPTY_CHAR_RANGE, range.last, range.first)
                        null
                    }
                    else -> SingleChar(range, source)
                }
            }
            AkordNames.ANY_CHAR -> SingleChar(range = null, source)
            AkordNames.EOF -> EndOfInput(source)
            AkordNames.PLUS, AkordNames.OR -> {
                // 片方がダメでも、もう片方の診断は出したいので両方変換してから判定する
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
            else -> unsupported()
        }
    }

    /** `3`、`2..4`、`2..<5` を読む。リテラルでない、または回数として意味をなさないなら null。 */
    private fun readRepeatCount(expr: FirExpression): IntRange? {
        readIntLiteral(expr)?.let { count ->
            return if (count >= 1) count..count else null
        }
        val call = expr as? FirFunctionCall ?: return null
        val callableId = call.calleeReference.toResolvedNamedFunctionSymbol()?.callableId
        if (callableId != INT_RANGE_TO && callableId != INT_RANGE_UNTIL) return null
        val first = readIntLiteral(call.dispatchReceiver ?: call.explicitReceiver) ?: return null
        val end = readIntLiteral(call.arguments.singleOrNull()?.unwrapArgument()) ?: return null
        // `..<` は runtime と同じく IntRange として扱う（`2..<5` は `2..4`）。`until` は端の値のあふれも扱ってくれる
        val range = if (callableId == INT_RANGE_TO) first..end else first until end
        return if (range.first >= 0 && !range.isEmpty() && range.last >= 1) range else null
    }

    private fun readRuleInfo(symbol: FirNamedFunctionSymbol, source: KtSourceElement?): LibraryRuleBody? {
        val annotation = symbol.getAnnotationByClassId(AkordNames.RULE_INFO, session) ?: return null
        val nullable = annotation.getBooleanArgument(Name.identifier("nullable")) ?: return null
        val alwaysSucceeds = annotation.getBooleanArgument(Name.identifier("alwaysSucceeds")) ?: return null
        return LibraryRuleBody(nullable, alwaysSucceeds, source)
    }

    /** `'0'..'9'` を読む。両端が文字リテラルでなければ null。 */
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
 * KMP の共有ソースセット（`commonMain` など）のコンパイルか。ターゲットが複数あるのはこのときだけ。
 * ここでは FIR だけが動き、ライブラリの `@AkordRuleInfo` と判定関数（どちらも IR で足す）がメタデータに載らない。
 */
internal val FirSession.compilesSharedSourceSet: Boolean
    get() = moduleData.platform.isMultiPlatform()

/** 診断を捨てて「何か出たか」だけ覚えておく reporter。 */
private class SilentReporter : DiagnosticReporter() {
    var reported = false
        private set

    override val hasErrors: Boolean get() = false
    override val hasWarningsForWError: Boolean get() = false

    override fun report(diagnostic: KtDiagnostic?, context: DiagnosticContext) {
        reported = true
    }
}
