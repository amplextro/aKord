package io.github.amplextro.akord.compiler.ir

import io.github.amplextro.akord.compiler.fir.AkordNames
import io.github.amplextro.akord.compiler.fir.MatchesGenerator
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.backend.common.lower.DeclarationIrBuilder
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.builders.declarations.addConstructor
import org.jetbrains.kotlin.ir.builders.declarations.addField
import org.jetbrains.kotlin.ir.builders.declarations.addGetter
import org.jetbrains.kotlin.ir.builders.declarations.addProperty
import org.jetbrains.kotlin.ir.builders.declarations.addValueParameter
import org.jetbrains.kotlin.ir.builders.declarations.buildClass
import org.jetbrains.kotlin.ir.builders.irBlockBody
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
import org.jetbrains.kotlin.ir.builders.irSetField
import org.jetbrains.kotlin.ir.builders.irTemporary
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.impl.IrInstanceInitializerCallImpl
import org.jetbrains.kotlin.ir.types.IrTypeSystemContextImpl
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

/**
 * [MatchesGenerator] が生やした `matchEntire(input)` に本体を入れる。
 *
 * ```
 * val log = CaptureLog()
 * if (start$match(input, 0, log) != input.length) return null
 * return Match$Impl(input, log)
 * ```
 *
 * `Match` の実装クラス `Match$Impl` も IR で足す。各プロパティの getter は、記録から自分の規則の分を読む
 * （型に合わせて `single` / `optional` / `all`）。読むのは getter が呼ばれたときなので、使わないキャプチャの文字列は作らない。
 * 実装クラスは IR にしかないので、ユーザーからは `Match` としてしか見えない。
 */
internal class MatchEntireGenerator(
    private val context: IrPluginContext,
    private val matchers: RuleMatcherGenerator,
    private val capture: CaptureSymbols,
    private val captures: CaptureTable,
) : IrElementTransformerVoid() {
    private val irBuiltIns = context.irBuiltIns
    private val charSequence = CharSequenceSymbols(context)
    private val charSequenceType = irBuiltIns.charSequenceClass.owner.defaultType
    private val logType = capture.logClass.owner.defaultType

    override fun visitSimpleFunction(declaration: IrSimpleFunction): IrSimpleFunction {
        val origin = declaration.origin
        if (origin !is IrDeclarationOrigin.GeneratedByPlugin || origin.pluginKey != MatchesGenerator.MatchEntireKey) {
            return super.visitSimpleFunction(declaration) as IrSimpleFunction
        }
        val grammar = declaration.parentAsClass
        // @Start がない、Match がおかしいなどのときは checker がエラーにしていて、ここまで来ない
        val start = grammar.functions.singleOrNull { it.hasAnnotation(AkordNames.START) } ?: return declaration
        val matcher = matchers.matcherOf(start) ?: return declaration
        val match = grammar.matchInterface() ?: return declaration
        val receiver = declaration.dispatchReceiverParameter ?: return declaration
        val input = declaration.parameters.single { it.kind == IrParameterKind.Regular }
        val impl = buildImplementation(grammar, match)

        declaration.body = DeclarationIrBuilder(context, declaration.symbol).irBlockBody {
            val log = irTemporary(irCallConstructor(capture.constructor.symbol, emptyList()), "log")
            val end = irCall(matcher.symbol).apply {
                arguments[0] = irGet(receiver)
                arguments[1] = irGet(input)
                arguments[2] = irInt(0)
                arguments[3] = irGet(log)
            }
            +irIfThen(irBuiltIns.unitType, irNotEquals(end, charSequence.length(this, irGet(input))), irReturn(irNull()))
            +irReturn(irCallConstructor(impl.constructors.single().symbol, emptyList()).apply {
                arguments[0] = irGet(input)
                arguments[1] = irGet(log)
            })
        }
        return declaration
    }

    /** `private class Match$Impl(input: CharSequence, log: CaptureLog) : Match` */
    private fun buildImplementation(grammar: IrClass, match: IrClass): IrClass {
        val impl = context.irFactory.buildClass {
            name = Name.identifier("Match\$Impl")
            kind = ClassKind.CLASS
            modality = Modality.FINAL
            visibility = DescriptorVisibilities.PRIVATE
            origin = IrDeclarationOrigin.GeneratedByPlugin(MatchesGenerator.MatchEntireKey)
        }
        impl.parent = grammar
        grammar.declarations.add(impl)
        impl.superTypes = listOf(match.defaultType)
        impl.createThisReceiverParameter()

        val inputField = impl.addField(INPUT, charSequenceType, DescriptorVisibilities.PRIVATE)
        val logField = impl.addField(LOG, logType, DescriptorVisibilities.PRIVATE)

        val constructor = impl.addConstructor {
            isPrimary = true
            returnType = impl.defaultType
        }
        val inputParameter = constructor.addValueParameter(INPUT, charSequenceType)
        val logParameter = constructor.addValueParameter(LOG, logType)
        constructor.body = DeclarationIrBuilder(context, constructor.symbol).irBlockBody {
            +irDelegatingConstructorCall(irBuiltIns.anyClass.owner.constructors.single())
            +IrInstanceInitializerCallImpl(startOffset, endOffset, impl.symbol, irBuiltIns.unitType)
            +irSetField(irGet(impl.thisReceiver!!), inputField, irGet(inputParameter))
            +irSetField(irGet(impl.thisReceiver!!), logField, irGet(logParameter))
        }

        for ((property, id) in captures.capturesOf(grammar)) {
            addCaptureProperty(impl, property, id, inputField, logField)
        }
        impl.addFakeOverrides(IrTypeSystemContextImpl(irBuiltIns))
        return impl
    }

    /** `override val major: String get() = log.single(id, input)` */
    private fun addCaptureProperty(impl: IrClass, property: IrProperty, id: Int, inputField: IrField, logField: IrField) {
        val overridden = property.getter!!
        val implProperty = impl.addProperty {
            name = property.name
            origin = impl.origin
        }
        implProperty.overriddenSymbols = listOf(property.symbol)
        val getter = implProperty.addGetter {
            returnType = overridden.returnType
            origin = impl.origin
        }
        getter.overriddenSymbols = listOf(overridden.symbol)
        getter.parameters += getter.createDispatchReceiverParameterWithClassParent()
        val self = getter.dispatchReceiverParameter!!
        getter.body = DeclarationIrBuilder(context, getter.symbol).irBlockBody {
            +irReturn(irCall(capture.readerFor(overridden.returnType)).apply {
                arguments[0] = irGetField(irGet(self), logField)
                arguments[1] = irInt(id)
                arguments[2] = irGetField(irGet(self), inputField)
            })
        }
    }

    private companion object {
        val INPUT: Name = Name.identifier("input")
        val LOG: Name = Name.identifier("log")
    }
}
