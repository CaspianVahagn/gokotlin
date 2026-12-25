package gokotlin.backend.codegen

import gokotlin.backend.GoktOrigins
import org.jetbrains.kotlin.ir.IrElement
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/**
 * What the codegen needs from an anonymous object (S3-17, [GoktOrigins.ANONYMOUS_OBJECT]): the values of the enclosing function that its members
 * read or assign ([captures], in the order of their first use: the struct fields its constructor sets), and what makes it unsupported ([problem]).
 */
class AnonymousAnalysis(val captures: List<IrDeclaration>, val problem: Pair<IrElement, String>?)

/**
 * Anonymous objects of the user's code (S3-17, S3-26). A captured value is a field set at construction: a parameter or a `val` is copied, a `var`
 * is shared by a pointer to the variable of the enclosing function (`*T`, so both sides see every assignment), `this` of an enclosing class is
 * the receiver (`outer`), and a local function is a Go func value. An object may extend a class (lowered as a named subclass, ADR-0002). `this` of an
 * enclosing *open* class is the struct pointer (`outer *XBase`, for the field reads) and its interface value `outer.self` (for virtual calls and `this`
 * as a value, S3-29); a generic open class is still reported.
 *
 * An object may make other objects in its members (`val inner = object { ... }`). Those are lifted too (see `LocalObjectLowering`), so their
 * reads are not in the tree of the object that makes them: the values they capture are read where they are made, so they are captures of it
 * as well, and their declarations are its own (they are not captured).
 */
object AnonymousObjects {
    fun isAnonymous(c: IrClass): Boolean = c.origin == GoktOrigins.ANONYMOUS_OBJECT

    fun analyze(c: IrClass): AnonymousAnalysis {
        val own = Scan(c)
        val declared = HashSet<Any>(own.declared)
        val reads = ArrayList<Pair<IrElement, IrValueDeclaration>>(own.reads)
        val calls = ArrayList<Pair<IrElement, IrFunction>>(own.calls)
        fun gather(s: Scan) {
            for (n in s.nested) {
                val m = Scan(n)
                declared.addAll(m.declared)
                reads.addAll(m.reads)
                calls.addAll(m.calls)
                gather(m)
            }
        }
        gather(own)
        val problem = own.reads.firstNotNullOfOrNull { (at, d) ->
            val outer = (d as? IrValueParameter)?.takeIf { it.kind == IrParameterKind.DispatchReceiver }?.let { (it.parent as? IrClass) ?: (it.parent as? IrFunction)?.parent as? IrClass }
            if (d !in declared && outer != null && TypeMapper.isOpenClass(outer) && outer.typeParameters.isNotEmpty()) at to "anonymous object that reads `this` of the generic open class ${outer.name} (its struct has type parameters, which an anonymous object cannot name yet)" else null
        }
        // P-510: the lifted class has no type parameters of its own, so its Go struct cannot name the ones around it
        val typeParameter = own.typeUses.firstOrNull { (_, tp) -> tp !in own.declared }?.let { (at, tp) ->
            at to "anonymous object that uses the type parameter `${tp.name}` of the enclosing ${if (tp.parent is IrClass) "class" else "function"} (its Go struct is a type of the file, which has no type parameters; write a class with a type parameter and pass it what the object reads)"
        }
        val locals = calls.map { it.second }.filter { f -> f !in declared && f.parent is IrFunction }
        val captures = (reads.map { it.second }.filter { it !in declared } + locals).distinct()
        return AnonymousAnalysis(captures, problem ?: typeParameter)
    }

    /** True for a captured `var`: the object holds a pointer to the variable of the enclosing function. */
    fun isShared(d: IrDeclaration): Boolean = d is IrVariable && d.isVar

    /** The reads and calls of one class's tree, its declarations, and the anonymous objects it makes (their trees are lifted, so they are listed). */
    private class Scan(c: IrClass) {
        val declared = HashSet<Any>()
        val reads = ArrayList<Pair<IrElement, IrValueDeclaration>>()
        val calls = ArrayList<Pair<IrElement, IrFunction>>()
        val nested = ArrayList<IrClass>()

        /** The type parameters in the types of the class, each with the element that has the type. */
        val typeUses = ArrayList<Pair<IrElement, IrTypeParameter>>()

        private fun type(at: IrElement, t: IrType?) {
            TypeMapper.typeParameter(t ?: return)?.let { typeUses += at to it }
            for (a in (t as? IrSimpleType)?.arguments.orEmpty()) type(at, (a as? IrTypeProjection)?.type)
        }

        init {
            c.thisReceiver?.let { declared += it }
            c.superTypes.forEach { type(c, it) }
            c.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitTypeParameter(declaration: IrTypeParameter) { declared += declaration; super.visitTypeParameter(declaration) }
                override fun visitExpression(expression: IrExpression) { type(expression, expression.type); super.visitExpression(expression) }
                override fun visitField(declaration: IrField) { type(declaration, declaration.type); super.visitField(declaration) }
                override fun visitVariable(declaration: IrVariable) { declared += declaration; type(declaration, declaration.type); super.visitVariable(declaration) }
                override fun visitValueParameter(declaration: IrValueParameter) { declared += declaration; type(declaration, declaration.type); super.visitValueParameter(declaration) }
                override fun visitSimpleFunction(declaration: IrSimpleFunction) { declared += declaration; type(declaration, declaration.returnType); super.visitSimpleFunction(declaration) }
                override fun visitGetValue(expression: IrGetValue) { reads.add(expression to expression.symbol.owner); type(expression, expression.symbol.owner.type); super.visitGetValue(expression) }
                // P-586: a member that only assigns a captured `var` needs the pointer to it as well
                override fun visitSetValue(expression: IrSetValue) { reads.add(expression to expression.symbol.owner); super.visitSetValue(expression) }
                override fun visitCall(expression: IrCall) { calls.add(expression to expression.symbol.owner); super.visitCall(expression) }
                override fun visitFunctionReference(expression: IrFunctionReference) { calls.add(expression to expression.symbol.owner); super.visitFunctionReference(expression) }
                override fun visitConstructorCall(expression: IrConstructorCall) {
                    (expression.symbol.owner.parent as? IrClass)?.takeIf { it !== c && isAnonymous(it) }?.let { nested.add(it) }
                    super.visitConstructorCall(expression)
                }
            }, null)
        }
    }
}
