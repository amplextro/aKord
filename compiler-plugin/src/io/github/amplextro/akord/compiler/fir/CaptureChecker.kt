package io.github.amplextro.akord.compiler.fir

import io.github.amplextro.akord.compiler.grammar.CaptureType
import io.github.amplextro.akord.compiler.grammar.MatchCount
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirProperty
import org.jetbrains.kotlin.fir.declarations.FirRegularClass
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.classId
import org.jetbrains.kotlin.fir.types.coneType
import org.jetbrains.kotlin.fir.types.isMarkedNullable
import org.jetbrains.kotlin.fir.types.type
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds

/**
 * `@Grammar` の中の `interface Match` を検査する。
 *
 * プロパティ名はその文法自身の規則名、型は `String` / `String?` / `List<String>` のどれか。
 * 型が規則のマッチする回数に対して狭ければエラー、広ければ警告。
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
            val type = captureTypeOf(member.returnTypeRef.coneType)
            when {
                member.name !in ruleNames -> {
                    reporter.reportOn(member.source, AkordErrors.UNKNOWN_CAPTURE, member.name.asString())
                    null
                }
                type == null -> {
                    reporter.reportOn(member.returnTypeRef.source, AkordErrors.INVALID_CAPTURE_TYPE)
                    null
                }
                else -> Capture(member, type)
            }
        }
    }

    /** 書かれた型と、文法から数えた回数を比べる。 */
    context(context: CheckerContext, reporter: DiagnosticReporter)
    fun checkCounts(captures: List<Capture>, ruleIdOf: (Name) -> CallableId?, counts: Map<CallableId, MatchCount>) {
        for (capture in captures) {
            val id = ruleIdOf(capture.property.name) ?: continue
            val count = counts[id] ?: MatchCount.ZERO
            val narrowest = count.narrowestType
            val name = capture.property.name.asString()
            val source = capture.property.returnTypeRef.source
            when {
                !count.fitsIn(capture.type) ->
                    reporter.reportOn(source, AkordErrors.CAPTURE_TYPE_TOO_NARROW, name, count.describe(), narrowest.rendered)
                capture.type != narrowest ->
                    reporter.reportOn(source, AkordErrors.CAPTURE_TYPE_TOO_WIDE, name, count.describe(), narrowest.rendered)
            }
        }
    }

    private fun captureTypeOf(type: ConeKotlinType): CaptureType? = when {
        type.classId == StandardClassIds.String -> if (type.isMarkedNullable) CaptureType.OPTIONAL else CaptureType.SINGLE
        type.classId == StandardClassIds.List && !type.isMarkedNullable -> {
            val element = type.typeArguments.singleOrNull()?.type
            if (element != null && element.classId == StandardClassIds.String && !element.isMarkedNullable) CaptureType.LIST else null
        }
        else -> null
    }

    val MATCH_NAME: Name = Name.identifier("Match")
}

internal class Capture(val property: FirProperty, val type: CaptureType)
