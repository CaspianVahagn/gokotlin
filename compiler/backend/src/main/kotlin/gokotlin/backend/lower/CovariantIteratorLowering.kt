package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.codegen.StdlibMembers
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.InternalSymbolFinderAPI
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * P-699, P-722: an `iterator()` of an `Iterable<E>` whose result is narrower than `Iterator<E>`: an iterator class of the program, `ListIterator<E>` or another iterator of
 * the stdlib, or an iterator of a subtype of `E`. The Go method of `rt.Iterable[E]` is `Iterator() rt.Iterator[E]`, and Go has no covariant results, so the function (and
 * every override and inherited copy of it) is declared with `Iterator<E>`, and a call of it casts the result back (`r.Iterator().(*MyIterator)`). With elements of a
 * subtype of `E` the function returns the view `rt.WidenIterator` of its iterator, as any such conversion does, and a call peels it (`rt.Unwiden[*MyIterator](...)`,
 * `gokotlin.internal.unwiden`): a `for` over the class reads the iterator itself, only a use as the `Iterable<E>` reads through the view.
 */
class CovariantIteratorLowering : GoktLowering {
    @OptIn(InternalSymbolFinderAPI::class)
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val widened = HashMap<IrSimpleFunctionSymbol, IrType>() // lookups only
        val viewed = HashSet<IrSimpleFunctionSymbol>() // lookups only: the elements of the narrower result are of a subtype
        for (file in module.files) if (UserCode.isUser(file)) file.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitClass(declaration: IrClass) {
                for (f in declaration.declarations.filterIsInstance<IrSimpleFunction>()) {
                    val (result, narrower) = wider(f, declaration) ?: continue
                    widened[f.symbol] = result
                    if (narrower) viewed += f.symbol
                }
                visitElement(declaration)
            }
        })
        if (widened.isEmpty()) return
        val unwiden by lazy(LazyThreadSafetyMode.NONE) { ctx.irBuiltIns.symbolFinder.findFunctions(CallableId(FqName("gokotlin.internal"), Name.identifier("unwiden"))).single() }
        for ((symbol, result) in widened) symbol.owner.returnType = result
        for (file in module.files) if (UserCode.isUser(file)) file.transformChildrenVoid(object : IrElementTransformerVoid() {
            // the method value `r.Iterator` of Go returns the interface, not the class that the type of the reference names
            override fun visitFunctionReference(expression: IrFunctionReference): IrExpression {
                if (expression.symbol in widened) {
                    val at = expression.startOffset.coerceAtLeast(0)
                    val fe = file.fileEntry
                    val what = if (expression.type.lastArgument()?.classFqName?.asString()?.startsWith("kotlin.") == true) "narrower than the Iterator of its Iterable" else "an iterator class of its own"
                    ctx.diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(at) + 1, fe.getColumnNumber(at) + 1,
                        "unsupported: a reference to an iterator() whose result is $what (write the lambda `{ x.iterator() }`)"))
                }
                return super.visitFunctionReference(expression)
            }

            override fun visitCall(expression: IrCall): IrExpression {
                expression.transformChildrenVoid(this)
                val result = widened[expression.symbol] ?: return expression
                val written = expression.type
                // the type arguments of the receiver stand in both: `It<Int>` of an `R<Int>` is an `Iterator<Int>`
                val owner = expression.symbol.owner.parent as IrClass
                val receiver = expression.arguments.getOrNull(0)?.type as? IrSimpleType
                val map = HashMap<IrTypeParameterSymbol, IrType>()
                if (receiver?.classOrNull == owner.symbol) for ((i, p) in owner.typeParameters.withIndex()) (receiver.arguments.getOrNull(i) as? IrTypeProjection)?.type?.let { map[p.symbol] = it }
                expression.type = result.substitute(map)
                if (expression.symbol in viewed) return IrCallImpl(expression.startOffset, expression.endOffset, written, unwiden, 2, null, null).also {
                    it.typeArguments[0] = written
                    it.typeArguments[1] = expression.type
                    it.arguments[0] = expression
                }
                return IrTypeOperatorCallImpl(expression.startOffset, expression.endOffset, written, IrTypeOperator.IMPLICIT_CAST, written, expression)
            }
        })
    }

    /**
     * The `Iterator<E>` that [f], a member of [c], is declared with instead of its narrower result, and whether the elements of that result are of a subtype of `E`;
     * null when nothing changes.
     */
    private fun wider(f: IrSimpleFunction, c: IrClass): Pair<IrType, Boolean>? {
        if (f.name.asString() != "iterator" || !StdlibMembers.overridesIterator(f)) return null
        val result = f.returnType as? IrSimpleType ?: return null
        val cls = result.classOrNull?.takeIf { it.isBound }?.owner ?: return null
        val name = result.classFqName?.asString() ?: return null
        if (name.startsWith("kotlin.") && name !in STDLIB_ITERATORS) return null
        val element = argumentOf(c.defaultType, "kotlin.collections.Iterable") ?: return null
        val own = argumentOf(cls.defaultType.substitute(cls.typeParameters.map { it.symbol }.zip(result.arguments.map { (it as? IrTypeProjection)?.type ?: return null }).toMap()), "kotlin.collections.Iterator")
            ?: return null
        if (name == "kotlin.collections.Iterator" && own == element) return null
        val iterator = f.allOverridden().firstNotNullOfOrNull { o -> (o.returnType as? IrSimpleType)?.takeIf { it.classFqName?.asString() == "kotlin.collections.Iterator" }?.classOrNull } ?: return null
        return iterator.typeWith(element) to (own != element)
    }

    private fun IrType.lastArgument(): IrType? = ((this as? IrSimpleType)?.arguments?.lastOrNull() as? IrTypeProjection)?.type

    private companion object {
        /** The iterators of the stdlib that have a Go interface of rt (TypeMapper). */
        val STDLIB_ITERATORS = setOf("Iterator", "ListIterator", "MutableIterator", "MutableListIterator").map { "kotlin.collections.$it" }.toSet()
    }

    private fun IrSimpleFunction.allOverridden(): Sequence<IrSimpleFunction> = overriddenSymbols.asSequence().flatMap { sequenceOf(it.owner) + it.owner.allOverridden() }

    /** The type argument of the supertype [name] of [type], or of [type] itself. */
    private fun argumentOf(type: IrType, name: String): IrType? {
        val t = type as? IrSimpleType ?: return null
        val c = t.classOrNull?.takeIf { it.isBound }?.owner ?: return null
        if (t.classFqName?.asString() == name) return (t.arguments.singleOrNull() as? IrTypeProjection)?.type
        val map = HashMap<IrTypeParameterSymbol, IrType>()
        for ((i, p) in c.typeParameters.withIndex()) map[p.symbol] = (t.arguments.getOrNull(i) as? IrTypeProjection)?.type ?: return null
        return c.superTypes.firstNotNullOfOrNull { argumentOf(it.substitute(map), name) }
    }
}
