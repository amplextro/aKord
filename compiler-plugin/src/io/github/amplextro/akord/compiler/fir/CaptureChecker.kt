package io.github.amplextro.akord.compiler.fir

import io.github.amplextro.akord.compiler.grammar.CaptureType
import io.github.amplextro.akord.compiler.grammar.MatchCount
import io.github.amplextro.akord.compiler.grammar.RuleExpr
import io.github.amplextro.akord.compiler.grammar.RuleRef
import org.jetbrains.kotlin.descriptors.ClassKind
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
 * `@Grammar` の中の `interface Match` を検査する。
 *
 * プロパティ名はその文法自身の規則名。型の要素は `String` か、別の文法の `Match`（入れ子）。
 * 形は `String` / `String?` / `List<String>` と同じ 3 通りで、規則のマッチする回数に対して狭ければエラー、広ければ警告。
 *
 * 入れ子（`val uri: Uri.Match`）にできるのは、本体がその文法の `@Start` を呼ぶだけの規則（`fun uri() = Uri.uri()`）。
 * 何を外に見せるかは、呼ばれる側の文法が自分の `Match` で決める。
 */
internal object CaptureChecker {

    /** `Match` を宣言の形だけで検査し、キャプチャするプロパティと型を返す。`Match` がなければ空。 */
    @OptIn(DirectDeclarationsAccess::class)
    context(context: CheckerContext, reporter: DiagnosticReporter)
    fun checkDeclaration(grammar: FirRegularClass, ruleNames: Set<Name>): List<Capture> {
        val match = grammar.declarations.filterIsInstance<FirRegularClass>().singleOrNull { it.name == MATCH_NAME }
            ?: return emptyList()

        // 実装クラスはプラグインが生成するので、プロパティを並べただけの interface に限る
        val problem = when {
            match.classKind != ClassKind.INTERFACE -> "Match must be an interface"
            match.typeParameters.isNotEmpty() -> "Match cannot have type parameters"
            match.superTypeRefs.any { it.coneType.classId != StandardClassIds.Any } -> "Match cannot extend other types"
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
     * 文法の中身と照らし合わせる。書かれた型と回数、入れ子なら規則の本体が相手の `@Start` の呼び出しか。
     *
     * @param ruleIdOf プロパティ名 → 自分の規則
     * @param bodyOf 規則 → 本体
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
                // ライブラリの文法の Match の実装はこちらで作るが、中身の記録はライブラリの判定関数が取る。
                // 判定関数が見えない（古い aKord でコンパイルされた）なら取れない。インタプリタは記録を取らないので代わりにならない。
                // 共有ソースセットでは判定関数がメタデータに載らないので、ターゲットごとのコンパイルに任せる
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

    /** ライブラリの文法 [grammar] の `@Start` の判定関数（`規則名$match`）がメタデータに載っているか。`HIDDEN` でもシンボルは見える。 */
    @OptIn(DirectDeclarationsAccess::class)
    context(context: CheckerContext)
    private fun hasExposedStartMatcher(grammar: ClassId): Boolean {
        val owner = context.session.symbolProvider.getClassLikeSymbolByClassId(grammar) as? FirRegularClassSymbol ?: return false
        val functions = owner.declarationSymbols.filterIsInstance<FirNamedFunctionSymbol>()
        val start = functions.singleOrNull { it.hasAnnotation(AkordNames.START, context.session) } ?: return false
        return functions.any { it.name.asString() == "${start.name.asString()}\$match" }
    }

    /** [body] が [grammar] の `@Start` の呼び出しそのものか。 */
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

    /** `String` なら null、別の文法の `Match` ならその文法。それ以外は書けない型。 */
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

/** 型の要素。[grammar] が null なら `String`、そうでなければその文法の `Match`。 */
internal class Element(val grammar: ClassId?)

internal class Capture(val property: FirProperty, val type: CaptureType, element: Element) {
    val nestedGrammar: ClassId? = element.grammar
    val elementName: String = nestedGrammar?.let { "${it.shortClassName}.Match" } ?: "String"
}
