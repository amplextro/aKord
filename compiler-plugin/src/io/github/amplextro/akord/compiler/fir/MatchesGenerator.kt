package io.github.amplextro.akord.compiler.fir

import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.extensions.FirDeclarationGenerationExtension
import org.jetbrains.kotlin.fir.extensions.FirDeclarationPredicateRegistrar
import org.jetbrains.kotlin.fir.extensions.MemberGenerationContext
import org.jetbrains.kotlin.fir.extensions.predicate.LookupPredicate
import org.jetbrains.kotlin.fir.extensions.predicateBasedProvider
import org.jetbrains.kotlin.fir.plugin.createMemberFunction
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.fir.types.constructClassLikeType
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds

/**
 * `@Grammar` の object に `fun matches(input: CharSequence): Boolean` を生やす。
 * `interface Match` を置いた文法には、`fun matchEntire(input: CharSequence): Match?` も生やす。
 *
 * ここでは宣言（シグネチャ）だけを作り、本体は IR で `@Start の規則().matches(input)` に埋める。
 * 宣言の生成は関数本体の解決より前に呼ばれうるので、どの関数が `@Start` かはここでは見ない。
 * アノテーションだけで決まる「@Grammar の object なら生やす」で済むようにしている。
 *
 * ユーザーが同じ名前の関数を書いていたら生やさない。生やすと、FIR では何も言われないまま
 * JVM のシグネチャの衝突（`CONFLICTING_JVM_DECLARATIONS`）として object 全体にエラーが出てしまう。
 * ここでは型の解決が済んでいる保証がないので名前だけで譲り、何がまずいのかは [GrammarChecker] が
 * `MATCHES_IS_GENERATED` で知らせる。`matchEntire` も同じ。
 *
 * `matchEntire` の戻り値の型はユーザーが書いた `Match` なので、文法の中身を読まなくても宣言できる。
 * キャプチャの型をユーザーに書かせているのはこのため。
 */
internal class MatchesGenerator(session: FirSession) : FirDeclarationGenerationExtension(session) {

    override fun FirDeclarationPredicateRegistrar.registerPredicates() {
        register(GRAMMAR_PREDICATE)
    }

    override fun getCallableNamesForClass(classSymbol: FirClassSymbol<*>, context: MemberGenerationContext): Set<Name> {
        if (!session.predicateBasedProvider.matches(GRAMMAR_PREDICATE, classSymbol)) return emptySet()
        return buildSet {
            if (!classSymbol.declaresFunction(MATCHES_NAME)) add(MATCHES_NAME)
            if (classSymbol.declaresMatch() && !classSymbol.declaresFunction(MATCH_ENTIRE_NAME)) add(MATCH_ENTIRE_NAME)
        }
    }

    // 宣言の一覧は解決前の形でも名前は分かるので、どの段階で呼ばれても読める
    @OptIn(DirectDeclarationsAccess::class)
    private fun FirClassSymbol<*>.declaresFunction(name: Name): Boolean =
        declarationSymbols.any { it is FirNamedFunctionSymbol && it.name == name }

    // interface かどうかなどの検査は checker（CaptureChecker）がする。ここでは名前だけ
    @OptIn(DirectDeclarationsAccess::class)
    private fun FirClassSymbol<*>.declaresMatch(): Boolean =
        declarationSymbols.any { it is FirRegularClassSymbol && it.name == CaptureChecker.MATCH_NAME }

    override fun generateFunctions(callableId: CallableId, context: MemberGenerationContext?): List<FirNamedFunctionSymbol> {
        val owner = context?.owner ?: return emptyList()
        val function = when (callableId.callableName) {
            MATCHES_NAME -> createMemberFunction(owner, Key, MATCHES_NAME, session.builtinTypes.booleanType.coneType) {
                valueParameter(INPUT_NAME, StandardClassIds.CharSequence.constructClassLikeType())
            }
            MATCH_ENTIRE_NAME -> {
                val match = owner.classId.createNestedClassId(CaptureChecker.MATCH_NAME)
                val returnType = match.constructClassLikeType(isMarkedNullable = true)
                createMemberFunction(owner, MatchEntireKey, MATCH_ENTIRE_NAME, returnType) {
                    valueParameter(INPUT_NAME, StandardClassIds.CharSequence.constructClassLikeType())
                }
            }
            else -> return emptyList()
        }
        return listOf(function.symbol)
    }

    /** IR で「このプラグインが生やした matches」を見分けるための印。 */
    data object Key : GeneratedDeclarationKey()

    /** 同じく `matchEntire`。 */
    data object MatchEntireKey : GeneratedDeclarationKey()

    companion object {
        val MATCHES_NAME: Name = AkordNames.MATCHES.callableName
        val MATCH_ENTIRE_NAME: Name = Name.identifier("matchEntire")
        val INPUT_NAME: Name = Name.identifier("input")

        private val GRAMMAR_PREDICATE = LookupPredicate.create { annotated(AkordNames.GRAMMAR.asSingleFqName()) }
    }
}
