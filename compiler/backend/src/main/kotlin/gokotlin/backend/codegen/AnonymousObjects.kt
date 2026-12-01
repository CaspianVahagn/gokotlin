package gokotlin.backend.codegen

import gokotlin.backend.GoktOrigins
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/**
 * What the codegen needs from an anonymous object (S3-17, [GoktOrigins.ANONYMOUS_OBJECT]): the values of the enclosing function that its members
 * read ([captures], in the order of their first use: the struct fields its constructor sets), and what makes it unsupported ([problem]).
 */
class AnonymousAnalysis(val captures: List<IrValueDeclaration>, val problem: Pair<IrElement, String>?)

/**
 * Anonymous objects of the user's code (S3-17). A captured value is copied into a field at construction, so it is only right for a value that is
 * never assigned after the object is made: a parameter or a `val`. Reading a `var` (a later assignment would not reach the copy), `this` of an
 * enclosing class, or a local function is reported; so is an object that extends a class (only interfaces are supported).
 *
 * An object may make other objects in its members (`val inner = object { ... }`). Those are lifted too (see `LocalObjectLowering`), so their
 * reads are not in the tree of the object that makes them: the values they capture are read where they are made, so they are captures of it
 * as well, and their declarations are its own (they are not captured).
 */
object AnonymousObjects {
    fun isAnonymous(c: IrClass): Boolean = c.origin == GoktOrigins.ANONYMOUS_OBJECT

    fun analyze(c: IrClass): AnonymousAnalysis {
        val superProblem = c.superTypes.firstOrNull { t -> t.classFqName?.asString() != "kotlin.Any" && t.classOrNull?.takeIf { it.isBound }?.owner?.kind == ClassKind.CLASS }
        if (superProblem != null) return AnonymousAnalysis(emptyList(), c to "anonymous object that extends a class (S3-17 follow-up: only an interface is supported)")
        val own = Scan(c)
        val declared = HashSet<Any>(own.declared)
        val reads = ArrayList<Pair<IrElement, IrValueDeclaration>>(own.reads)
        fun gather(s: Scan) {
            for (n in s.nested) {
                val m = Scan(n)
                declared.addAll(m.declared)
                reads.addAll(m.reads)
                gather(m)
            }
        }
        gather(own)
        val problem = own.reads.firstNotNullOfOrNull { (at, d) ->
            when {
                d in declared -> null
                d is IrValueParameter && d.kind == IrParameterKind.DispatchReceiver -> at to "anonymous object that reads `this` of an enclosing class (S3-17 follow-up)"
                d is IrVariable && d.isVar -> at to "anonymous object that reads the `var` ${d.name} of the enclosing function (S3-17: a copy of a variable does not see its later assignments)"
                else -> null
            }
        } ?: own.calls.firstNotNullOfOrNull { (at, f) ->
            if (f in declared || f.parent !is IrFunction) null else at to "anonymous object that calls the local function ${f.name} of the enclosing function (S3-17 follow-up)"
        }
        val captures = reads.map { it.second }.filter { it !in declared }.distinct()
        return AnonymousAnalysis(captures, problem)
    }

    /** The reads and calls of one class's tree, its declarations, and the anonymous objects it makes (their trees are lifted, so they are listed). */
    private class Scan(c: IrClass) {
        val declared = HashSet<Any>()
        val reads = ArrayList<Pair<IrElement, IrValueDeclaration>>()
        val calls = ArrayList<Pair<IrElement, IrFunction>>()
        val nested = ArrayList<IrClass>()

        init {
            c.thisReceiver?.let { declared += it }
            c.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitVariable(declaration: IrVariable) { declared += declaration; super.visitVariable(declaration) }
                override fun visitValueParameter(declaration: IrValueParameter) { declared += declaration; super.visitValueParameter(declaration) }
                override fun visitSimpleFunction(declaration: IrSimpleFunction) { declared += declaration; super.visitSimpleFunction(declaration) }
                override fun visitGetValue(expression: IrGetValue) { reads.add(expression to expression.symbol.owner); super.visitGetValue(expression) }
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
