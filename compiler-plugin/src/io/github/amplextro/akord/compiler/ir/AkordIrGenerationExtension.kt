package io.github.amplextro.akord.compiler.ir

import io.github.amplextro.akord.compiler.fir.AkordNames
import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment

/**
 * IR 側の入口。
 *
 * - [RuleMatcherGenerator]: 規則ごとに、直接判定する `$match` 関数を足す
 * - [MatchesBodyGenerator]: FIR で宣言だけ生やした `matches` に、`$match` を呼ぶ本体を入れる
 * - [LazyRuleCallTransformer]: 規則の本体の中の規則呼び出しを遅延参照にして、`Rule` の値としても組み立てられるようにする
 *   （`VersionCode.code().matches(s)` のようにインタプリタで判定する経路）
 *
 * `$match` の生成は規則の本体を読むので、遅延参照への書き換えより先にやる。
 */
class AkordIrGenerationExtension : IrGenerationExtension {
    override fun generate(moduleFragment: IrModuleFragment, pluginContext: IrPluginContext) {
        // runtime の関数。プラグインが動くのに必要なライブラリの宣言なので「builtins」の側から引く
        val finder = pluginContext.finderForBuiltins()
        // runtime が古くて見つからないときは、何もしない（FIR 側で規則を使っている時点で runtime は必ずある）
        val ruleRef = finder.findFunctions(AkordNames.RULE_REF).singleOrNull() ?: return

        val matchers = RuleMatcherGenerator(pluginContext)
        matchers.generate(moduleFragment)
        moduleFragment.transform(MatchesBodyGenerator(pluginContext, matchers), null)
        moduleFragment.transform(LazyRuleCallTransformer(pluginContext, ruleRef), null)
    }
}
