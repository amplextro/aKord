package io.github.amplextro.akord.compiler.ir

import io.github.amplextro.akord.compiler.fir.AkordNames
import io.github.amplextro.akord.compiler.fir.MatchesGenerator
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.backend.common.lower.DeclarationIrBuilder
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.builders.IrBuilderWithScope
import org.jetbrains.kotlin.ir.builders.declarations.addConstructor
import org.jetbrains.kotlin.ir.builders.declarations.addField
import org.jetbrains.kotlin.ir.builders.declarations.addGetter
import org.jetbrains.kotlin.ir.builders.declarations.addProperty
import org.jetbrains.kotlin.ir.builders.declarations.addValueParameter
import org.jetbrains.kotlin.ir.builders.declarations.buildClass
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.irBlockBody
import org.jetbrains.kotlin.ir.builders.irBoolean
import org.jetbrains.kotlin.ir.builders.irCall
import org.jetbrains.kotlin.ir.builders.irCallConstructor
import org.jetbrains.kotlin.ir.builders.irDelegatingConstructorCall
import org.jetbrains.kotlin.ir.builders.irGet
import org.jetbrains.kotlin.ir.builders.irGetField
import org.jetbrains.kotlin.ir.builders.irIfThen
import org.jetbrains.kotlin.ir.builders.irInt
import org.jetbrains.kotlin.ir.builders.irNotEquals
import org.jetbrains.kotlin.ir.builders.irNull
import org.jetbrains.kotlin.ir.builders.irReturn
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.builders.irString
import org.jetbrains.kotlin.ir.builders.irSetField
import org.jetbrains.kotlin.ir.builders.irTemporary
import org.jetbrains.kotlin.ir.builders.irVararg
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.impl.IrFunctionExpressionImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrInstanceInitializerCallImpl
import org.jetbrains.kotlin.ir.types.IrTypeSystemContextImpl
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.addFakeOverrides
import org.jetbrains.kotlin.ir.util.constructors
import org.jetbrains.kotlin.ir.util.createDispatchReceiverParameterWithClassParent
import org.jetbrains.kotlin.ir.util.createThisReceiverParameter
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames

/**
 * Fills in the body of the `matchEntire(input)` that [MatchesGenerator] declared, and adds `Match$Impl`,
 * the implementation class of `Match`.
 *
 * ```
 * val state = MatchState(recording = true)
 * if (start$match(input, 0, state) != input.length) return null
 * return Match$Impl(input, state, 0, state.finish())
 * ```
 *
 * `finish` turns what the matching left in the state into records that can be read (see `MatchState`), and returns how many
 * there are.
 *
 * `Match$Impl` is a view over the records `from` until `to` (indexes of records, not positions in the input). Each property
 * getter reads its own rule's part when the getter is called (capture strings that are never used are not built). The getter of
 * a nested one (`val uri: Uri.Match`) builds a `Uri.Match$Impl` for each match of the rule `uri`, over the records pushed inside
 * that match.
 *
 * It also builds the `Match$Impl` of other grammars, so all classes and constructors are prepared first, and the getters
 * are filled in after (2 passes). For the same reason the classes are public. They exist only in IR, so Kotlin code sees them
 * only as `Match`.
 *
 * A grammar that is not being compiled now (a library's, or one in a file that incremental compilation left alone) has no
 * implementation class that can be seen from here, so the grammar that nests its `Match` gets an implementation of its own.
 */
internal class MatchEntireGenerator(
    private val context: IrPluginContext,
    private val matchers: RuleMatcherGenerator,
    private val symbols: StateSymbols,
    private val captures: CaptureTable,
) : IrElementTransformerVoid() {
    private val irBuiltIns = context.irBuiltIns
    private val intType = irBuiltIns.intType
    private val charSequence = CharSequenceSymbols(context)
    private val charSequenceType = irBuiltIns.charSequenceClass.owner.defaultType
    private val stateType = symbols.stateType

    /** (The class it is placed in, the grammar) -> the `Match$Impl` of that grammar. */
    private val implementations = LinkedHashMap<Pair<IrClass, IrClass>, Implementation>()

    /** The module being compiled. Set by [generateImplementations]. */
    private lateinit var module: IrModuleFragment

    /**
     * Adds a `Match$Impl` to every grammar being compiled that has a `Match`. The body of `matchEntire` is filled in later,
     * in [visitSimpleFunction].
     *
     * Implementations for the nested `Match`es of other grammars (see the class comment) are built here too. They are placed in
     * the grammar that nests them, and not in one shared place: each file's output then holds everything its own code refers to.
     * With a shared place, incremental compilation of that one file would delete implementations that other files still use.
     */
    fun generateImplementations(module: IrModuleFragment) {
        this.module = module
        for (grammar in captures.grammars) {
            if (grammar.isInModule()) declareWithNested(holder = grammar, grammar)
        }
        for ((key, implementation) in implementations) {
            val entries = captures.capturesOf(key.second)
            // What is inside a match of these belongs to the nested `Match`, and the readers skip it (see `MatchState`)
            val nestedKeys = entries.filter { it.nested != null }.map { it.key }
            for (entry in entries) addCaptureProperty(implementation, entry, nestedKeys)
            implementation.cls.addFakeOverrides(IrTypeSystemContextImpl(irBuiltIns))
        }
    }

    /** Declares the implementation of [grammar] in [holder], and those of the grammars whose `Match` it nests. */
    private fun declareWithNested(holder: IrClass, grammar: IrClass) {
        // A `Match` can nest itself, directly or through others
        if ((holder to grammar) in implementations) return
        val match = grammar.matchInterface() ?: return
        implementations[holder to grammar] = declareImplementation(holder, match, implementationName(grammar, holder))
        for (nested in captures.capturesOf(grammar).mapNotNull { it.nested }) {
            declareWithNested(holderOf(nested, nestedIn = holder), nested)
        }
    }

    /** A grammar being compiled holds its own implementation. Any other one is held by the class that nests it. */
    private fun holderOf(grammar: IrClass, nestedIn: IrClass): IrClass = if (grammar.isInModule()) grammar else nestedIn

    override fun visitSimpleFunction(declaration: IrSimpleFunction): IrSimpleFunction {
        val origin = declaration.origin
        if (origin !is IrDeclarationOrigin.GeneratedByPlugin || origin.pluginKey != MatchesGenerator.MatchEntireKey) {
            return super.visitSimpleFunction(declaration) as IrSimpleFunction
        }
        val grammar = declaration.parentAsClass
        // When @Start is missing, the Match is malformed, and so on, the checker has already reported an error, so we never get here
        val start = grammar.functions.singleOrNull { it.hasAnnotation(AkordNames.START) } ?: return declaration
        val matcher = matchers.matcherOf(start) ?: return declaration
        val implementation = implementations[grammar to grammar] ?: return declaration
        val receiver = declaration.dispatchReceiverParameter ?: return declaration
        val input = declaration.parameters.single { it.kind == IrParameterKind.Regular }

        declaration.body = DeclarationIrBuilder(context, declaration.symbol).irBlockBody {
            val state = irTemporary(irCallConstructor(symbols.constructor.symbol, emptyList()).apply {
                arguments[0] = irBoolean(true) // Record captures
            }, "state")
            val length = irTemporary(charSequence.length(this, irGet(input)), "length")
            val end = irCall(matcher.symbol).apply {
                arguments[0] = irGet(receiver)
                arguments[1] = irGet(input)
                arguments[2] = irInt(0)
                arguments[3] = irGet(state)
            }
            +irIfThen(irBuiltIns.unitType, irNotEquals(end, irGet(length)), irReturn(irNull()))
            // Every record: all of them were pushed inside the match of the start rule
            val recorded = irCall(symbols.finish).apply { arguments[0] = irGet(state) }
            +irReturn(implementation.create(this, irGet(input), irGet(state), irInt(0), recorded))
        }
        return declaration
    }

    /**
     * `class Match$Impl(input: CharSequence, state: MatchState, from: Int, to: Int) : Match`. No properties yet.
     * `from` and `to` are a range of records.
     */
    private fun declareImplementation(holder: IrClass, match: IrClass, implName: Name): Implementation {
        val impl = context.irFactory.buildClass {
            name = implName
            kind = ClassKind.CLASS
            modality = Modality.FINAL
            visibility = DescriptorVisibilities.PUBLIC
            origin = IrDeclarationOrigin.GeneratedByPlugin(MatchesGenerator.MatchEntireKey)
        }
        impl.parent = holder
        holder.declarations.add(impl)
        impl.superTypes = listOf(match.defaultType)
        impl.createThisReceiverParameter()

        val fields = listOf(INPUT to charSequenceType, STATE to stateType, FROM to intType, TO to intType)
            .map { (name, type) -> impl.addField(name, type, DescriptorVisibilities.PRIVATE) }
        val constructor = impl.addConstructor {
            isPrimary = true
            returnType = impl.defaultType
        }
        val parameters = fields.map { constructor.addValueParameter(it.name, it.type) }
        constructor.body = DeclarationIrBuilder(context, constructor.symbol).irBlockBody {
            +irDelegatingConstructorCall(irBuiltIns.anyClass.owner.constructors.single())
            +IrInstanceInitializerCallImpl(startOffset, endOffset, impl.symbol, irBuiltIns.unitType)
            fields.zip(parameters).forEach { (field, parameter) ->
                +irSetField(irGet(impl.thisReceiver!!), field, irGet(parameter))
            }
        }
        return Implementation(impl, constructor, fields)
    }

    /**
     * `override val major: String get() = state.single(key, input, from, to, *nestedKeys)`.
     * For a nested one,
     * `override val uri: Uri.Match get() = state.nestedSingle(key, from, to, *nestedKeys) { s, e -> Uri.Match$Impl(input, state, s, e) }`.
     *
     * [nestedKeys] are the keys of all nested captures of this `Match`, the same for every property.
     */
    private fun addCaptureProperty(implementation: Implementation, entry: CaptureEntry, nestedKeys: List<String>) {
        val impl = implementation.cls
        val overridden = entry.property.getter!!
        val property = impl.addProperty {
            name = entry.property.name
            origin = impl.origin
        }
        property.overriddenSymbols = listOf(entry.property.symbol)
        val getter = property.addGetter {
            returnType = overridden.returnType
            origin = impl.origin
        }
        getter.overriddenSymbols = listOf(overridden.symbol)
        getter.parameters += getter.createDispatchReceiverParameterWithClassParent()
        val self = getter.dispatchReceiverParameter!!
        val (input, state, from, to) = implementation.fields

        getter.body = DeclarationIrBuilder(context, getter.symbol).irBlockBody {
            fun field(field: IrField) = irGetField(irGet(self), field)
            // Reading a nested one is generic (`nestedSingle<T>`), so give the call expression the concrete type too
            val read = irCall(symbols.readerFor(entry), overridden.returnType).apply {
                arguments[0] = field(state)
                arguments[1] = irString(entry.key)
                // The vararg parameter: always passed, also when empty
                val skipped = irVararg(irBuiltIns.stringType, nestedKeys.map { irString(it) })
                val nested = entry.nested
                if (nested == null) {
                    arguments[2] = field(input)
                    arguments[3] = field(from)
                    arguments[4] = field(to)
                    arguments[5] = skipped
                } else {
                    typeArguments[0] = entry.elementType
                    arguments[2] = field(from)
                    arguments[3] = field(to)
                    arguments[4] = skipped
                    val target = implementations.getValue(holderOf(nested, nestedIn = impl.parentAsClass) to nested)
                    arguments[5] = createLambda(getter, target, self, implementation)
                }
            }
            +irReturn(read)
        }
    }

    /**
     * `{ s: Int, e: Int -> Uri.Match$Impl(this.input, this.state, s, e) }`. `MatchState` calls it with the range of records
     * pushed inside one match.
     * Kotlin 2.4 has no helper for building lambdas, so it is built by hand.
     */
    private fun IrBuilderWithScope.createLambda(
        parent: IrSimpleFunction,
        target: Implementation,
        self: IrValueDeclaration,
        outer: Implementation,
    ): IrExpression {
        val resultType = target.cls.superTypes.single()
        val lambda = context.irFactory.buildFun {
            startOffset = this@createLambda.startOffset
            endOffset = this@createLambda.endOffset
            origin = IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA
            name = SpecialNames.ANONYMOUS
            visibility = DescriptorVisibilities.LOCAL
            returnType = resultType
        }
        lambda.parent = parent
        val start = lambda.addValueParameter(FROM, intType)
        val end = lambda.addValueParameter(TO, intType)
        lambda.body = DeclarationIrBuilder(context, lambda.symbol).irBlockBody {
            val (input, state) = outer.fields
            +irReturn(target.create(this, irGetField(irGet(self), input), irGetField(irGet(self), state), irGet(start), irGet(end)))
        }
        val type = irBuiltIns.functionN(2).typeWith(intType, intType, resultType)
        return IrFunctionExpressionImpl(startOffset, endOffset, type, lambda, IrStatementOrigin.LAMBDA)
    }

    /**
     * `Match$Impl` when placed in its own grammar. When another grammar's implementation is placed here,
     * the original grammar's name is included, like `lib_Uri$Match$Impl`.
     *
     * Two grammars can get the same name that way (`a.b_c.Uri` and `a.b.c_Uri`), so a name already used in [holder] gets a number.
     * Only code generated into [holder] refers to the class, so the name does not have to be the same in every compilation.
     */
    private fun implementationName(grammar: IrClass, holder: IrClass): Name {
        if (grammar == holder) return Name.identifier("Match\$Impl")
        val base = grammar.kotlinFqName.asString().replace('.', '_') + "\$Match\$Impl"
        val taken = holder.declarations.filterIsInstance<IrClass>().mapTo(HashSet()) { it.name.asString() }
        val name = generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base$it" }.first { it !in taken }
        return Name.identifier(name)
    }

    private fun IrClass.isInModule(): Boolean = fileOrNull?.module == module

    private class Implementation(val cls: IrClass, val constructor: IrConstructor, val fields: List<IrField>) {
        fun create(builder: IrBuilderWithScope, input: IrExpression, state: IrExpression, from: IrExpression, to: IrExpression) =
            builder.irCallConstructor(constructor.symbol, emptyList()).apply {
                arguments[0] = input
                arguments[1] = state
                arguments[2] = from
                arguments[3] = to
            }
    }

    private companion object {
        val INPUT: Name = Name.identifier("input")
        val STATE: Name = Name.identifier("state")
        val FROM: Name = Name.identifier("from")
        val TO: Name = Name.identifier("to")
    }
}
