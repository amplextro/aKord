package io.github.amplextro.akord.compiler.ir

import io.github.amplextro.akord.compiler.fir.AkordNames
import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment

/**
 * IR 側の入口。
 *
 * - [LazyRuleCallTransformer]: 規則の本体の中の規則呼び出しを遅延参照にして、再帰する文法を組み立てられるようにする
 * - [MatchesBodyGenerator]: FIR で宣言だけ生やした `matches` に本体を入れる
 */
class AkordIrGenerationExtension : IrGenerationExtension {
    override fun generate(moduleFragment: IrModuleFragment, pluginContext: IrPluginContext) {
        // runtime の関数。プラグインが動くのに必要なライブラリの宣言なので「builtins」の側から引く
        val finder = pluginContext.finderForBuiltins()
        val ruleRef = finder.findFunctions(AkordNames.RULE_REF).singleOrNull()
        val matches = finder.findFunctions(AkordNames.MATCHES).singleOrNull()
        // runtime が古くて見つからないときは、何もしない（FIR 側で規則を使っている時点で runtime は必ずある）
        if (ruleRef == null || matches == null) return

        moduleFragment.transform(LazyRuleCallTransformer(pluginContext, ruleRef), null)
        moduleFragment.transform(MatchesBodyGenerator(pluginContext, matches), null)
    }
}
