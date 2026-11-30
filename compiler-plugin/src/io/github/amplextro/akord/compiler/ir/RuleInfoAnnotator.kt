package io.github.amplextro.akord.compiler.ir

import io.github.amplextro.akord.compiler.fir.AkordNames
import io.github.amplextro.akord.compiler.grammar.Choice
import io.github.amplextro.akord.compiler.grammar.EndOfInput
import io.github.amplextro.akord.compiler.grammar.GrammarAnalysis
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
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.backend.common.lower.DeclarationIrBuilder
import org.jetbrains.kotlin.ir.builders.irBoolean
import org.jetbrains.kotlin.ir.builders.irAnnotation
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.util.classId
import org.jetbrains.kotlin.ir.util.constructors
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.getAnnotation
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.name.CallableId

/**
 * このモジュールの規則の関数に `@AkordRuleInfo(nullable, alwaysSucceeds)` を付ける。
 *
 * 別のモジュールからこの規則を使うとき、利用側のコンパイラには関数本体が見えない。利用側の解析に要る性質だけを、
 * アノテーションとしてクラスファイルに残しておく（利用側の FIR の `GrammarExtractor` が読む）。
 *
 * 性質は FIR の checker と同じ `grammar/` の解析で求める。そのために IR の規則の本体を [RuleExpr] に読み直す。
 * `grammar/` を FIR に依存させていないので、IR からもそのまま使える。
 */
internal class RuleInfoAnnotator(private val context: IrPluginContext, private val ruleInfo: IrClassSymbol) {

    fun annotate(module: IrModuleFragment) {
        val rules = module.allClasses().flatMap { cls -> cls.functions.filter { it.isRule() } }
        val definitions = LinkedHashMap<CallableId, RuleDef>()
        for (rule in rules) {
            definitions[rule.ruleId()] = RuleDef(rule.ruleId(), read(rule.ruleExpressionOrNull() ?: continue, definitions), isOwn = true, null)
        }
        val analysis = GrammarAnalysis(GrammarModel(definitions))

        for (rule in rules) {
            val call = RuleRef(rule.ruleId(), null)
            val builder = DeclarationIrBuilder(context, rule.symbol)
            val annotation = builder.irAnnotation(ruleInfo.owner.constructors.single().symbol).apply {
                arguments[0] = builder.irBoolean(analysis.isNullable(call))
                arguments[1] = builder.irBoolean(analysis.alwaysSucceeds(call))
            }
            // `rule.annotations` に足すだけだとクラスファイルには出るが、Kotlin のメタデータの「アノテーションあり」の
            // フラグが立たず、利用側の FIR が読みにいかない。メタデータから見えるアノテーションとして登録する
            context.metadataDeclarationRegistrar.addMetadataVisibleAnnotationsToElement(rule, annotation)
        }
    }

    /** IR の呼び出し木 → [RuleExpr]。別モジュールの規則に出会ったら、その `@AkordRuleInfo` を [definitions] に足す。 */
    private fun read(expr: IrExpression, definitions: MutableMap<CallableId, RuleDef>): RuleExpr {
        val call = expr as? IrCall ?: error("aKord: unexpected grammar expression: $expr")
        val callee = call.symbol.owner
        if (callee.isRule()) {
            val id = callee.ruleId()
            if (callee.body == null && id !in definitions) {
                definitions[id] = RuleDef(id, callee.libraryRuleBody(), isOwn = false, null)
            }
            return RuleRef(id, null)
        }
        val args = call.arguments
        fun arg(i: Int) = read(args[i]!!, definitions)
        return when (callee.dslName()) {
            "lit" -> Literal(readLiteral(args[0]), null)
            "charIn" -> {
                val range = args[0] as IrCall
                SingleChar(range.arguments[0].constValue<Char>()..range.arguments[1].constValue<Char>(), null)
            }
            "anyChar" -> SingleChar(null, null)
            "eof" -> EndOfInput(null)
            "plus" -> Sequence(arg(0), arg(1), null)
            "or" -> Choice(arg(0), arg(1), null)
            "many" -> Repetition(arg(0), 0, null, null)
            "some" -> Repetition(arg(0), 1, null, null)
            "opt" -> Repetition(arg(0), 0, 1, null)
            "times" -> readRepeatCount(args[1]!!).let { (min, max) -> Repetition(arg(0), min, max, null) }
            "ahead" -> Lookahead(arg(0), negated = false, null)
            "notAhead" -> Lookahead(arg(0), negated = true, null)
            else -> error("aKord: unexpected call in a rule body: ${callee.name}")
        }
    }

    /** 別モジュールの規則の `@AkordRuleInfo`。FIR が付いていることを確かめ済み。 */
    private fun IrSimpleFunction.libraryRuleBody(): LibraryRuleBody {
        val annotation = getAnnotation(AkordNames.RULE_INFO.asSingleFqName())
            ?: error("aKord: library rule $name has no @AkordRuleInfo")
        fun flag(i: Int) = (annotation.arguments[i] as IrConst).value as Boolean
        return LibraryRuleBody(flag(0), flag(1), null)
    }
}

internal fun IrSimpleFunction.ruleId(): CallableId = CallableId(parentAsClass.classId!!, name)
