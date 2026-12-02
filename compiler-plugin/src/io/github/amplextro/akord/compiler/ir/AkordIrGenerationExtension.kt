package io.github.amplextro.akord.compiler.ir

import io.github.amplextro.akord.compiler.fir.AkordNames
import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment

/**
 * Entry point on the IR side.
 *
 * - [RuleInfoAnnotator]: adds `@AkordRuleInfo` to rules, keeping the properties needed to analyze them from another module
 * - [RuleMatcherGenerator]: adds, for each rule, a `$match` function that matches the rule directly
 * - [MatchesBodyGenerator]: fills in the body of the `matches` that FIR only declared, calling `$match`
 * - [MatchEntireGenerator]: likewise fills in the body of `matchEntire`, and adds the `Match` implementation class
 * - [LazyRuleCallTransformer]: turns rule calls inside rule bodies into lazy references, so rules can also be built as `Rule` values
 *   (the path that matches with the interpreter, as in `VersionCode.code().matches(s)`)
 *
 * Generating `$match` reads rule bodies, so it runs before the rewrite into lazy references.
 */
class AkordIrGenerationExtension : IrGenerationExtension {
    override fun generate(moduleFragment: IrModuleFragment, pluginContext: IrPluginContext) {
        // Functions from runtime. They are declarations of a library the plugin needs in order to work,
        // so look them up on the "builtins" side
        val finder = pluginContext.finderForBuiltins()
        // If runtime is too old and they are not found, do nothing (if FIR saw rules in use, runtime is always there)
        val ruleRef = finder.findFunctions(AkordNames.RULE_REF).singleOrNull() ?: return

        val symbols = StateSymbols.find(pluginContext) ?: return
        val ruleInfo = finder.findClass(AkordNames.RULE_INFO) ?: return
        val matchAt = finder.findFunctions(AkordNames.MATCH_AT).singleOrNull() ?: return

        // Keep the rules' properties for use from other modules. This reads rule bodies, so it runs before the rewrite
        RuleInfoAnnotator(pluginContext, ruleInfo).annotate(moduleFragment)

        // Collect the captures before generating the matcher functions (the matcher functions record them)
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
