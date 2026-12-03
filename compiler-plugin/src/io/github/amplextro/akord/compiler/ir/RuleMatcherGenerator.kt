package io.github.amplextro.akord.compiler.ir

import io.github.amplextro.akord.compiler.fir.AkordNames
import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.backend.common.lower.DeclarationIrBuilder
import org.jetbrains.kotlin.ir.builders.IrBuilderWithScope
import org.jetbrains.kotlin.ir.builders.declarations.addValueParameter
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.irBlock
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.getAnnotation
import org.jetbrains.kotlin.ir.builders.irNotEquals
import org.jetbrains.kotlin.ir.builders.irNull
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.ir.util.constructors
import org.jetbrains.kotlin.ir.expressions.impl.IrGetEnumValueImpl
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.builders.irString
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
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.util.createDispatchReceiverParameterWithClassParent
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.name.Name

/**
 * For each rule, adds to the same object a function that matches that rule directly:
 * `ruleName$match(input: CharSequence, pos: Int, state: MatchState): Int`.
 *
 * The return value follows the same contract as the interpreter (`Matching.kt` in runtime): the next position on success, -1 on failure.
 * The body reads the call tree of the rule body (`lit`, `+`, `or`, `many`, ...) and expands it into comparisons and loops.
 * A call to another rule just calls that rule's `$match`, so recursive grammars work without lazy references.
 *
 * A capturing rule ([CaptureTable]) pushes its range onto the records when it matches. When an earlier alternative
 * of a choice, or the last iteration of a repetition, fails, what was pushed in the meantime is rolled back. What is pushed
 * inside a lookahead is always rolled back, whether it succeeds or not (lookaheads do not capture).
 * `matches` passes a state that does not record (`MatchState(recording = false)`). Then `record` does nothing.
 *
 * A memoized rule (`@Memoize`, `@Grammar(memoize = true)`, and so on) looks up `state.recall` on entry, and returns
 * the result if one is memoized. Otherwise it matches, and memoizes the result and the records pushed in the meantime
 * with `state.memoize`.
 *
 * Functions added in IR are not visible from FIR, so user code cannot call them. Only generated code calls them.
 * Malformed rules are reported as errors by the checker and never get here, so an unreadable shape is treated as a plugin bug
 * and fails hard.
 */
internal class RuleMatcherGenerator(
    private val context: IrPluginContext,
    private val symbols: StateSymbols,
    private val captures: CaptureTable,
    private val matchAt: IrSimpleFunctionSymbol,
) {
    private val irBuiltIns = context.irBuiltIns
    private val intType = irBuiltIns.intType
    private val booleanType = irBuiltIns.booleanType
    private val unitType = irBuiltIns.unitType
    private val charSequence = CharSequenceSymbols(context)

    /** Rule -> that rule's `$match` function. */
    private val matchers = mutableMapOf<IrSimpleFunction, IrSimpleFunction>()

    fun matcherOf(rule: IrSimpleFunction): IrSimpleFunction? = matchers[rule]

    fun generate(module: IrModuleFragment) {
        val rules = module.allClasses().flatMap { cls -> cls.functions.filter { it.isRule() } }
        // Rules call one another, so create all declarations first, then fill in the bodies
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
            // It only needs to be callable from where the rule is callable. Access checks are done on the FIR side
            visibility = rule.visibility
        }
        matcher.parent = owner
        // Creating it does not put it in parameters, so add it ourselves
        matcher.parameters += matcher.createDispatchReceiverParameterWithClassParent()
        matcher.addValueParameter(INPUT, irBuiltIns.charSequenceClass.owner.defaultType)
        matcher.addValueParameter(POS, intType)
        matcher.addValueParameter(STATE, symbols.stateType)
        owner.declarations.add(matcher)
        exposeToOtherModules(matcher)
        return matcher
    }

    /**
     * Puts this matcher function in the metadata, so that when another module uses this rule, the consumer's generated code
     * can call it directly.
     *
     * Once it is in the metadata, Kotlin code of library users can see it too. `@Deprecated(level = HIDDEN)` removes it from
     * resolution, and if it is visible anyway, `@AkordInternalApi` (opt-in required) stops it. Neither one keeps the consumer's IR
     * from looking it up.
     */
    private fun exposeToOtherModules(matcher: IrSimpleFunction) {
        val registrar = context.metadataDeclarationRegistrar
        registrar.registerFunctionAsMetadataVisible(matcher)
        val builder = DeclarationIrBuilder(context, matcher.symbol)
        val hidden = builder.compatAnnotation(hiddenSymbols.deprecatedConstructor).apply {
            arguments[0] = builder.irString("Generated by the aKord compiler plugin for code generated in other modules.")
            arguments[2] = IrGetEnumValueImpl(startOffset, endOffset, hiddenSymbols.levelType, hiddenSymbols.hiddenLevel)
        }
        val internal = builder.compatAnnotation(hiddenSymbols.internalApiConstructor)
        registrar.addMetadataVisibleAnnotationsToElement(matcher, hidden, internal)
    }

    private val hiddenSymbols by lazy { HiddenSymbols(context) }

    private fun defineMatcher(rule: IrSimpleFunction, matcher: IrSimpleFunction) {
        val (input, pos, state) = matcher.regularParameters()
        val captureKey = captures.keyOf(rule)
        val memoKey = if (rule.isMemoized()) rule.qualifiedName() else null
        matcher.body = DeclarationIrBuilder(context, matcher.symbol, rule.startOffset, rule.endOffset).irBlockBody {
            if (memoKey != null) {
                // If memoized, push the records pushed when the result was memoized (done inside recall) and return the result
                val recalled = irTemporary(callState(symbols.recall, state, irString(memoKey), irGet(pos)), "recalled")
                +irIfThen(unitType, irNotEquals(irGet(recalled), irInt(NOT_MEMOIZED)), irReturn(irGet(recalled)))
            }
            // Where this rule's records begin: the record remembers it, and the memo keeps everything from there
            val mark = if (memoKey == null && captureKey == null) null else irTemporary(callState(symbols.mark, state), "mark")
            // The length is read many times, so get it once at the start
            val length = irTemporary(charSequence.length(this, irGet(input)), "length")
            val emitter = Emitter(input, length, state)
            val end = irTemporary(with(emitter) { emit(rule.ruleExpression(), pos) }, "end")
            if (captureKey != null && mark != null) {
                // Pushed after the records of inner rules. With the mark, the record knows which ones those are (see MatchState)
                val record = callState(symbols.record, state, irString(captureKey), irGet(pos), irGet(end), irGet(mark))
                +irIfThen(unitType, not(less(irGet(end), irInt(0))), record)
            }
            if (memoKey != null && mark != null) {
                // Memoize failures (-1) too. A success keeps everything pushed since mark, including this rule's own record.
                // A failure keeps nothing: what the rule pushed before it failed is rolled back by whatever goes on (see Emitter)
                +callState(symbols.memoize, state, irString(memoKey), irGet(pos), irGet(end), irGet(mark))
            }
            +irReturn(irGet(end))
        }
    }

    /** Whether it has `@Memoize`, or is a rule inside `@Grammar(memoize = true)` / `@Ruleset(memoize = true)`. */
    private fun IrSimpleFunction.isMemoized(): Boolean {
        if (hasAnnotation(AkordNames.MEMOIZE)) return true
        val container = parentAsClass.getAnnotation(AkordNames.GRAMMAR.asSingleFqName())
            ?: parentAsClass.getAnnotation(AkordNames.RULESET.asSingleFqName())
        return (container?.arguments?.getOrNull(0) as? IrConst)?.value == true
    }

    /** The memo key. The fully qualified name of the rule, same as for captures. */
    private fun IrSimpleFunction.qualifiedName(): String = "${parentAsClass.kotlinFqName.asString()}.${name.asString()}"

    private fun IrSimpleFunction.ruleExpression(): IrExpression =
        ruleExpressionOrNull() ?: error("aKord: unexpected body of rule ${name}: $body")

    /**
     * Builds the matching code for one expression. Every expression becomes "an Int expression that tries from `pos` and
     * returns the next position or -1".
     *
     * Original IR nodes are not reused (the rule body is rewritten into lazy references afterwards); only constant values
     * are read, and new code is built.
     *
     * An expression that fails can leave behind the records pushed before it failed. Everything that goes on after a failure
     * (the next alternative of a choice, the end of a repetition, a lookahead) first resets the state to a mark taken before
     * the expression that failed; everything else passes the failure up. `MatchState.memoize` relies on this: a memoized
     * failure keeps no records, so a rule that fails from the memo leaves nothing where its first try left something. Code
     * that went on after a failure without resetting would capture differently depending on whether the memo was hit.
     */
    private inner class Emitter(
        private val input: IrValueParameter,
        private val length: IrValueDeclaration,
        private val state: IrValueParameter,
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
                arguments[3] = irGet(state)
            }

        /**
         * A rule from another module. Directly calls the matcher function that was put in the metadata when the library was
         * compiled ([exposeToOtherModules]).
         *
         * The records are passed as is. When a library grammar's `Match` is nested, the library rules record their part for
         * their own `Match`. Record keys are the fully qualified names of rules, so they do not collide with the records on this side.
         *
         * When the matcher function is not found, or its signature differs (compiled with another version of aKord, for example),
         * matching is left to the interpreter with `Lib.rule().matchAt(input, pos)`.
         */
        private fun IrBuilderWithScope.callLibraryRule(rule: IrSimpleFunction, pos: IrValueDeclaration): IrExpression {
            val owner = irGetObject(rule.parentAsClass.symbol)
            val matcher = rule.parentAsClass.functions.singleOrNull { it.isMatcherOf(rule) }
            if (matcher != null) {
                return irCall(matcher.symbol).apply {
                    arguments[0] = owner
                    arguments[1] = irGet(input)
                    arguments[2] = irGet(pos)
                    arguments[3] = irGet(state)
                }
            }
            return irCall(matchAt).apply {
                arguments[0] = irCall(rule.symbol).apply { arguments[0] = owner }
                arguments[1] = irGet(input)
                arguments[2] = irGet(pos)
            }
        }

        /** If `pos + n <= length && input[pos] == c0 && input[pos + 1] == c1 ...`, then `pos + n`. */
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

        /** Try from the front and use the first one that succeeds. Later ones start again from the same position. */
        private fun IrBuilderWithScope.choice(first: IrExpression, second: IrExpression, pos: IrValueDeclaration) =
            irBlock(resultType = intType) {
                val mark = irTemporary(callState(symbols.mark, state), "mark")
                val next = irTemporary(emit(first, pos), "next")
                val retry = irBlock(resultType = intType) {
                    +callState(symbols.reset, state, irGet(mark))
                    +emit(second, pos)
                }
                +irIfThenElse(intType, less(irGet(next), irInt(0)), retry, irGet(next))
            }

        private fun IrBuilderWithScope.lookahead(body: IrExpression, negated: Boolean, pos: IrValueDeclaration) =
            irBlock(resultType = intType) {
                val mark = irTemporary(callState(symbols.mark, state), "mark")
                val next = irTemporary(emit(body, pos), "next")
                +callState(symbols.reset, state, irGet(mark))
                val failed = less(irGet(next), irInt(0))
                +irIfThenElse(intType, if (negated) failed else not(failed), irGet(pos), fail())
            }

        /**
         * Takes as many as it can and does not backtrack. Same shape as `repeat` in the interpreter.
         *
         * If the body succeeds without consuming anything, stop there. Every further iteration would succeed the same way,
         * so the minimum count counts as reached. The checker reports `many` / `some` that can match empty as errors, but `opt` and
         * counted repetitions
         * can still do that, so this cannot be dropped. Instead of `break`, the loop runs on a flag that says whether to continue.
         */
        private fun IrBuilderWithScope.repeat(body: IrExpression, min: Int, max: Int?, pos: IrValueDeclaration) =
            irBlock(resultType = intType) {
                val current = irTemporary(irGet(pos), "current", isMutable = true)
                val count = irTemporary(irInt(0), "count", isMutable = true)
                val going = irTemporary(irBoolean(true), "going", isMutable = true)
                val loop = irWhile()
                loop.condition = if (max == null) irGet(going) else and(irGet(going), less(irGet(count), irInt(max)))
                loop.body = irBlock(resultType = unitType) {
                    val mark = irTemporary(callState(symbols.mark, state), "mark")
                    val next = irTemporary(emit(body, current), "next")
                    val failed = irBlock(resultType = unitType) {
                        +callState(symbols.reset, state, irGet(mark))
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

    /**
     * Whether this is the matcher function of [rule]: the name and the signature this plugin creates
     * (`(CharSequence, Int, MatchState): Int`) match.
     */
    private fun IrSimpleFunction.isMatcherOf(rule: IrSimpleFunction): Boolean {
        if (name.asString() != "${rule.name}\$match") return false
        // Types read from a library and built-in types are not always the same instance, so compare by class and nullability
        fun IrType.shape() = classFqName to isMarkedNullable()
        val actual = (listOf(returnType) + parameters.filter { it.kind == IrParameterKind.Regular }.map { it.type }).map { it.shape() }
        val expected = listOf(intType, irBuiltIns.charSequenceClass.owner.defaultType, intType, symbols.stateType).map { it.shape() }
        return actual == expected
    }

    /** Members of `MatchState` in runtime (`state.mark()` and so on). The receiver is arguments[0]. */
    private fun IrBuilderWithScope.callState(
        function: IrSimpleFunctionSymbol,
        state: IrValueDeclaration,
        vararg args: IrExpression,
    ): IrExpression = irCall(function).apply {
        arguments[0] = irGet(state)
        args.forEachIndexed { i, arg -> arguments[i + 1] = arg }
    }

    // Operators. `&&` and `!` come from FIR as if expressions, so the generated code follows that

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

    /** Key that lets IR recognize the `$match` added by this plugin. */
    data object Key : GeneratedDeclarationKey()

    private companion object {
        const val FAIL = -1

        /** Same value as `NOT_MEMOIZED` in runtime. Overlaps with neither success (0 or more) nor failure (-1). */
        const val NOT_MEMOIZED = -2
        val INPUT: Name = Name.identifier("input")
        val POS: Name = Name.identifier("pos")
        val STATE: Name = Name.identifier("state")
    }
}

/** Arguments without the dispatch receiver. For `$match`, `(input, pos, state)`. */
private fun IrSimpleFunction.regularParameters(): Triple<IrValueParameter, IrValueParameter, IrValueParameter> {
    val regular = parameters.filter { it.kind == IrParameterKind.Regular }
    return Triple(regular[0], regular[1], regular[2])
}

/** If this is a DSL function from runtime (a top-level function in `io.github.amplextro.akord`), its name. */
internal fun IrSimpleFunction.dslName(): String? {
    val pkg = parent as? IrPackageFragment ?: return null
    return if (pkg.packageFqName == AkordNames.RULE.packageFqName) name.asString() else null
}

internal fun readLiteral(expr: IrExpression?): String = when (val value = (expr as? IrConst)?.value) {
    is Char -> value.toString()
    is String -> value
    else -> error("aKord: the argument of lit must be a literal: $expr")
}

/** `3`, `2..4`, `2..<5`. The checker has already checked the value ranges. */
internal fun readRepeatCount(expr: IrExpression): Pair<Int, Int> {
    if (expr is IrConst) return expr.constValue<Int>().let { it to it }
    val range = expr as? IrCall ?: error("aKord: unexpected repeat count: $expr")
    val first = range.arguments[0].constValue<Int>()
    val end = range.arguments[1].constValue<Int>()
    return when (val name = range.symbol.owner.name.asString()) {
        "rangeTo" -> first to end
        "rangeUntil" -> first to end - 1
        else -> error("aKord: unexpected repeat count: $name")
    }
}

internal inline fun <reified T> IrExpression?.constValue(): T =
    (this as? IrConst)?.value as? T ?: error("aKord: expected a ${T::class.simpleName} literal: $this")

/** `CharSequence.length` and `CharSequence.get(index)`. */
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

/** Annotations that hide the matcher function from users. */
private class HiddenSymbols(context: IrPluginContext) {
    private val finder = SymbolFinder(context)
    private val deprecated = finder.findClass(StandardClassIds.Annotations.Deprecated)!!.owner
    private val level = finder.findClass(StandardClassIds.DeprecationLevel)!!.owner

    val deprecatedConstructor = deprecated.constructors.single().symbol
    val levelType = level.defaultType
    val hiddenLevel = level.declarations.filterIsInstance<IrEnumEntry>().single { it.name.asString() == "HIDDEN" }.symbol
    val internalApiConstructor = finder.findClass(AkordNames.INTERNAL_API)!!.owner.constructors.single().symbol
}
