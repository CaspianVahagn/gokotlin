package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.ProgramGenerics
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.supertypeAs
import org.jetbrains.kotlin.ir.InternalSymbolFinderAPI
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.IrTypeSystemContextImpl
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * P-832: a `List<Nothing>`, the result of `xs.mapNotNull { null }`, is a list of every type in Kotlin and a `[]struct{}` in Go. Where it is the argument (or the receiver) of a call
 * whose parameter is a list of something else, it becomes that list, `gokotlin.internal.emptyAs<String>(e)`, before the inliners: they put an argument in the place of the parameter, and the
 * loop of `e + listOf("a")` would append the elements of a `[]struct{}`. Go could not infer the `T` of a generic function from it either. Every other place (a variable, a result, an
 * element) is converted where the Go is made, as any list with another element type.
 *
 * P-849: a `Set<Nothing>` (`map[struct{}]struct{}`) becomes `emptySetAs<String>(e)` in the same place; P-870: an `ArrayDeque<Nothing>` the list `emptyDequeAs<String>(e)`.
 *
 * P-877: any other `Iterable<Nothing>`, also an object of a class of the program, becomes the view `emptyIterableAs<String>(e)`: its `iterator()` may have an effect, so only the callee walks it.
 * P-885: so does a `Sequence<Nothing>` that an inline function takes, `emptySequenceAs<String>(e)`.
 */
class NothingElements : GoktLowering {
    @OptIn(InternalSymbolFinderAPI::class)
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        fun helper(name: String) = lazy { ctx.irBuiltIns.symbolFinder.findFunctions(CallableId(FqName("gokotlin.internal"), Name.identifier(name))).single() }
        val listHelper by helper("emptyAs")
        val setHelper by helper("emptySetAs")
        val dequeHelper by helper("emptyDequeAs")
        val iterableHelper by helper("emptyIterableAs")
        val sequenceHelper by helper("emptySequenceAs")
        val iterable = { iterableHelper.owner.returnType.classOrNull?.owner }
        val calls = WiderClassArguments.Calls(IrTypeSystemContextImpl(ctx.irBuiltIns))
        for (file in module.files) file.transformChildrenVoid(object : IrElementTransformerVoid() {
            override fun visitFunctionAccess(expression: IrFunctionAccessExpression): IrExpression {
                expression.transformChildrenVoid(this)
                val parameters = expression.symbol.owner.parameters
                fun takesNothing(i: Int): Boolean {
                    val given = expression.arguments[i]?.type?.takeIf { parameters[i].kind != IrParameterKind.DispatchReceiver } ?: return false
                    if (TypeMapper.isSequence(parameters[i].type)) return expression.symbol.owner.isInline && isSequenceOfNothing(given)
                    return elementType(parameters[i].type) != null && ofNothing(given, iterable)
                }
                if (parameters.indices.none(::takesNothing)) return expression
                val types = calls.substitution(expression) ?: return expression
                for ((i, p) in parameters.withIndex()) {
                    val a = expression.arguments[i]?.takeIf { takesNothing(i) } ?: continue
                    val element = elementType(p.type.substitute(types))?.takeIf { !it.isNothing() } ?: continue
                    val (made, by) = when {
                        TypeMapper.isSequence(a.type) -> sequenceHelper.owner.returnType.classOrNull!! to sequenceHelper
                        TypeMapper.isSet(a.type) -> ctx.irBuiltIns.setClass to setHelper
                        TypeMapper.isArrayDeque(a.type) -> ctx.irBuiltIns.listClass to dequeHelper
                        TypeMapper.isSliceViewOrNullable(a.type) || TypeMapper.isMutableListOrNullable(a.type) -> ctx.irBuiltIns.listClass to listHelper
                        else -> iterable()!!.symbol to iterableHelper
                    }
                    val type = made.typeWith(element).let { if (a.type.isMarkedNullable()) it.makeNullable() else it }
                    expression.arguments[i] = IrCallImpl(a.startOffset, a.endOffset, type, by, 1).also { it.typeArguments[0] = element; it.arguments[0] = a }
                }
                return expression
            }
        })
    }

    /** P-885: only for a parameter of an inline function, which its argument replaces; where the function is a Go call the sequence is converted at the argument. */
    private fun isSequenceOfNothing(t: IrType): Boolean = TypeMapper.isSequence(t) && elementType(t)?.isNothing() == true

    /** The element type of a parameter; a `SetLike<T>` is the receiver of the functions of sets (`s + "a"`). */
    private fun elementType(t: IrType): IrType? =
        IterableSources.elementType(t) ?: ((t as? IrSimpleType)?.arguments?.singleOrNull() as? IrTypeProjection)?.type.takeIf { t.classFqName?.asString().let { it == "kotlin.collections.SetLike" || it == "kotlin.sequences.Sequence" || it == "kotlin.collections.ArrayDeque" } }

    private fun ofNothing(t: IrType, iterable: () -> IrClass?): Boolean {
        if (TypeMapper.isSliceViewOrNullable(t) || TypeMapper.isSet(t) || TypeMapper.isArrayDeque(t)) return elementType(t)?.isNothing() == true
        return iterable()?.let { supertypeAs(t.makeNotNull(), it) }?.let { ProgramGenerics.argument(it, 0) }?.isNothing() == true
    }
}
