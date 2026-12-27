package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.StdlibMembers
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrPropertyReference
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.defaultType
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-724: a member whose result is `Nothing` and that overrides one with a result (`next(): Nothing` of an `Iterator<Int>`, a property too). Go has no `Nothing`, and a
 * method without a result implements no interface that wants one, so the function (and every inherited copy of it) is declared with the result of the member that it
 * overrides, as the class sees it: `func (x *It) Next() int { panic(...) }`. A call of it keeps the type `Nothing`. The result that a type argument makes `Nothing` or
 * `Unit` (`Iterator<Nothing>`) is Go's `struct{}`, so it is `Unit` here. A reference to such a member is reported: Go's method value has the result, the type does not.
 * A `toString`, `hashCode` or `equals` of `Any` with the result type `Nothing` is reported at its declaration (P-735).
 */
class NothingOverrideLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val results = LinkedHashMap<IrSimpleFunction, IrType>()
        for (file in module.files) if (UserCode.isUser(file)) file.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

            // P-735: `toString`, `hashCode` and `equals` of `Any`: the JVM does not override them with a member of the result type `Nothing`
            private fun reportAnyMember(f: IrSimpleFunction) {
                val name = f.name.asString()
                val declared = when (name) { "toString" -> "String"; "hashCode" -> "Int"; else -> "Boolean" }
                val offset = f.startOffset.coerceAtLeast(0)
                val fe = file.fileEntry
                ctx.diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(offset) + 1, fe.getColumnNumber(offset) + 1,
                    "unsupported: `$name` of the result type Nothing, which does not override the one of `Any` in JVM Kotlin (declare the result `$declared`, the body may still throw)"))
            }

            override fun visitClass(declaration: IrClass) {
                val members = declaration.declarations.flatMap { d ->
                    when (d) {
                        is IrSimpleFunction -> listOf(d)
                        is org.jetbrains.kotlin.ir.declarations.IrProperty -> listOfNotNull(d.getter)
                        else -> emptyList()
                    }
                }
                for (f in members) {
                    if (!TypeMapper.isNothing(f.returnType)) continue
                    if (!StdlibMembers.overridesAny(f)) result(f, declaration, ctx)?.let { results[f] = it }
                    else if (!f.isFakeOverride) reportAnyMember(f)
                }
                visitElement(declaration)
            }
        })
        if (results.isEmpty()) return
        // after the walk: [result] reads the declared results
        for ((f, result) in results) f.returnType = result
        val widened = results.keys.mapTo(HashSet<IrSimpleFunctionSymbol>()) { it.symbol } // lookups only
        for (file in module.files) if (UserCode.isUser(file)) file.transformChildrenVoid(object : IrElementTransformerVoid() {
            override fun visitFunctionReference(expression: IrFunctionReference): IrExpression {
                if (expression.symbol in widened) report(expression, "a function")
                return super.visitFunctionReference(expression)
            }

            override fun visitPropertyReference(expression: IrPropertyReference): IrExpression {
                if (expression.getter in widened) report(expression, "a property")
                return super.visitPropertyReference(expression)
            }

            private fun report(at: IrExpression, what: String) {
                val offset = at.startOffset.coerceAtLeast(0)
                val fe = file.fileEntry
                ctx.diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(offset) + 1, fe.getColumnNumber(offset) + 1,
                    "unsupported: a reference to $what of the result type Nothing that overrides one with a result (write a lambda that uses it, `{ x.member() }`)"))
            }
        })
    }

    /** The result that [f], a member of [c] of the result type `Nothing`, has in Go: that of the member it overrides first; null when that has none. */
    private fun result(f: IrSimpleFunction, c: IrClass, ctx: GoktContext): IrType? {
        var root = f
        // the member that declares a result: the chain of overrides of the result type `Nothing` above it has none yet
        while (TypeMapper.isNothing(root.returnType)) {
            val above = root.overriddenSymbols.map { it.owner }
            root = above.firstOrNull { !TypeMapper.isNothing(it.returnType) } ?: above.firstOrNull() ?: return null
        }
        val declared = root.returnType
        if (TypeMapper.isUnit(declared)) return null
        val owner = root.parent as? IrClass ?: return null
        val arguments = TypeMapper.supertypeArguments(c, owner) ?: return null
        val own = root.typeParameters.map { it.symbol }.zip(f.typeParameters.map { it.defaultType }).toMap()
        val seen = declared.substitute(arguments).substitute(own)
        return if (TypeMapper.isNothing(seen) || TypeMapper.isUnit(seen)) ctx.irBuiltIns.unitType else seen
    }
}
