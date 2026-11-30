package io.github.amplextro.akord.compiler.ir

import io.github.amplextro.akord.compiler.fir.AkordNames
import io.github.amplextro.akord.compiler.fir.CaptureChecker
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.isNullableString
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.util.constructors
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.isInterface

/** runtime の `CaptureLog` まわり。 */
internal class CaptureSymbols(
    val logClass: IrClassSymbol,
    val mark: IrSimpleFunctionSymbol,
    val reset: IrSimpleFunctionSymbol,
    val record: IrSimpleFunctionSymbol,
) {
    val nullableLogType: IrType = logClass.owner.defaultType.makeNullable()
    val constructor = logClass.owner.constructors.single { it.parameters.isEmpty() }

    /** `String` / `String?` / `List<String>` に対応する読み出し（`single` / `optional` / `all`）。 */
    fun readerFor(type: IrType): IrSimpleFunctionSymbol {
        val name = when {
            type.isNullableString() -> "optional"
            type.isListOfString() -> "all"
            else -> "single"
        }
        return logClass.owner.functions.single { it.name.asString() == name }.symbol
    }

    companion object {
        fun find(context: IrPluginContext): CaptureSymbols? {
            val finder = context.finderForBuiltins()
            return CaptureSymbols(
                logClass = finder.findClass(AkordNames.CAPTURE_LOG) ?: return null,
                mark = finder.findFunctions(AkordNames.CAPTURE_MARK).singleOrNull() ?: return null,
                reset = finder.findFunctions(AkordNames.CAPTURE_RESET).singleOrNull() ?: return null,
                record = finder.findFunctions(AkordNames.CAPTURE_RECORD).singleOrNull() ?: return null,
            )
        }
    }
}

private fun IrType.isListOfString(): Boolean = classFqName == StandardNames.FqNames.list

/**
 * キャプチャする規則の一覧。モジュールの中で規則ごとに番号を振る。
 *
 * 番号がモジュールの中で一意なので、別の文法の規則の記録が同じ記録に混ざっても取り違えない
 * （`@Start` は別の文法から呼ばれうる）。
 */
internal class CaptureTable {
    private val ids = LinkedHashMap<IrSimpleFunction, Int>()
    private val byGrammar = LinkedHashMap<IrClass, List<Pair<IrProperty, Int>>>()

    fun idOf(rule: IrSimpleFunction): Int? = ids[rule]

    /** [grammar] の `interface Match` のプロパティと、対応する規則の番号。 */
    fun capturesOf(grammar: IrClass): List<Pair<IrProperty, Int>> = byGrammar[grammar].orEmpty()

    /** [grammar] に `interface Match` があれば、そのプロパティに対応する規則に番号を振る。対応は checker が確かめ済み。 */
    fun register(grammar: IrClass) {
        val match = grammar.matchInterface() ?: return
        byGrammar[grammar] = match.declarations.filterIsInstance<IrProperty>().map { property ->
            val rule = grammar.functions.single { it.name == property.name && it.isRule() }
            property to ids.getOrPut(rule) { ids.size }
        }
    }
}

/** `@Grammar` の中の `interface Match`。 */
internal fun IrClass.matchInterface(): IrClass? =
    if (!hasAnnotation(AkordNames.GRAMMAR)) null
    else declarations.filterIsInstance<IrClass>().singleOrNull { it.name == CaptureChecker.MATCH_NAME && it.isInterface }
