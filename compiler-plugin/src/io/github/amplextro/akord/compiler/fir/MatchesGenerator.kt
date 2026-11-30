package io.github.amplextro.akord.compiler.fir

import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.extensions.FirDeclarationGenerationExtension
import org.jetbrains.kotlin.fir.extensions.FirDeclarationPredicateRegistrar
import org.jetbrains.kotlin.fir.extensions.MemberGenerationContext
import org.jetbrains.kotlin.fir.extensions.predicate.LookupPredicate
import org.jetbrains.kotlin.fir.extensions.predicateBasedProvider
import org.jetbrains.kotlin.fir.plugin.createMemberFunction
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.types.constructClassLikeType
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds

/**
 * `@Grammar` の object に `fun matches(input: CharSequence): Boolean` を生やす。
 *
 * ここでは宣言（シグネチャ）だけを作り、本体は IR で `@Start の規則().matches(input)` に埋める。
 * 宣言の生成は関数本体の解決より前に呼ばれうるので、どの関数が `@Start` かはここでは見ない。
 * アノテーションだけで決まる「@Grammar の object なら生やす」で済むようにしている。
 */
internal class MatchesGenerator(session: FirSession) : FirDeclarationGenerationExtension(session) {

    override fun FirDeclarationPredicateRegistrar.registerPredicates() {
        register(GRAMMAR_PREDICATE)
    }

    override fun getCallableNamesForClass(classSymbol: FirClassSymbol<*>, context: MemberGenerationContext): Set<Name> =
        if (session.predicateBasedProvider.matches(GRAMMAR_PREDICATE, classSymbol)) setOf(MATCHES_NAME) else emptySet()

    override fun generateFunctions(callableId: CallableId, context: MemberGenerationContext?): List<FirNamedFunctionSymbol> {
        val owner = context?.owner ?: return emptyList()
        if (callableId.callableName != MATCHES_NAME) return emptyList()
        val function = createMemberFunction(owner, Key, MATCHES_NAME, session.builtinTypes.booleanType.coneType) {
            valueParameter(INPUT_NAME, StandardClassIds.CharSequence.constructClassLikeType())
        }
        return listOf(function.symbol)
    }

    /** IR で「このプラグインが生やした matches」を見分けるための印。 */
    data object Key : GeneratedDeclarationKey()

    companion object {
        val MATCHES_NAME: Name = AkordNames.MATCHES.callableName
        val INPUT_NAME: Name = Name.identifier("input")

        private val GRAMMAR_PREDICATE = LookupPredicate.create { annotated(AkordNames.GRAMMAR.asSingleFqName()) }
    }
}
