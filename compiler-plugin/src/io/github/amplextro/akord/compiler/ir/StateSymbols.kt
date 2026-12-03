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
import org.jetbrains.kotlin.ir.types.typeOrNull
import org.jetbrains.kotlin.ir.util.constructors
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.isInterface
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.util.parentClassOrNull

/** Things around `MatchState` in runtime (the state of one matching run: capture records and memo). */
internal class StateSymbols(val stateClass: IrClassSymbol) {
    private val owner = stateClass.owner
    val stateType: IrType = owner.defaultType

    /** `MatchState(recording)` */
    val constructor = owner.constructors.single()

    val mark = member("mark")
    val reset = member("reset")
    val record = member("record")
    val recall = member("recall")
    val memoize = member("memoize")
    val finish = member("finish")

    private fun member(name: String): IrSimpleFunctionSymbol = owner.functions.single { it.name.asString() == name }.symbol

    /** Readers chosen by the shape of the type: `single` / `optional` / `all` for `String`, `nestedSingle` and so on for nested ones. */
    fun readerFor(capture: CaptureEntry): IrSimpleFunctionSymbol {
        val name = when (capture.kind) {
            CaptureKind.SINGLE -> "single"
            CaptureKind.OPTIONAL -> "optional"
            CaptureKind.LIST -> "all"
        }
        return member(if (capture.nested == null) name else "nested" + name.replaceFirstChar(Char::uppercase))
    }

    companion object {
        fun find(context: IrPluginContext): StateSymbols? =
            SymbolFinder(context).findClass(AkordNames.MATCH_STATE)?.let(::StateSymbols)
    }
}

internal enum class CaptureKind { SINGLE, OPTIONAL, LIST }

/**
 * One property of `Match`.
 *
 * @param key The record key: the fully qualified name of the capturing rule (`lib.Uri.authority`)
 * @param nested For a nested one, the grammar that owns that `Match`. null for `String`
 * @param elementType The element type (`String` or `Uri.Match`)
 */
internal class CaptureEntry(
    val property: IrProperty,
    val key: String,
    val kind: CaptureKind,
    val nested: IrClass?,
    val elementType: IrType,
)

/**
 * The list of captures. For each grammar with a `Match`, lists the properties and their record keys.
 *
 * A property name is the name of a rule in that grammar (by spec), so the key is determined by
 * "the grammar's fully qualified name + property name". For the `Match` of a library grammar, the key can be found
 * the same way as long as the interface is visible. So the implementation of a nested library `Match` can be built
 * on this side, without borrowing the library's implementation class.
 */
internal class CaptureTable {
    private val byGrammar = LinkedHashMap<IrClass, List<CaptureEntry>>()

    /** Grammars that have a `Match`: those of this module, and library ones reachable through nesting. */
    val grammars: Set<IrClass> get() = byGrammar.keys

    fun capturesOf(grammar: IrClass): List<CaptureEntry> = byGrammar[grammar].orEmpty()

    /** The record key if [rule] is captured. Only asked about rules of this module. */
    fun keyOf(rule: IrSimpleFunction): String? =
        capturesOf(rule.parentAsClass).firstOrNull { it.property.name == rule.name }?.key

    /** If [grammar] has an `interface Match`, registers its properties. Also follows the grammars it nests. */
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

/** The `interface Match` inside an `@Grammar`. */
internal fun IrClass.matchInterface(): IrClass? =
    if (!hasAnnotation(AkordNames.GRAMMAR)) null
    else declarations.filterIsInstance<IrClass>().singleOrNull { it.name == CaptureChecker.MATCH_NAME && it.isInterface }
