// Compiler API differences for Kotlin 2.2.20 up to (not including) 2.3.0. compiler-plugin/build.gradle.kts picks the directory.
package io.github.amplextro.akord.compiler.ir

import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.builders.IrBuilder
import org.jetbrains.kotlin.ir.builders.irCallConstructor
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId

/** Looks up runtime and standard library declarations. There is no `finderForBuiltins` before 2.3.20. */
internal class SymbolFinder(private val context: IrPluginContext) {
    fun findClass(id: ClassId): IrClassSymbol? = context.referenceClass(id)
    fun findFunctions(id: CallableId): Collection<IrSimpleFunctionSymbol> = context.referenceFunctions(id)
}

/** An annotation call to [constructor], to add to a declaration. Annotations are plain constructor calls before 2.3.20. */
internal fun IrBuilder.compatAnnotation(constructor: IrConstructorSymbol): IrConstructorCall = irCallConstructor(constructor, emptyList())
