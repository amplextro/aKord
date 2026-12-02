// Compiler API differences for Kotlin 2.3.20 up to (not including) 2.4.0. compiler-plugin/build.gradle.kts picks the directory.
package io.github.amplextro.akord.compiler.ir

import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.ir.builders.IrBuilder
import org.jetbrains.kotlin.ir.builders.irAnnotation
import org.jetbrains.kotlin.ir.expressions.IrAnnotation
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId

/** Looks up runtime and standard library declarations. */
internal class SymbolFinder(context: IrPluginContext) {
    private val finder = context.finderForBuiltins()
    fun findClass(id: ClassId): IrClassSymbol? = finder.findClass(id)
    fun findFunctions(id: CallableId): Collection<IrSimpleFunctionSymbol> = finder.findFunctions(id)
}

/** An annotation call to [constructor], to add to a declaration. */
internal fun IrBuilder.compatAnnotation(constructor: IrConstructorSymbol): IrAnnotation = irAnnotation(constructor)
