package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.ir.InternalSymbolFinderAPI
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * P-543: `m.keys`, `m.values` and `m.entries` are copies in Go (`rt.Values(m)`), which a call that only asks for the number of elements or for the first one does not need. Before every
 * inliner:
 *
 *     m.values.size, m.keys.isEmpty()    ->  m.size, m.isEmpty()
 *     m.entries.first() / .single()      ->  the function of a `Collection`, which walks the map (`entries` has the type `List` here, whose functions read it by index)
 */
class MapViewLowering : GoktLowering {
    @OptIn(InternalSymbolFinderAPI::class)
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val found = HashMap<String, IrSimpleFunctionSymbol?>()
        fun walking(name: String): IrSimpleFunctionSymbol? = found.getOrPut(name) {
            val all = ctx.irBuiltIns.symbolFinder.findFunctions(CallableId(FqName("kotlin.collections"), Name.identifier(name))).filter { it.owner.parameters.size == 1 && it.owner.typeParameters.size == 1 }
            fun on(cls: String) = all.firstOrNull { it.owner.parameters[0].type.classOrNull?.owner?.kotlinFqName?.asString() == "kotlin.collections.$cls" }
            on("Collection") ?: on("Iterable")
        }
        val rewriter = object : IrElementTransformerVoid() {
            override fun visitCall(expression: IrCall): IrExpression {
                expression.transformChildrenVoid(this)
                IterableSources.viewSize(expression)?.let { return it }
                val callee = expression.symbol.owner
                val name = callee.name.asString()
                if (name !in FIRSTS || callee.parameters.size != 1 || callee.typeParameters.size != 1 || (callee.parent as? IrPackageFragment)?.packageFqName?.asString() != "kotlin.collections") return expression
                if (expression.arguments[0]?.let(IterableSources::mapOfView) == null) return expression
                val target = walking(name)?.takeIf { it != expression.symbol } ?: return expression
                return IrCallImpl(expression.startOffset, expression.endOffset, expression.type, target, 1, expression.origin, null).also {
                    it.typeArguments[0] = expression.typeArguments[0]
                    it.arguments[0] = expression.arguments[0]
                }
            }
        }
        for (file in module.files) file.transformChildrenVoid(rewriter)
    }

    private companion object {
        val FIRSTS = setOf("first", "firstOrNull", "single")
    }
}
