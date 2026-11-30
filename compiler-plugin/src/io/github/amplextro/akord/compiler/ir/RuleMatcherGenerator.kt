package io.github.amplextro.akord.compiler.ir

import io.github.amplextro.akord.compiler.fir.AkordNames
import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.backend.common.lower.DeclarationIrBuilder
import org.jetbrains.kotlin.ir.builders.IrBuilderWithScope
import org.jetbrains.kotlin.ir.builders.declarations.addValueParameter
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.irBlock
import org.jetbrains.kotlin.ir.builders.irBlockBody
import org.jetbrains.kotlin.ir.builders.irBoolean
import org.jetbrains.kotlin.ir.builders.irCall
import org.jetbrains.kotlin.ir.builders.irChar
import org.jetbrains.kotlin.ir.builders.irEquals
import org.jetbrains.kotlin.ir.builders.irGet
import org.jetbrains.kotlin.ir.builders.irGetObject
import org.jetbrains.kotlin.ir.builders.irIfThen
import org.jetbrains.kotlin.ir.builders.irIfThenElse
import org.jetbrains.kotlin.ir.builders.irInt
import org.jetbrains.kotlin.ir.builders.irReturn
import org.jetbrains.kotlin.ir.builders.irSet
import org.jetbrains.kotlin.ir.builders.irTemporary
import org.jetbrains.kotlin.ir.builders.irWhile
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrExpressionBody
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.symbols.IrClassifierSymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.isChar
import org.jetbrains.kotlin.ir.util.createDispatchReceiverParameterWithClassParent
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.name.Name

/**
 * 規則ごとに、その規則を直接判定する関数 `規則名$match(input: CharSequence, pos: Int, log: CaptureLog?): Int` を同じ object に足す。
 *
 * 戻り値はインタプリタ（runtime の `Matching.kt`）と同じ約束で、成功なら次の位置、失敗なら -1。
 * 本体は規則の本体の呼び出し木（`lit`、`+`、`or`、`many`…）を読んで、比較とループに展開する。
 * 別の規則の呼び出しはその規則の `$match` を呼ぶだけなので、遅延参照がなくても再帰する文法が書ける。
 *
 * キャプチャする規則（[CaptureTable]）は、マッチしたら [log] に範囲を積む。選択の前の選択肢や、繰り返しの最後の 1 回が
 * 失敗したら、その間に積んだ分を巻き戻す。先読みの中で積んだ分は、成否によらず巻き戻す（キャプチャしないので）。
 * `matches` は記録が要らないので null を渡す。null のときは runtime 側の `mark` / `reset` / `record` が何もしない。
 *
 * IR で足した関数は FIR からは見えないので、ユーザーのコードからは呼べない。呼ぶのは生成コードだけ。
 * 形がおかしい規則は checker がエラーにしていてここまで来ないので、読めない形に出会ったらプラグインのバグとして落とす。
 */
internal class RuleMatcherGenerator(
    private val context: IrPluginContext,
    private val capture: CaptureSymbols,
    private val captures: CaptureTable,
    private val matchAt: IrSimpleFunctionSymbol,
) {
    private val irBuiltIns = context.irBuiltIns
    private val intType = irBuiltIns.intType
    private val booleanType = irBuiltIns.booleanType
    private val unitType = irBuiltIns.unitType
    private val charSequence = CharSequenceSymbols(context)

    /** 規則 → その規則の `$match` 関数。 */
    private val matchers = mutableMapOf<IrSimpleFunction, IrSimpleFunction>()

    fun matcherOf(rule: IrSimpleFunction): IrSimpleFunction? = matchers[rule]

    fun generate(module: IrModuleFragment) {
        val rules = module.allClasses().flatMap { cls -> cls.functions.filter { it.isRule() } }
        // 規則どうしは互いに呼び合うので、先に全部の宣言を作ってから本体を入れる
        for (rule in rules) matchers[rule] = declareMatcher(rule)
        for (rule in rules) defineMatcher(rule, matchers.getValue(rule))
    }

    private fun declareMatcher(rule: IrSimpleFunction): IrSimpleFunction {
        val owner = rule.parentAsClass
        val matcher = context.irFactory.buildFun {
            startOffset = rule.startOffset
            endOffset = rule.endOffset
            origin = IrDeclarationOrigin.GeneratedByPlugin(Key)
            name = Name.identifier("${rule.name}\$match")
            returnType = intType
            // 規則を呼べるところからだけ呼べればいい。アクセスの検査は FIR 側で済んでいる
            visibility = rule.visibility
        }
        matcher.parent = owner
        // 作るだけで parameters には入らないので、自分で足す
        matcher.parameters += matcher.createDispatchReceiverParameterWithClassParent()
        matcher.addValueParameter(INPUT, irBuiltIns.charSequenceClass.owner.defaultType)
        matcher.addValueParameter(POS, intType)
        matcher.addValueParameter(LOG, capture.nullableLogType)
        owner.declarations.add(matcher)
        return matcher
    }

    private fun defineMatcher(rule: IrSimpleFunction, matcher: IrSimpleFunction) {
        val (input, pos, log) = matcher.regularParameters()
        val captureId = captures.idOf(rule)
        matcher.body = DeclarationIrBuilder(context, matcher.symbol, rule.startOffset, rule.endOffset).irBlockBody {
            // 長さは何度も見るので、最初に一度だけ取る
            val length = irTemporary(charSequence.length(this, irGet(input)), "length")
            val emitter = Emitter(input, length, log)
            val end = irTemporary(with(emitter) { emit(rule.ruleExpression(), pos) }, "end")
            if (captureId != null) {
                // 中の規則の記録より後に積まれるが、読むときに位置の順に並べ直す（CaptureLog.all）
                +irIfThen(unitType, not(less(irGet(end), irInt(0))), callLog(capture.record, log, irInt(captureId), irGet(pos), irGet(end)))
            }
            +irReturn(irGet(end))
        }
    }

    private fun IrSimpleFunction.ruleExpression(): IrExpression =
        ruleExpressionOrNull() ?: error("aKord: unexpected body of rule ${name}: $body")

    /**
     * 式 1 つ分の判定コードを組み立てる。どの式も「`pos` から試して、次の位置か -1 を返す Int の式」になる。
     *
     * 元の IR のノードは使い回さず（規則の本体はこのあと遅延参照に書き換えられる）、定数の値だけ読んで新しく組む。
     */
    private inner class Emitter(
        private val input: IrValueParameter,
        private val length: IrValueDeclaration,
        private val log: IrValueParameter,
    ) {

        fun IrBuilderWithScope.emit(rule: IrExpression, pos: IrValueDeclaration): IrExpression {
            val call = rule as? IrCall ?: error("aKord: unexpected grammar expression: $rule")
            val callee = call.symbol.owner
            if (callee.isRule()) {
                return if (callee in matchers) callMatcher(callee, pos) else callLibraryRule(callee, pos)
            }

            val args = call.arguments
            return when (callee.dslName()) {
                "lit" -> literal(readLiteral(args[0]), pos)
                "charIn" -> {
                    val range = args[0] as IrCall
                    charIn(range.arguments[0].constValue<Char>(), range.arguments[1].constValue<Char>(), pos)
                }
                "anyChar" -> irIfThenElse(intType, less(irGet(pos), irGet(length)), plus(irGet(pos), 1), fail())
                "eof" -> irIfThenElse(intType, irEquals(irGet(pos), irGet(length)), irGet(pos), fail())
                "plus" -> sequence(args[0]!!, args[1]!!, pos)
                "or" -> choice(args[0]!!, args[1]!!, pos)
                "many" -> repeat(args[0]!!, 0, null, pos)
                "some" -> repeat(args[0]!!, 1, null, pos)
                "opt" -> repeat(args[0]!!, 0, 1, pos)
                "times" -> {
                    val (min, max) = readRepeatCount(args[1]!!)
                    repeat(args[0]!!, min, max, pos)
                }
                "ahead" -> lookahead(args[0]!!, negated = false, pos)
                "notAhead" -> lookahead(args[0]!!, negated = true, pos)
                else -> error("aKord: unexpected call in a rule body: ${callee.name}")
            }
        }

        private fun IrBuilderWithScope.callMatcher(rule: IrSimpleFunction, pos: IrValueDeclaration): IrExpression =
            irCall(matchers.getValue(rule).symbol).apply {
                arguments[0] = irGetObject(rule.parentAsClass.symbol)
                arguments[1] = irGet(input)
                arguments[2] = irGet(pos)
                arguments[3] = irGet(log)
            }

        /**
         * 別モジュールの規則。判定関数は IR にしかなく見えないので、`Lib.rule().matchAt(input, pos)` でインタプリタに任せる。
         * ライブラリの規則の中にこの文法のキャプチャする規則が出てくることはないので、記録は渡さなくていい。
         */
        private fun IrBuilderWithScope.callLibraryRule(rule: IrSimpleFunction, pos: IrValueDeclaration): IrExpression =
            irCall(matchAt).apply {
                arguments[0] = irCall(rule.symbol).apply { arguments[0] = irGetObject(rule.parentAsClass.symbol) }
                arguments[1] = irGet(input)
                arguments[2] = irGet(pos)
            }

        /** `pos + n <= length && input[pos] == c0 && input[pos + 1] == c1 ...` なら `pos + n`。 */
        private fun IrBuilderWithScope.literal(text: String, pos: IrValueDeclaration): IrExpression {
            var condition = lessOrEqual(plus(irGet(pos), text.length), irGet(length))
            text.forEachIndexed { i, c ->
                condition = and(condition, irEquals(charAt(pos, i), irChar(c)))
            }
            return irIfThenElse(intType, condition, plus(irGet(pos), text.length), fail())
        }

        private fun IrBuilderWithScope.charIn(first: Char, last: Char, pos: IrValueDeclaration): IrExpression {
            val matched = irBlock(resultType = intType) {
                val c = irTemporary(charAt(pos, 0), "c")
                val inRange = and(lessOrEqual(irChar(first), irGet(c)), lessOrEqual(irGet(c), irChar(last)))
                +irIfThenElse(intType, inRange, plus(irGet(pos), 1), fail())
            }
            return irIfThenElse(intType, less(irGet(pos), irGet(length)), matched, fail())
        }

        private fun IrBuilderWithScope.sequence(first: IrExpression, second: IrExpression, pos: IrValueDeclaration) =
            irBlock(resultType = intType) {
                val next = irTemporary(emit(first, pos), "next")
                +irIfThenElse(intType, less(irGet(next), irInt(0)), fail(), emit(second, next))
            }

        /** 前から試して、最初に成功したものを使う。後ろは同じ位置からやり直す。 */
        private fun IrBuilderWithScope.choice(first: IrExpression, second: IrExpression, pos: IrValueDeclaration) =
            irBlock(resultType = intType) {
                val mark = irTemporary(callLog(capture.mark, log), "mark")
                val next = irTemporary(emit(first, pos), "next")
                val retry = irBlock(resultType = intType) {
                    +callLog(capture.reset, log, irGet(mark))
                    +emit(second, pos)
                }
                +irIfThenElse(intType, less(irGet(next), irInt(0)), retry, irGet(next))
            }

        private fun IrBuilderWithScope.lookahead(body: IrExpression, negated: Boolean, pos: IrValueDeclaration) =
            irBlock(resultType = intType) {
                val mark = irTemporary(callLog(capture.mark, log), "mark")
                val next = irTemporary(emit(body, pos), "next")
                +callLog(capture.reset, log, irGet(mark))
                val failed = less(irGet(next), irInt(0))
                +irIfThenElse(intType, if (negated) failed else not(failed), irGet(pos), fail())
            }

        /**
         * 取れるだけ取って、後戻りしない。インタプリタの `repeat` と同じ形にしている。
         *
         * 本体が何も消費せずに成功したら、そこで打ち切る（何度繰り返しても同じなので、下限までは取れたことにする）。
         * checker は空にマッチしうる `many` / `some` をエラーにするが、`opt` や回数指定ではありうるので外せない。
         * `break` を使わずに、続けるかどうかのフラグで回している。
         */
        private fun IrBuilderWithScope.repeat(body: IrExpression, min: Int, max: Int?, pos: IrValueDeclaration) =
            irBlock(resultType = intType) {
                val current = irTemporary(irGet(pos), "current", isMutable = true)
                val count = irTemporary(irInt(0), "count", isMutable = true)
                val going = irTemporary(irBoolean(true), "going", isMutable = true)
                val loop = irWhile()
                loop.condition = if (max == null) irGet(going) else and(irGet(going), less(irGet(count), irInt(max)))
                loop.body = irBlock(resultType = unitType) {
                    val mark = irTemporary(callLog(capture.mark, log), "mark")
                    val next = irTemporary(emit(body, current), "next")
                    val failed = irBlock(resultType = unitType) {
                        +callLog(capture.reset, log, irGet(mark))
                        +irSet(going, irBoolean(false))
                    }
                    val stop = irBlock(resultType = unitType) {
                        +irIfThen(unitType, less(irGet(count), irInt(min)), irSet(count, irInt(min)))
                        +irSet(going, irBoolean(false))
                    }
                    val advance = irBlock(resultType = unitType) {
                        +irSet(current, irGet(next))
                        +irSet(count, plus(irGet(count), 1))
                    }
                    +irIfThenElse(
                        unitType,
                        less(irGet(next), irInt(0)),
                        failed,
                        irIfThenElse(unitType, irEquals(irGet(next), irGet(current)), stop, advance),
                    )
                }
                +loop
                +irIfThenElse(intType, less(irGet(count), irInt(min)), fail(), irGet(current))
            }

        private fun IrBuilderWithScope.charAt(pos: IrValueDeclaration, offset: Int): IrExpression =
            charSequence.get(this, irGet(input), if (offset == 0) irGet(pos) else plus(irGet(pos), offset))

        private fun IrBuilderWithScope.fail(): IrExpression = irInt(FAIL)
    }

    /** runtime の `CaptureLog?.mark()` など。拡張関数なので受け取り側も arguments[0]。 */
    private fun IrBuilderWithScope.callLog(
        function: IrSimpleFunctionSymbol,
        log: IrValueDeclaration,
        vararg args: IrExpression,
    ): IrExpression = irCall(function).apply {
        arguments[0] = irGet(log)
        args.forEachIndexed { i, arg -> arguments[i + 1] = arg }
    }

    // 演算子。`&&` や `!` は FIR からは if 式として来るので、生成するコードもそれに合わせる

    private fun IrBuilderWithScope.and(a: IrExpression, b: IrExpression): IrExpression =
        irIfThenElse(booleanType, a, b, irBoolean(false))

    private fun IrBuilderWithScope.not(a: IrExpression): IrExpression =
        irIfThenElse(booleanType, a, irBoolean(false), irBoolean(true))

    private fun IrBuilderWithScope.plus(a: IrExpression, n: Int): IrExpression =
        irCall(irBuiltIns.intPlusSymbol).apply {
            arguments[0] = a
            arguments[1] = irInt(n)
        }

    private fun IrBuilderWithScope.less(a: IrExpression, b: IrExpression): IrExpression =
        compare(irBuiltIns.lessFunByOperandType, a, b)

    private fun IrBuilderWithScope.lessOrEqual(a: IrExpression, b: IrExpression): IrExpression =
        compare(irBuiltIns.lessOrEqualFunByOperandType, a, b)

    private fun IrBuilderWithScope.compare(
        functions: Map<IrClassifierSymbol, IrSimpleFunctionSymbol>,
        a: IrExpression,
        b: IrExpression,
    ): IrExpression {
        val operandType = if (a.type.isChar()) irBuiltIns.charClass else irBuiltIns.intClass
        return irCall(functions.getValue(operandType)).apply {
            arguments[0] = a
            arguments[1] = b
        }
    }

    /** IR で「このプラグインが足した `$match`」を見分けるための印。 */
    data object Key : GeneratedDeclarationKey()

    private companion object {
        const val FAIL = -1
        val INPUT: Name = Name.identifier("input")
        val POS: Name = Name.identifier("pos")
        val LOG: Name = Name.identifier("log")
    }
}

/** dispatch receiver を除いた引数。`$match` は `(input, pos, log)`。 */
private fun IrSimpleFunction.regularParameters(): Triple<IrValueParameter, IrValueParameter, IrValueParameter> {
    val regular = parameters.filter { it.kind == IrParameterKind.Regular }
    return Triple(regular[0], regular[1], regular[2])
}

/** runtime の DSL 関数（`io.github.amplextro.akord` のトップレベル関数）なら、その名前。 */
internal fun IrSimpleFunction.dslName(): String? {
    val pkg = parent as? IrPackageFragment ?: return null
    return if (pkg.packageFqName == AkordNames.RULE.packageFqName) name.asString() else null
}

internal fun readLiteral(expr: IrExpression?): String = when (val value = (expr as? IrConst)?.value) {
    is Char -> value.toString()
    is String -> value
    else -> error("aKord: the argument of lit must be a literal: $expr")
}

/** `3` か `2..4`。checker が値の範囲まで確かめている。 */
internal fun readRepeatCount(expr: IrExpression): Pair<Int, Int> {
    if (expr is IrConst) return expr.constValue<Int>().let { it to it }
    val range = expr as? IrCall ?: error("aKord: unexpected repeat count: $expr")
    return range.arguments[0].constValue<Int>() to range.arguments[1].constValue<Int>()
}

internal inline fun <reified T> IrExpression?.constValue(): T =
    (this as? IrConst)?.value as? T ?: error("aKord: expected a ${T::class.simpleName} literal: $this")

/** `CharSequence.length` と `CharSequence.get(index)`。 */
internal class CharSequenceSymbols(context: IrPluginContext) {
    private val owner = context.irBuiltIns.charSequenceClass.owner
    private val lengthGetter = owner.declarations.filterIsInstance<IrProperty>().single { it.name.asString() == "length" }.getter!!
    private val getFunction = owner.functions.single { it.name.asString() == "get" }

    fun length(builder: IrBuilderWithScope, receiver: IrExpression): IrExpression =
        builder.irCall(lengthGetter.symbol).apply { arguments[0] = receiver }

    fun get(builder: IrBuilderWithScope, receiver: IrExpression, index: IrExpression): IrExpression =
        builder.irCall(getFunction.symbol).apply {
            arguments[0] = receiver
            arguments[1] = index
        }
}
