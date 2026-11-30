package io.github.amplextro.akord.compiler.ir

import io.github.amplextro.akord.compiler.fir.AkordNames
import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment

/**
 * IR 側の入口。
 *
 * - [RuleInfoAnnotator]: 規則に `@AkordRuleInfo` を付けて、別モジュールの解析に要る性質を残す
 * - [RuleMatcherGenerator]: 規則ごとに、直接判定する `$match` 関数を足す
 * - [MatchesBodyGenerator]: FIR で宣言だけ生やした `matches` に、`$match` を呼ぶ本体を入れる
 * - [MatchEntireGenerator]: 同じく `matchEntire` に本体を入れ、`Match` の実装クラスを足す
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

        val symbols = StateSymbols.find(pluginContext) ?: return
        val ruleInfo = finder.findClass(AkordNames.RULE_INFO) ?: return
        val matchAt = finder.findFunctions(AkordNames.MATCH_AT).singleOrNull() ?: return

        // 別モジュールから使われたときのために、規則の性質を残す。規則の本体を読むので、書き換えより先にやる
        RuleInfoAnnotator(pluginContext, ruleInfo).annotate(moduleFragment)

        // キャプチャの一覧は、判定関数を作る前に集めておく（判定関数の中で記録するので）
        val captures = CaptureTable()
        moduleFragment.allClasses().forEach(captures::register)

        val matchers = RuleMatcherGenerator(pluginContext, symbols, captures, matchAt)
        matchers.generate(moduleFragment)
        moduleFragment.transform(MatchesBodyGenerator(pluginContext, matchers, symbols), null)
        val matchEntire = MatchEntireGenerator(pluginContext, matchers, symbols, captures)
        matchEntire.generateImplementations(moduleFragment)
        moduleFragment.transform(matchEntire, null)
        moduleFragment.transform(LazyRuleCallTransformer(pluginContext, ruleRef), null)
    }
}
