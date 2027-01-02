package gokotlin.backend.lower

import gokotlin.backend.codegen.AnonymousObjects
import gokotlin.backend.VariantDemand
import gokotlin.backend.ExternalTests
import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.ProgramGenerics
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrTypeParametersContainer
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrVarargImpl
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.TypeRemapper
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.util.remapTypes
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.Name

/**
 * S1-06 default arguments at the call site (spec 03-core-language.md#functions--lambdas-s1-06--s1-09). fir2ir leaves a `null`
 * argument slot where a call omits a parameter that has a default; this pass puts a copy of the default expression there, so no
 * `$default` stub function exists (`DefaultArgumentStubGenerator` was evaluated and rejected: it produces exactly those stubs).
 *
 * - The copy reads the *call's* values for the parameters it mentions (`fun f(a: Int, b: Int = a * 2)`, `f(x)` becomes `f(x, x*2)`).
 * - Kotlin evaluates the passed arguments in order, then the defaults. Go evaluates `f(p(), d())` left to right, which differs when
 *   a default sits left of a passed argument (`f(1, c = z())` with a `b = y()` default). So when a default has any effect or
 *   reads global state (it contains a call) every passed argument that is not trivially pure moves into a temporary first, and
 *   a passed argument that a default reads and that is not a constant or a `val` read is moved too (it must not run twice).
 *   Temporaries go into an `ARGUMENTS_REORDERING_FOR_CALL` block, the shape fir2ir uses for named arguments, which the expression
 *   lowering turns into statements before the call.
 * - Every node of the copy gets the offsets of the call, so `//line` points at the call site, not at the declaration.
 * - P-230: at a call from another Kotlin package, a default that names a declaration Go does not export (`private`, `protected`, an anonymous object) is not
 *   copied: the call of an exported helper in the callee's package takes the copy's place ([DefaultArgHelpers]), with the reads of the parameters as its arguments,
 *   so the substitution and the evaluation order below treat it like any default that calls something.
 *
 * - P-390: the inliner has already inlined the calls of `inline` functions inside a default (the stdlib's, a `private inline fun` of the file), so a copy (and a
 *   P-230 helper's body) holds `IrReturnableBlock`s; this pass runs before [ReturnableBlocks], which lowers them in the function the copy landed in (its names
 *   decide the renames, so an inlined local cannot capture a variable of the call site).
 *
 * - P-476: an operand that stays in the call although one that Kotlin evaluates later moved into a temporary, or is a default to its left, moves too when that one may
 *   change it (`f(e(a), n, bump())` with a default that reads the third parameter).
 *
 * - P-551: the copy gets the type arguments of the call ([Rewriter.instantiate]): the default may name the type parameters of its declaration.
 *
 * - P-581: an anonymous object in a default reads the parameters and `this` through the arguments of its constructor call ([CapturedValues]), which are substituted in the copy.
 *
 * - Q581: a call through an override or an inherited member takes the default of the member that declares it.
 *
 * Named arguments need nothing here: fir2ir already evaluates them in source order into temporaries and passes them positionally.
 * A vararg parameter has no default; an omitted vararg stays `null` and means an empty list (IrToGo).
 */
class DefaultArgsLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val helpers = DefaultArgHelpers(ctx)
        val answers = CalleeAnswers()
        for (file in module.files) file.transformChildrenVoid(Rewriter(file, ctx, helpers, file, answers))
        // P-198d (ADR-0045 B'): a library compiled alone has no program calls; its demand names the defaults whose helper a program's calls need
        ctx.library?.let { library ->
            for ((callee, i) in library.resolve(ctx.diagnostics).defaults) {
                val file = callee.fileOrNull ?: continue
                helpers.ensure(callee, i, { f, helper -> helper.transformChildrenVoid(Rewriter(f, ctx, helpers, helper, answers)) }) { why ->
                    val p = callee.parameters[i]
                    val at = if (p.startOffset >= 0) p.startOffset else callee.startOffset
                    ctx.diagnostics.report(GoktDiagnostic(file.fileEntry.name, file.fileEntry.getLineNumber(at) + 1, file.fileEntry.getColumnNumber(at) + 1, why))
                }
            }
        }
        // P-483 (Q584): the calls that need a helper may be in a file of another selection than the one that writes the callee's file
        ctx.variantDemand?.defaults?.takeIf { it.isNotEmpty() }?.let { demanded ->
            for (callee in VariantDemand.declarations(module.files).filterIsInstance<IrFunction>().toList()) {
                for ((i, p) in callee.parameters.withIndex()) {
                    if (p.defaultValue == null || VariantDemand.default(callee, i) !in demanded) continue
                    helpers.ensure(callee, i, { f, helper -> helper.transformChildrenVoid(Rewriter(f, ctx, helpers, helper, answers)) }) {}
                }
            }
        }
        helpers.place()
    }

    private class Rewriter(private val file: IrFile, private val ctx: GoktContext, private val helpers: DefaultArgHelpers, start: IrDeclarationParent, private val answers: CalleeAnswers) : IrElementTransformerVoid() {
        private val kit = IrKit(ctx)
        private var parent: IrDeclarationParent = start
        private var depth = 0

        /** The [Effects] of the outermost function around the calls: what its lambdas and local functions assign. */
        private var effects: Lazy<Effects>? = null

        override fun visitFunction(declaration: IrFunction): IrStatement {
            val saved = parent
            val outer = effects
            parent = declaration
            if (outer == null) effects = lazy { Effects(declaration, answers) }
            try { return super.visitFunction(declaration) } finally { parent = saved; effects = outer }
        }

        override fun visitCall(expression: IrCall): IrExpression {
            expression.transformChildrenVoid(this)
            return fill(expression)
        }

        override fun visitConstructorCall(expression: IrConstructorCall): IrExpression {
            expression.transformChildrenVoid(this)
            return fill(expression)
        }

        override fun visitDelegatingConstructorCall(expression: IrDelegatingConstructorCall): IrExpression {
            expression.transformChildrenVoid(this)
            return fill(expression)
        }

        override fun visitEnumConstructorCall(expression: IrEnumConstructorCall): IrExpression {
            expression.transformChildrenVoid(this)
            return fill(expression)
        }

        private fun fill(call: IrFunctionAccessExpression): IrExpression {
            val callee = call.symbol.owner
            val params = callee.parameters
            if (call.arguments.size != params.size) return call
            val missing = params.indices.filter { call.arguments[it] == null && withDefault(callee, it) != null }
            if (missing.isEmpty()) return call
            if (depth >= MAX_DEPTH) {
                report(call, "default arguments of ${callee.name} nest too deeply (a default that calls its own function?)")
                return call
            }
            depth++
            try { return fillMissing(call, callee, missing) } finally { depth-- }
        }

        /**
         * The declaration whose parameter [i] has the default that a call of [callee] without this argument takes: [callee], or the member that it overrides or inherits
         * (an override has no defaults of its own in Kotlin), Q581. Null when there is none.
         */
        private fun withDefault(callee: IrFunction, i: Int): IrFunction? {
            if (callee.parameters[i].defaultValue != null) return callee
            for (o in (callee as? IrSimpleFunction)?.overriddenSymbols.orEmpty()) if (o.isBound && o.owner.parameters.size == callee.parameters.size) withDefault(o.owner, i)?.let { return it }
            return null
        }

        private fun fillMissing(call: IrFunctionAccessExpression, callee: IrFunction, missing: List<Int>): IrExpression {
            val params = callee.parameters
            val declaring = missing.associateWith { withDefault(callee, it)!! }
            val index = HashMap<IrValueSymbol, Int>() // lookups only
            for (f in declaring.values.toSet() + callee) f.parameters.forEachIndexed { i, p -> index[p.symbol] = i }

            // the defaults, copied and given the call's offsets; the parameters they mention are substituted below. P-230: a default that names a declaration Go does
            // not export is, at a call from another package, the call of its helper in the callee's package
            val copies = HashMap<Int, IrExpression>()
            for (i in missing) {
                val decl = declaring.getValue(i)
                val crossPackage = helpers.crossPackage(file, decl)
                val default = decl.parameters[i].defaultValue!!.expression
                // P-453: the helper that such a call needs would be a new declaration of the package under test: adding a test must not change the program's Go
                val under = decl.fileOrNull?.packageFqName?.asString()
                if (under != null && file.packageFqName.asString().let { ExternalTests.isExternal(it) && ExternalTests.base(it) == under } && helpers.hidden(decl, i, ctx.internalUnexported)) {
                    report(call, "this call leaves out the argument '${params[i].name.asString()}', whose default names a declaration that Go does not export to the external test package (@file:GoExternalTest): pass the argument, or remove the annotation")
                    return call
                }
                ownCapture(default)?.let { name ->
                    report(call, "this call leaves out the argument '${params[i].name.asString()}', whose default is an anonymous object that shares the variable `$name` of the default: pass the argument, or let the default call a function that makes the object")
                    return call
                }
                if (crossPackage && helpers.hidden(decl, i)) {
                    copies[i] = helpers.call(decl, i, call, { f, helper -> helper.transformChildrenVoid(Rewriter(f, ctx, helpers, helper, answers)) }) { report(call, it) } ?: return call
                    continue
                }
                val copy = default.deepCopyWithSymbols(parent)
                setOffsets(copy, call.startOffset, call.endOffset)
                instantiate(copy, call, decl)?.let { open ->
                    report(call, "this call leaves out the argument '${params[i].name.asString()}', whose default needs the type argument `${open.name}` of ${owner(open)}, which is not known at the call: pass the argument")
                    return call
                }
                // P-784: `fs: Array<() -> T> = arrayOf(f)` with `T = Unit`
                TypeMapper.instantiate(decl.parameters[i].type, typeArguments(call, decl)).takeIf { ProgramGenerics.arrayElement(it) != null && TypeMapper.hasUnitResult(it) }?.let { WiderClassArguments.make(copy, it, ctx) }
                copies[i] = copy
            }
            val impure = copies.values.any { hasCall(it) }
            val referenced = HashSet<Int>()
            for (copy in copies.values) referenced += mentioned(copy, index)
            // P-428: a default after a vararg may read it (`fun f(vararg xs: Int, n: Int = xs.size)`); a call without vararg elements has no argument there, so the
            // empty array is made at the call (and moves into a temporary below, as any vararg that a default reads)
            for (i in referenced) if (call.arguments[i] == null && params[i].varargElementType != null) call.arguments[i] = emptyVararg(call, callee, i) ?: return call

            // which operands move into temporaries
            val spill = LinkedHashSet<Int>()
            for (i in params.indices) {
                val arg = call.arguments[i]
                if (arg != null) {
                    if ((impure && !kit.isPure(arg)) || (i in referenced && !stable(arg))) spill += i
                } else if (i in copies && i in referenced && !stable(copies.getValue(i))) {
                    spill += i
                }
            }
            // a default that moves into a temporary runs after the passed arguments: they have to be in temporaries before it
            if (spill.any { call.arguments[it] == null }) {
                for (i in params.indices) if (call.arguments[i] != null && !kit.isPure(call.arguments[i]!!)) spill += i
            }

            keepOrder(call, copies, missing, spill)

            val temps = HashMap<Int, IrVariable>()
            val decls = ArrayList<IrStatement>()
            fun spillOf(i: Int, e: IrExpression) {
                val t = buildVariable(parent, e.startOffset, e.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, Name.identifier("_t"), e.type, isVar = false)
                t.initializer = e
                temps[i] = t
                decls += t
            }
            // provided arguments first (source order), then the defaults in declaration order
            val resolved = HashMap<Int, IrExpression>()
            for (i in params.indices) call.arguments[i]?.let { resolved[i] = it }
            fun valueOf(i: Int, at: IrElement): IrExpression? {
                temps[i]?.let { return IrGetValueImpl(at.startOffset, at.endOffset, it.type, it.symbol, null) }
                val e = resolved[i] ?: return null
                return if (i in referenced && (stable(e) || companionRead(e) != null)) e.deepCopyWithSymbols(parent) else e
            }
            for (i in params.indices) {
                val arg = call.arguments[i] ?: continue
                if (i !in spill) continue
                // the start of a companion whose own member is called stands in front of the call already, where the program can tell ([ConstructorStarts])
                val own = i == 0 && callee.let { it.parent === companionRead(arg)?.symbol?.owner && (it as? IrSimpleFunction)?.isFakeOverride != true }
                val companion = companionOperand(arg, started = own)
                if (companion == null) { spillOf(i, arg); continue }
                decls += companion.first
                resolved[i] = companion.second
            }
            for (i in missing) {
                val substituted = substitute(copies.getValue(i), index) { j -> valueOf(j, call) }
                val filled = substituted.transform(this, null) // defaults of the calls inside the default
                resolved[i] = filled
                if (i in spill) spillOf(i, filled)
            }

            for (i in params.indices) {
                if (i in missing || call.arguments[i] != null) {
                    val arg = if (i in temps) IrGetValueImpl(call.startOffset, call.endOffset, temps.getValue(i).type, temps.getValue(i).symbol, null) else resolved[i]
                    call.arguments[i] = arg
                }
            }
            if (decls.isEmpty()) return call
            val block = IrBlockImpl(call.startOffset, call.endOffset, call.type, IrStatementOrigin.ARGUMENTS_REORDERING_FOR_CALL)
            block.statements += decls
            block.statements += call
            return block
        }

        /**
         * P-476: adds to [spill] every operand that would be evaluated after one that Kotlin evaluates later and that may change it. The operands that are in no temporary are
         * evaluated in the call, in the order of the parameters: after all temporaries, and a passed argument after the defaults to its left. Decided from the operand
         * evaluated last to the first, since each temporary may need the ones before it.
         */
        private fun keepOrder(call: IrFunctionAccessExpression, copies: Map<Int, IrExpression>, missing: List<Int>, spill: MutableSet<Int>) {
            val passed = call.arguments.indices.filter { call.arguments[it] != null }
            if (spill.isEmpty() && (passed.isEmpty() || missing.isEmpty() || missing.first() > passed.last())) return
            val known = effects?.value ?: Effects(call, answers)
            var moved = 0 // what the temporaries after the operand read and do
            val inCall = HashMap<Int, Int>() // the defaults that stay in the call; lookups only
            for (i in (passed + missing).asReversed()) {
                val bits = known.of(call.arguments[i] ?: copies.getValue(i))
                val before = if (i in copies) moved else missing.fold(moved) { b, d -> if (d < i) b or (inCall[d] ?: 0) else b }
                // a local that an operand itself assigns (`f(n, ++n)`) is read before it
                if (i !in spill && (Effects.mustPrecede(bits, before) || (bits and Effects.VARIABLE != 0 && before and Effects.WRITES != 0))) spill += i
                if (i in spill) moved = moved or bits else if (i in copies) inCall[i] = bits
            }
        }

        /**
         * P-428: the empty vararg of parameter [i] of [callee] at [call], of the instantiated array type ([typeArguments]). Null after a diagnostic when the type still
         * mentions a type parameter of the callee or its class.
         */
        private fun emptyVararg(call: IrFunctionAccessExpression, callee: IrFunction, i: Int): IrVararg? {
            val p = callee.parameters[i]
            val tps = typeParameters(callee)
            val map = typeArguments(call, callee)
            fun inst(t: IrType) = if (map.isEmpty()) t else t.substitute(map)
            val type = inst(p.type)
            val elem = inst(p.varargElementType!!)
            if (mentions(type, tps.map { it.symbol }.filter { it !in map }.toSet())) {
                report(call, "call of ${callee.name} without elements for its vararg '${p.name}', which a default argument reads, and whose type is not known at the call (write the elements, or `*emptyArray()`)")
                return null
            }
            return IrVarargImpl(call.startOffset, call.endOffset, type, elem)
        }

        /** The type parameters that a declaration in [f] can name beside those around it: those of [f], of the class it makes, and of the class of its receiver. */
        private fun typeParameters(f: IrFunction): List<IrTypeParameter> =
            f.typeParameters + (if (f is IrConstructor) f.parentAsClass.typeParameters else emptyList()) + receiverClass(f)?.typeParameters.orEmpty()

        private fun receiverClass(f: IrFunction): IrClass? = f.dispatchReceiverParameter?.type?.classOrNull?.owner

        /**
         * P-551: what the type parameters of [decl] are at [call], a call of [decl] or of an override of it: the type arguments of the call name the function's type
         * parameters (a constructor's call names its class's first), those of the class of a member are the receiver's. One that is not known has no entry.
         */
        private fun typeArguments(call: IrFunctionAccessExpression, decl: IrFunction): Map<IrTypeParameterSymbol, IrType> {
            val map = HashMap<IrTypeParameterSymbol, IrType>() // lookups only
            val own = (if (decl is IrConstructor) decl.parentAsClass.typeParameters else emptyList()) + decl.typeParameters
            for ((k, tp) in own.withIndex()) call.typeArguments.getOrNull(k)?.let { map[tp.symbol] = it }
            val owner = receiverClass(decl) ?: return map
            val receiver = decl.parameters.indexOfFirst { it.kind == IrParameterKind.DispatchReceiver }
            val sup = call.arguments.getOrNull(receiver)?.type?.let { supertypeOf(it, owner) } as? IrSimpleType ?: return map
            for ((k, tp) in owner.typeParameters.withIndex()) (sup.arguments.getOrNull(k) as? IrTypeProjection)?.type?.let { map[tp.symbol] = it }
            return map
        }

        /**
         * P-551: the copy [e] of a default of [decl] names the type parameters of [decl], which mean nothing at [call]: `Z(xs)` of `z: P<B> = Z(xs)` is `Z<Int>(xs)` in
         * `yy(listOf(5))`. Returns a type parameter that [e] needs and that [call] does not tell, else null.
         */
        private fun instantiate(e: IrExpression, call: IrFunctionAccessExpression, decl: IrFunction): IrTypeParameter? {
            val tps = typeParameters(decl)
            if (tps.isEmpty()) return null
            val map = typeArguments(call, decl)
            val unknown = tps.filter { it.symbol !in map }
            var open: IrTypeParameter? = null
            e.remapTypes(object : TypeRemapper {
                override fun enterScope(irTypeParametersContainer: IrTypeParametersContainer) {}
                override fun leaveScope() {}
                override fun remapType(type: IrType): IrType {
                    if (open == null) open = unknown.firstOrNull { mentions(type, setOf(it.symbol)) }
                    return if (map.isEmpty()) type else type.substitute(map)
                }
            })
            return open
        }

        /**
         * The name of a `var` or a local function of the [default] itself that an anonymous object in it captures, or null. The values that an object captures are arguments of its
         * constructor call ([CapturedValues]) and are copied with it; what it shares is that of the function it was written in, which a copy of the default has another one of.
         */
        private fun ownCapture(default: IrExpression): String? {
            val own = HashSet<IrElement>() // lookups only
            val shared = ArrayList<IrDeclaration>()
            default.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (element is IrDeclaration) own += element; element.acceptChildren(this, null) }
                override fun visitConstructorCall(expression: IrConstructorCall) {
                    (expression.symbol.owner.parent as? IrClass)?.takeIf(AnonymousObjects::isAnonymous)?.let { c -> shared += AnonymousObjects.analyze(c).captures.filter { !AnonymousObjects.isPassed(it, c) } }
                    super.visitConstructorCall(expression)
                }
            }, null)
            return (shared.firstOrNull { it in own } as? IrDeclarationWithName)?.name?.asString()
        }

        private fun owner(decl: IrFunction): String = "`${if (decl is IrConstructor) (decl.parent as IrClass).name else decl.name}`"

        private fun owner(tp: IrTypeParameter): String = (tp.parent as? IrDeclarationWithName)?.let { "`${it.name}`" } ?: "the declaration"

        private fun mentions(t: IrType, tps: Set<IrTypeParameterSymbol>): Boolean =
            t is IrSimpleType && (t.classifier in tps || t.arguments.any { a -> a is IrTypeProjection && mentions(a.type, tps) })

        /** Constants and reads of a `val` / parameter / temporary: the same value however often and whenever they are evaluated. */
        private fun stable(e: IrExpression): Boolean = e is IrConst || kit.isStable(e) && e is IrGetValue

        /** Replaces the reads of parameters of the callee in [e] by [value] of that parameter. */
        private fun substitute(e: IrExpression, index: Map<IrValueSymbol, Int>, value: (Int) -> IrExpression?): IrExpression =
            e.transform(object : IrElementTransformerVoid() {
                override fun visitGetValue(expression: IrGetValue): IrExpression {
                    val i = index[expression.symbol] ?: return expression
                    return value(i) ?: expression
                }
            }, null)

        private fun mentioned(e: IrExpression, index: Map<IrValueSymbol, Int>): Set<Int> {
            val found = HashSet<Int>()
            e.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitGetValue(expression: IrGetValue) { index[expression.symbol]?.let { found += it } }
            }, null)
            return found
        }

        /** True when evaluating [e] may have an effect or read mutable state: anything but constants, reads and primitive operators. */
        private fun hasCall(e: IrExpression): Boolean {
            var found = false
            e.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
                override fun visitCall(expression: IrCall) {
                    val kind = Builtins.classify(expression.symbol.owner, expression.arguments.size)
                    if (kind is CalleeKind.Operator || kind is CalleeKind.Primitive || kind is CalleeKind.StringPlus) super.visitCall(expression) else found = true
                }
                override fun visitFunctionExpression(expression: IrFunctionExpression) {} // creating a closure runs nothing
            }, null)
            return found
        }

        private fun setOffsets(e: IrElement, start: Int, end: Int) {
            e.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) {
                    element.startOffset = start
                    element.endOffset = end
                    element.acceptChildren(this, null)
                }
            }, null)
        }

        private fun report(at: IrElement, message: String) {
            val fe = file.fileEntry
            val line = if (at.startOffset >= 0) fe.getLineNumber(at.startOffset) + 1 else 0
            val col = if (at.startOffset >= 0) fe.getColumnNumber(at.startOffset) + 1 else 0
            ctx.diagnostics.report(GoktDiagnostic(fe.name, line, col, "unsupported: $message"))
        }
    }

    private companion object {
        const val MAX_DEPTH = 16
    }
}
