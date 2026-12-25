package gokotlin.backend.codegen

import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.HeaderDeclarations
import gokotlin.backend.VariantDemand
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrSpreadElement
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.expressions.IrWhileLoop
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.parentClassOrNull
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import java.util.IdentityHashMap

/**
 * Q51, P-507: which calls `f(*arr)` pass a copy (`slices.Clone(arr)...`) of the array. Kotlin always copies; Go's `f(arr...)` is the caller's own slice, which is the same
 * program as long as no body that may run writes to its `vararg` parameter or keeps it.
 *
 * **The bodies that may run** ([mayWrite]):
 * - a function that nothing overrides: its own. An inherited member (a fake override): the one of the class that declares it;
 * - an open, abstract or interface member: for each class of the program below the static class of the call the member that the class has, declared or inherited
 *   (`class B : A(), I` runs `A.f` for `I.f`), and each lambda or function that is converted to the `fun interface`; `super.f(*xs)` runs one body;
 * - a member that `I by b` makes hands its own array on, as in Kotlin: the bodies behind the call of `b`;
 * - when other code can add an override (a member of a library's class, and in the Go of a library or of an exported module a member that a user may override), not
 *   all bodies are known and the array is copied;
 * - a Go function or a stdlib function without a body: Go passes the slice, and so do we. The body of a library function is in the library's Go; its header records
 *   the answer ([ROLE]).
 *
 * **What a body does** ([keeps]) is conservative: only the reads that cannot pass the array on are known to be harmless, everything else (`xs[i] = v`, a store, a return,
 * an argument, a use in a lambda, a local function or an object, which may run later) counts. Harmless are `xs[i]`, `xs.size`, a `for` over it, an argument of a stdlib
 * function that gives a scalar or a new collection, `xs.asList()` used in one of these ways, a `val` that is one of them, and the spread `g(*xs)` into a function with
 * a body, a call that copies itself where `g` needs it.
 */
class VarargWrites(
    /** The files that Go is generated for. */
    private val files: List<IrFile>,
    private val header: HeaderDeclarations? = null,
    /** True when code outside [files] may override the members of their classes that it can see: the Go of a library, an export, a module without a `main`. */
    private val openWorld: Boolean = false,
    /** P-483: the functions ([VariantDemand.function]) that write in another selection of a program with `@file:GoBuild` files. */
    private val otherSelections: Set<String> = emptySet(),
) {
    private class Bodies {
        /** The declared functions of which one may run. */
        val functions = LinkedHashSet<IrSimpleFunction>()
        /** The function values converted to the `fun interface`, with the index of the array among their parameters. */
        val values = ArrayList<Pair<IrExpression, Int>>()
    }

    /** By a member with a `vararg`: what a call of it may run; lookups only. */
    private val below: IdentityHashMap<IrSimpleFunction, Bodies> by lazy(LazyThreadSafetyMode.NONE) { scan() }
    private val decided = IdentityHashMap<IrFunction, Boolean>() // lookups only
    private val kept = IdentityHashMap<IrFunction, Boolean>() // lookups only

    /** True when a call of [callee] may change or keep the array given to its `vararg` parameter; [superCall]: `super.f(..)`, which runs the body of the superclass. */
    fun mayWrite(callee: IrFunction, superCall: Boolean = false): Boolean {
        if (superCall && callee is IrSimpleFunction) return named(callee) || real(callee).any { runs(it, HashSet()) }
        return decided.getOrPut(callee) { named(callee) || mayRun(callee, HashSet()) }
    }

    /** For the header of a library ([ROLE]): the `vararg` parameter that the body of [f] itself writes to or keeps, or null. */
    fun writtenParameter(f: IrFunction): String? = vararg(f)?.takeIf { runs(f, HashSet()) }?.name?.asString()

    /** P-483: the functions of the files that may write, for the compile of another selection. */
    fun demand(): Set<String> = (VariantDemand.declarations(files) + header?.declarations.orEmpty().asSequence()).filterIsInstance<IrFunction>()
        .filter { vararg(it) != null && mayWrite(it) }.map(VariantDemand::function).toSet()

    private fun named(f: IrFunction): Boolean = otherSelections.isNotEmpty() && VariantDemand.function(f) in otherSelections

    /** [mayWrite] of a call through [callee]; [seen]: the functions on the way, which add nothing a second time (`I by b` of an object that is given to itself). */
    private fun mayRun(callee: IrFunction, seen: MutableSet<IrFunction>): Boolean {
        if (callee !is IrSimpleFunction) return runs(callee, seen)
        if (canBeOverriddenElsewhere(callee)) return true
        val all = below[callee]
        return real(callee).any { runs(it, seen) } || all != null && (all.functions.any { runs(it, seen) } || all.values.any { (f, i) -> valueKeeps(f, i) })
    }

    /** True when the body of the declared function [f] may write to its vararg or keep it. */
    private fun runs(f: IrFunction, seen: MutableSet<IrFunction>): Boolean {
        val param = vararg(f) ?: return false
        if (f.origin == IrDeclarationOrigin.DELEGATED_MEMBER) {
            if (!seen.add(f)) return false
            val target = delegate(f, param) ?: return true
            return mayRun(target, seen)
        }
        if (HeaderDeclarations.inHeader(f)) return header?.name(f, ROLE) != null
        val body = f.body ?: return false
        return kept.getOrPut(f) { keeps(body, param) }
    }

    /** The member that the body of [f], made for `I by b`, calls with its own array. */
    private fun delegate(f: IrFunction, param: IrValueParameter): IrFunction? {
        var target: IrFunction? = null
        f.body?.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitCall(expression: IrCall) {
                if (expression.arguments.any { (it as? IrGetValue)?.symbol == param.symbol }) target = expression.symbol.owner
                super.visitCall(expression)
            }
        })
        return target
    }

    /** True when a class that is not in [files] can override the member [f] of the static class of a call. */
    private fun canBeOverriddenElsewhere(f: IrSimpleFunction): Boolean {
        val c = f.parentClassOrNull ?: return false
        if (f.modality == Modality.FINAL || c.modality == Modality.FINAL || f.visibility == DescriptorVisibilities.PRIVATE) return false
        if (HeaderDeclarations.inHeader(c)) return true
        if (!openWorld) return false
        var x: IrClass? = c
        while (x != null) {
            if (x.visibility != DescriptorVisibilities.PUBLIC && x.visibility != DescriptorVisibilities.PROTECTED) return false
            x = x.parent as? IrClass
        }
        return f.visibility != DescriptorVisibilities.INTERNAL
    }

    /** The declared functions behind [f]: itself, or those a fake override stands for. */
    private fun real(f: IrSimpleFunction): List<IrSimpleFunction> = if (!f.isFakeOverride) listOf(f) else f.overriddenSymbols.flatMap { real(it.owner) }

    private fun scan(): IdentityHashMap<IrSimpleFunction, Bodies> {
        val found = IdentityHashMap<IrSimpleFunction, Bodies>()
        fun above(f: IrSimpleFunction, seen: MutableSet<IrSimpleFunction>) { if (seen.add(f)) f.overriddenSymbols.forEach { above(it.owner, seen) } }
        for (file in files) file.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitClass(declaration: IrClass) {
                for (m in declaration.functions) {
                    if (vararg(m) == null) continue
                    val runs = real(m)
                    for (a in LinkedHashSet<IrSimpleFunction>().also { above(m, it) }) found.getOrPut(a) { Bodies() }.functions += runs
                }
                super.visitClass(declaration)
            }
            override fun visitTypeOperator(expression: IrTypeOperatorCall) {
                if (expression.operator == IrTypeOperator.SAM_CONVERSION) {
                    val method = expression.typeOperand.classOrNull?.owner?.functions?.singleOrNull { it.modality == Modality.ABSTRACT }
                    val at = method?.parameters?.filter { it.kind == IrParameterKind.Regular }?.indexOfFirst { it.varargElementType != null } ?: -1
                    if (at >= 0) for (a in LinkedHashSet<IrSimpleFunction>().also { above(method!!, it) }) found.getOrPut(a) { Bodies() }.values += expression.argument to at
                }
                super.visitTypeOperator(expression)
            }
        }, null)
        return found
    }

    /** True when the function value [e], converted to a `fun interface` whose method has the `vararg` as its parameter [at], may write to that array or keep it. */
    private fun valueKeeps(e: IrExpression, at: Int): Boolean {
        val f = when (e) {
            is IrFunctionExpression -> e.function
            is IrFunctionReference -> e.symbol.owner.takeIf { !it.isInline && (it !is IrSimpleFunction || it.modality == Modality.FINAL && !it.isFakeOverride) } ?: return true
            else -> return true
        }
        val body = f.body ?: return true
        if (f.parameters.any { it.kind == IrParameterKind.ExtensionReceiver }) return true
        return keeps(body, f.parameters.filter { it.kind == IrParameterKind.Regular }.getOrNull(at) ?: return true)
    }

    private fun vararg(f: IrFunction): IrValueParameter? = f.parameters.firstOrNull { it.varargElementType != null }

    /** True when [body] uses the array [param] in another way than the harmless ones of the class comment. */
    private fun keeps(body: IrBody, param: IrValueParameter): Boolean {
        val tracked = HashSet<IrValueSymbol>().apply { add(param.symbol) }
        var keeps = false
        fun isTracked(e: IrElement?): Boolean = when (e) {
            is IrGetValue -> e.symbol in tracked
            is IrCall -> EmptyVarargs.isView(e) && isTracked(e.arguments[0])
            else -> false
        }
        body.acceptVoid(object : IrVisitorVoid() {
            /** Inside a lambda, a local function or a class: the code may run after the call. */
            var later = false

            override fun visitElement(element: IrElement) { if (!keeps) element.acceptChildren(this, null) }

            private fun nested(element: IrElement) {
                val before = later
                later = true
                visitElement(element)
                later = before
            }
            override fun visitFunction(declaration: IrFunction) = nested(declaration)
            override fun visitClass(declaration: IrClass) = nested(declaration)

            override fun visitVariable(declaration: IrVariable) {
                if (!later && !declaration.isVar && isTracked(declaration.initializer) && EmptyVarargs.nonNullSlice(declaration.type)) { tracked += declaration.symbol; return }
                super.visitVariable(declaration)
            }

            override fun visitWhileLoop(loop: IrWhileLoop) {
                if (!later && loop.origin in EmptyVarargs.RANGE_LOOPS && isTracked(loop.condition)) loop.body?.acceptVoid(this) else super.visitWhileLoop(loop)
            }

            override fun visitFunctionAccess(expression: IrFunctionAccessExpression) {
                if (later) return super.visitFunctionAccess(expression)
                val callee = expression.symbol.owner
                for ((i, a) in expression.arguments.withIndex()) {
                    if (a == null) continue
                    if (expression is IrCall && isTracked(a) && onlyReads(expression, i)) continue
                    if (a is IrVararg && (callee.body != null || HeaderDeclarations.inHeader(callee) || callee.parentClassOrNull?.let(::ofProgram) == true)) {
                        for (el in a.elements) if (!(el is IrSpreadElement && isTracked(el.expression))) el.acceptVoid(this)
                        continue
                    }
                    a.acceptVoid(this)
                }
            }

            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol in tracked) keeps = true }
        })
        return keeps
    }

    /** True when [c] is one of [files]' classes: a member without a body there is an abstract one. */
    private fun ofProgram(c: IrClass): Boolean = c.fileOrNull.let { it != null && it in fileSet }
    private val fileSet: Set<IrFile> by lazy(LazyThreadSafetyMode.NONE) { files.toHashSet() }

    /** True when the call [c] only reads the array it has as its argument [i], and gives no value that is or holds the array. */
    private fun onlyReads(c: IrCall, i: Int): Boolean {
        val callee = c.symbol.owner
        val kind = Builtins.classify(callee, c.arguments.size)
        if (kind is CalleeKind.ArrayOp) return i == 0 && kind.op != "set"
        // a function that changes its receiver gives Unit (`sort`, `fill`, `reverse`)
        return c.type.classFqName?.asString() != "kotlin.Unit" && !EmptyVarargs.changesPlace(c) && EmptyVarargs.harmlessArgument(c, callee, i)
    }

    companion object {
        /** The header role of a function or constructor whose body writes to its `vararg` parameter or keeps it: `writes=xs`. */
        const val ROLE = "writes"
    }
}
