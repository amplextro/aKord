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
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.parentAsClass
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
 * @param key 記録のキー。キャプチャする規則の完全修飾名（`lib.Uri.authority`）
 * @param nested 入れ子なら、その `Match` を持つ文法。`String` なら null
 * @param elementType 要素の型（`String` か `Uri.Match`）
 */
internal class CaptureEntry(
    val property: IrProperty,
    val key: String,
    val kind: CaptureKind,
    val nested: IrClass?,
    val elementType: IrType,
)

/**
 * キャプチャの一覧。`Match` を持つ文法ごとに、プロパティと記録のキーを並べる。
 *
 * プロパティ名はその文法の規則名（仕様）なので、キーは「文法の完全修飾名 + プロパティ名」で決まる。
 * ライブラリの文法の `Match` も、interface さえ見えれば同じやり方でキーが分かる。だから入れ子にしたライブラリの
 * `Match` の実装も、ライブラリの実装クラスを借りずにこちらで作れる。
 */
internal class CaptureTable {
    private val byGrammar = LinkedHashMap<IrClass, List<CaptureEntry>>()

    /** `Match` を持つ文法。このモジュールのものと、入れ子でたどれるライブラリのもの。 */
    val grammars: Set<IrClass> get() = byGrammar.keys

    fun capturesOf(grammar: IrClass): List<CaptureEntry> = byGrammar[grammar].orEmpty()

    /** [rule] をキャプチャするなら記録のキー。このモジュールの規則だけを聞かれる。 */
    fun keyOf(rule: IrSimpleFunction): String? =
        capturesOf(rule.parentAsClass).firstOrNull { it.property.name == rule.name }?.key

    /** [grammar] に `interface Match` があれば、そのプロパティを登録する。入れ子の先の文法もたどる。 */
    fun register(grammar: IrClass) {
        if (grammar in byGrammar) return
        val match = grammar.matchInterface() ?: return
        val entries = match.declarations.filterIsInstance<IrProperty>().map { property -> entryOf(grammar, property) }
        byGrammar[grammar] = entries
        entries.mapNotNull { it.nested }.forEach(::register)
    }

    private fun entryOf(grammar: IrClass, property: IrProperty): CaptureEntry {
        val type = property.getter!!.returnType
        val kind = when {
            type.classFqName == StandardNames.FqNames.list -> CaptureKind.LIST
            type.isMarkedNullable() -> CaptureKind.OPTIONAL
            else -> CaptureKind.SINGLE
        }
        val element = if (kind == CaptureKind.LIST) (type as IrSimpleType).arguments.single().typeOrNull!! else type.makeNotNull()
        val nested = element.classOrNull?.owner?.takeIf { it.name == CaptureChecker.MATCH_NAME }?.parentClassOrNull
        val key = "${grammar.kotlinFqName.asString()}.${property.name.asString()}"
        return CaptureEntry(property, key, kind, nested, element)
    }
}

/** `@Grammar` の中の `interface Match`。 */
internal fun IrClass.matchInterface(): IrClass? =
    if (!hasAnnotation(AkordNames.GRAMMAR)) null
    else declarations.filterIsInstance<IrClass>().singleOrNull { it.name == CaptureChecker.MATCH_NAME && it.isInterface }
