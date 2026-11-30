package io.github.amplextro.akord.compiler.ir

import io.github.amplextro.akord.compiler.fir.AkordNames
import io.github.amplextro.akord.compiler.fir.CaptureChecker
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.types.typeOrNull
import org.jetbrains.kotlin.ir.util.constructors
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.isInterface
import org.jetbrains.kotlin.ir.util.parentClassOrNull

/** runtime の `CaptureLog` まわり。 */
internal class CaptureSymbols(
    val logClass: IrClassSymbol,
    val mark: IrSimpleFunctionSymbol,
    val reset: IrSimpleFunctionSymbol,
    val record: IrSimpleFunctionSymbol,
) {
    val nullableLogType: IrType = logClass.owner.defaultType.makeNullable()
    val constructor = logClass.owner.constructors.single { it.parameters.isEmpty() }

    /** 型の形に合わせた読み出し。`String` なら `single` / `optional` / `all`、入れ子なら `nestedSingle` など。 */
    fun readerFor(capture: CaptureEntry): IrSimpleFunctionSymbol {
        val name = when (capture.kind) {
            CaptureKind.SINGLE -> "single"
            CaptureKind.OPTIONAL -> "optional"
            CaptureKind.LIST -> "all"
        }
        val qualified = if (capture.nested == null) name else "nested" + name.replaceFirstChar(Char::uppercase)
        return logClass.owner.functions.single { it.name.asString() == qualified }.symbol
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

internal enum class CaptureKind { SINGLE, OPTIONAL, LIST }

/**
 * `Match` のプロパティ 1 つ。
 *
 * @param id キャプチャする規則の番号
 * @param nested 入れ子なら、その `Match` を持つ文法。`String` なら null
 * @param elementType 要素の型（`String` か `Uri.Match`）
 */
internal class CaptureEntry(
    val property: IrProperty,
    val id: Int,
    val kind: CaptureKind,
    val nested: IrClass?,
    val elementType: IrType,
)

/**
 * キャプチャする規則の一覧。モジュールの中で規則ごとに番号を振る。
 *
 * 番号がモジュールの中で一意なので、別の文法の規則の記録が同じ記録に混ざっても取り違えない。
 * 入れ子の `Match` は、この混ざった記録を範囲で絞って読む。
 */
internal class CaptureTable {
    private val ids = LinkedHashMap<IrSimpleFunction, Int>()
    private val byGrammar = LinkedHashMap<IrClass, List<CaptureEntry>>()

    fun idOf(rule: IrSimpleFunction): Int? = ids[rule]

    /** `Match` を持つ文法。 */
    val grammars: Set<IrClass> get() = byGrammar.keys

    fun capturesOf(grammar: IrClass): List<CaptureEntry> = byGrammar[grammar].orEmpty()

    /** [grammar] に `interface Match` があれば、そのプロパティに対応する規則に番号を振る。対応は checker が確かめ済み。 */
    fun register(grammar: IrClass) {
        val match = grammar.matchInterface() ?: return
        byGrammar[grammar] = match.declarations.filterIsInstance<IrProperty>().map { property ->
            val rule = grammar.functions.single { it.name == property.name && it.isRule() }
            val type = property.getter!!.returnType
            val kind = when {
                type.classFqName == StandardNames.FqNames.list -> CaptureKind.LIST
                type.isMarkedNullable() -> CaptureKind.OPTIONAL
                else -> CaptureKind.SINGLE
            }
            val element = if (kind == CaptureKind.LIST) (type as IrSimpleType).arguments.single().typeOrNull!! else type.makeNotNull()
            val nested = element.classOrNull?.owner?.takeIf { it.name == CaptureChecker.MATCH_NAME }?.parentClassOrNull
            CaptureEntry(property, ids.getOrPut(rule) { ids.size }, kind, nested, element)
        }
    }
}

/** `@Grammar` の中の `interface Match`。 */
internal fun IrClass.matchInterface(): IrClass? =
    if (!hasAnnotation(AkordNames.GRAMMAR)) null
    else declarations.filterIsInstance<IrClass>().singleOrNull { it.name == CaptureChecker.MATCH_NAME && it.isInterface }
