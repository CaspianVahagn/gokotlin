package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktOrigins
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.UNDEFINED_OFFSET
import org.jetbrains.kotlin.ir.builders.declarations.IrValueParameterBuilder
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.declarations.buildValueParameter
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithVisibility
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.expressions.IrClassReference
import org.jetbrains.kotlin.ir.expressions.IrDeclarationReference
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrMemberAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetObjectValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrReturnImpl
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.IrTypeParameterRemapper
import org.jetbrains.kotlin.ir.util.copyTypeParameters
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.remapTypes
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * P-230: a default argument that names a declaration Go does not export, at a call from another Kotlin package (= another Go package).
 *
 * [DefaultArgsLowering] copies a default to the call site. Kotlin evaluates a default in the scope of its function, so it may name a `private` top-level declaration of
 * the function's file, or a `private` / `protected` member of its class; in Go those are unexported names of the callee's package, which a copy in another package
 * cannot name (`undefined: lib.defaultGreeting`). For such a default the call instead calls an exported function of the callee's package that evaluates it:
 *
 * ```
 * package lib; private val defaultGreeting = "hello"; fun greet(name: String, greeting: String = defaultGreeting)
 * // the helper, in lib, after `greet`:            func GreetDefaultGreeting() string { return defaultGreeting }
 * // the call greet("world") in package app:       lib.Greet("world", lib.GreetDefaultGreeting())
 * ```
 *
 * - **One helper per parameter**, made on the first call that needs it (cached), placed after the top-level declaration of the function (the function itself, or
 *   its class) once every file is lowered. Name: `<fun>Default<Param>` for a top-level function (`<Receiver>_` in front for an extension), `<Class>_<fun>Default<Param>`
 *   for a member, `New<Class>Default<Param>` for a constructor; public, so exported; a clash leaves the other declaration its name (GoNaming).
 * - **Parameters**: the parameters of the function that the default reads (an earlier parameter, the dispatch or extension receiver), in declaration order. The call
 *   passes the call's values for them, which are the same values a copy would read; the receiver of an `object` (or companion) member is not a parameter: the helper
 *   reads the object.
 * - **Evaluation order** is the copy's: the helper call takes the place of the copy in [DefaultArgsLowering], which already treats it as a default that runs code
 *   (the passed arguments go into temporaries before it when they are not pure).
 * - **Generics**: the type parameters of the class (member, constructor) and of the function are the helper's type parameters when the default or a parameter it
 *   reads mentions them; the call passes the call's type arguments, the class's taken from the receiver's type. A type parameter that cannot be resolved that way is
 *   reported (`null` result, the caller reports).
 * - **Same package**: never a helper, the default is copied as before.
 *
 * The helper's body is lowered by [DefaultArgsLowering] (its calls get their defaults) when it is made; the later passes see it as a plain top-level function, so
 * [ReturnableBlocks] lowers the inlined body of a `private inline fun` that the default calls there (P-390).
 */
internal class DefaultArgHelpers(private val ctx: GoktContext) {
    private val helpers = HashMap<IrValueParameter, IrSimpleFunction>() // lookups only
    private val pending = ArrayList<Triple<IrFile, IrDeclaration, IrSimpleFunction>>() // creation order

    /** True when [callee] is a declaration of the program in another Kotlin package than [callSite]. */
    fun crossPackage(callSite: IrFile, callee: IrFunction): Boolean {
        val f = callee.fileOrNull ?: return false
        return UserCode.isUser(f) && f.packageFqName != callSite.packageFqName
    }

    /**
     * True when the default of parameter [i] of [callee] names a declaration of the program, or mentions a class in a type, that Go does not export (`private`,
     * `protected`, local), itself or through the default of a call of its own package that it leaves out (which lowering it in its package copies in): the answer
     * does not depend on whether the callee's file was lowered before the call's.
     */
    fun hidden(callee: IrFunction, i: Int, internalHidden: Boolean = false): Boolean =
        Scan(callee.parameters[i].defaultValue!!.expression, callee.fileOrNull!!.packageFqName, hashSetOf(callee.parameters[i]), internalHidden).hidden

    /**
     * The call of the helper of parameter [i] of [callee] for [call]: its arguments are reads of the callee's own parameters, which [DefaultArgsLowering] replaces by
     * the call's values like it does in a copy. Null when a type argument of the helper cannot be found ([problem] says why).
     */
    fun call(callee: IrFunction, i: Int, call: IrFunctionAccessExpression, lower: (IrFile, IrSimpleFunction) -> Unit, problem: (String) -> Unit): IrExpression? {
        val param = callee.parameters[i]
        val helper = helpers[param] ?: make(callee, i, lower) ?: run { problem(cannot(callee, param, "it mentions a type parameter that is not one of the function or its class")); return null }
        val classTps = classTypeParameters(callee)
        val substitution = HashMap<IrTypeParameterSymbol, IrType>() // lookups only
        if (helper.typeParameters.isNotEmpty()) {
            val args = ArrayList<IrType>()
            if (classTps.isNotEmpty()) {
                val owner = callee.parent as IrClass
                if (callee is IrConstructor) {
                    for (k in classTps.indices) args += call.typeArguments.getOrNull(k) ?: run { problem(cannot(callee, param, "the call has no type argument for ${classTps[k].name}")); return null }
                } else {
                    val sup = call.arguments.getOrNull(0)?.type?.let { supertypeOf(it, owner) } as? IrSimpleType
                    for (k in classTps.indices) args += (sup?.arguments?.getOrNull(k) as? IrTypeProjection)?.type ?: run { problem(cannot(callee, param, "the type argument ${classTps[k].name} of the receiver is not known")); return null }
                }
            }
            val ownOffset = if (callee is IrConstructor) classTps.size else 0
            for (k in callee.typeParameters.indices) args += call.typeArguments.getOrNull(ownOffset + k) ?: run { problem(cannot(callee, param, "the call has no type argument for ${callee.typeParameters[k].name}")); return null }
            for ((k, tp) in (classTps + callee.typeParameters).withIndex()) substitution[tp.symbol] = args[k]
        }
        val type = if (substitution.isEmpty()) param.type else param.type.substitute(substitution)
        val result = IrCallImpl(call.startOffset, call.endOffset, type, helper.symbol, helper.typeParameters.size, null, null)
        if (helper.typeParameters.isNotEmpty()) for ((k, tp) in (classTps + callee.typeParameters).withIndex()) result.typeArguments[k] = substitution.getValue(tp.symbol)
        for ((k, j) in reads(callee, param).withIndex()) {
            val p = callee.parameters[j]
            result.arguments[k] = IrGetValueImpl(call.startOffset, call.endOffset, p.type, p.symbol, null)
        }
        return result
    }

    /**
     * P-198d: makes the helper of parameter [i] of [callee] unless it exists (a library-mode compile, for a program's calls that it does not see: [gokotlin.backend.LibraryMode]);
     * [problem] gets why it cannot be made.
     */
    fun ensure(callee: IrFunction, i: Int, lower: (IrFile, IrSimpleFunction) -> Unit, problem: (String) -> Unit) {
        val param = callee.parameters[i]
        if (helpers[param] == null && make(callee, i, lower) == null) problem(cannot(callee, param, "it mentions a type parameter that is not one of the function or its class"))
    }

    /** Puts every helper made after the top-level declaration of its function (in the order made), so the later passes and the naming see it. */
    fun place() {
        val last = HashMap<IrDeclaration, IrDeclaration>() // lookups only: the anchor -> the declaration the next helper goes after
        for ((file, anchor, helper) in pending) {
            val after = last[anchor] ?: anchor
            val at = file.declarations.indexOf(after)
            if (at < 0) file.declarations.add(helper) else file.declarations.add(at + 1, helper)
            last[anchor] = helper
        }
        pending.clear()
    }

    private fun cannot(callee: IrFunction, p: IrValueParameter, why: String): String =
        "the default argument of `${p.name}` of `${if (callee is IrConstructor) (callee.parent as IrClass).name else callee.name}` names a declaration that another package cannot see, and $why (make that declaration internal or public)"

    /** The indices of the parameters of [callee] that the default of [p] reads and the helper takes: every one but the receiver of an object. */
    private fun reads(callee: IrFunction, p: IrValueParameter): List<Int> {
        val read = HashSet<IrValueSymbol>()
        p.defaultValue!!.expression.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitGetValue(expression: IrGetValue) { read += expression.symbol }
        }, null)
        return callee.parameters.indices.filter { j -> callee.parameters[j].symbol in read && objectReceiver(callee.parameters[j]) == null }
    }

    /** The object (or companion) whose member has the dispatch receiver [p], or null. */
    private fun objectReceiver(p: IrValueParameter): IrClass? =
        if (p.kind == IrParameterKind.DispatchReceiver) p.type.classOrNull?.owner?.takeIf { it.kind == ClassKind.OBJECT } else null

    private fun classTypeParameters(callee: IrFunction): List<IrTypeParameter> {
        val owner = callee.parent as? IrClass ?: return emptyList()
        return if (callee is IrConstructor || callee.parameters.any { it.kind == IrParameterKind.DispatchReceiver }) owner.typeParameters else emptyList()
    }

    private fun make(callee: IrFunction, i: Int, lower: (IrFile, IrSimpleFunction) -> Unit): IrSimpleFunction? {
        val param = callee.parameters[i]
        val default = param.defaultValue!!.expression
        val file = callee.fileOrNull!!
        val reads = reads(callee, param)
        val classTps = classTypeParameters(callee)
        val tps = classTps + callee.typeParameters
        // which type parameters the helper needs: those the default, the parameters it reads and its result mention; one of another declaration cannot be resolved
        val scan = Scan(default, file.packageFqName, hashSetOf(param))
        val mentioned = HashSet<IrTypeParameterSymbol>(scan.typeParameters)
        for (j in reads) collectTypeParameters(callee.parameters[j].type, mentioned)
        collectTypeParameters(param.type, mentioned)
        val own = tps.map { it.symbol }.toSet()
        if (mentioned.any { it !in own }) return null
        val generic = mentioned.isNotEmpty()

        val start = if (default.startOffset != UNDEFINED_OFFSET) default.startOffset else callee.startOffset
        val end = if (default.startOffset != UNDEFINED_OFFSET) default.endOffset else callee.endOffset
        val helper = ctx.irBuiltIns.irFactory.buildFun {
            name = Name.identifier(helperName(callee, param))
            origin = GoktOrigins.DEFAULT_ARGUMENT
            visibility = DescriptorVisibilities.PUBLIC
            modality = Modality.FINAL
            returnType = param.type
            startOffset = start
            endOffset = end
        }
        helper.parent = file
        val typeMap = if (generic) tps.zip(helper.copyTypeParameters(tps, GoktOrigins.DEFAULT_ARGUMENT)).toMap() else emptyMap()

        val taken = HashSet<String>()
        for (j in reads) { val p = callee.parameters[j]; if (p.kind == IrParameterKind.Regular) taken += p.name.asString() }
        val newParams = HashMap<IrValueSymbol, IrValueParameter>() // lookups only
        for (j in reads) {
            val p = callee.parameters[j]
            val builder = IrValueParameterBuilder().also {
                it.name = if (p.kind == IrParameterKind.Regular) p.name else Name.identifier(receiverName(p, taken))
                it.type = p.type
                it.kind = IrParameterKind.Regular
                it.startOffset = p.startOffset
                it.endOffset = p.endOffset
                it.origin = IrDeclarationOrigin.DEFINED
            }
            newParams[p.symbol] = ctx.irBuiltIns.irFactory.buildValueParameter(builder, helper).also { helper.parameters += it }
        }
        val objects = callee.parameters.mapNotNull { p -> objectReceiver(p)?.let { p.symbol to it } }.toMap()

        val copy = default.deepCopyWithSymbols(helper).transform(object : IrElementTransformerVoid() {
            override fun visitGetValue(expression: IrGetValue): IrExpression {
                newParams[expression.symbol]?.let { return IrGetValueImpl(expression.startOffset, expression.endOffset, it.type, it.symbol, expression.origin) }
                objects[expression.symbol]?.let { return IrGetObjectValueImpl(expression.startOffset, expression.endOffset, it.defaultType, it.symbol) }
                return expression
            }
        }, null)
        val body = ctx.irBuiltIns.irFactory.createBlockBody(start, end)
        body.statements += IrReturnImpl(start, end, ctx.irBuiltIns.nothingType, helper.symbol, copy)
        helper.body = body
        if (generic) helper.remapTypes(IrTypeParameterRemapper(typeMap))

        helpers[param] = helper // before its body is lowered: a default that leads back here finds it
        ctx.defaultHelpers[param] = helper // P-198b: its Go name goes into a library header
        pending += Triple(file, topLevel(callee), helper)
        lower(file, helper)
        return helper
    }

    private fun topLevel(d: IrDeclaration): IrDeclaration {
        var cur = d
        while (true) cur = cur.parent as? IrDeclaration ?: return cur
    }

    /** `greetDefaultGreeting`, `Cart_bookDefaultPages` (extension), `Cart_addDefaultQty` (member), `newCartDefaultOwner` (constructor); exported by its visibility. */
    private fun helperName(callee: IrFunction, p: IrValueParameter): String {
        val suffix = "Default" + p.name.asString().replaceFirstChar { it.uppercaseChar() }
        val owner = callee.parent as? IrClass
        return when {
            callee is IrConstructor -> "new" + className(owner!!) + suffix
            owner != null -> className(owner) + "_" + callee.name.asString() + suffix
            else -> {
                val ext = callee.parameters.firstOrNull { it.kind == IrParameterKind.ExtensionReceiver }?.type?.classOrNull?.owner
                (if (ext != null) className(ext) + "_" else "") + callee.name.asString() + suffix
            }
        }
    }

    private fun className(c: IrClass): String {
        val outer = c.parent as? IrClass
        if (c.isCompanion && outer != null) return className(outer) + "Companion"
        return NestedClasses.path(c).joinToString("") { n -> n.replaceFirstChar { it.uppercaseChar() } }
    }

    /** A receiver becomes a parameter named after its class (`c` for a `Cart`), not one of the other parameters' names. */
    private fun receiverName(p: IrValueParameter, taken: MutableSet<String>): String {
        val base = p.type.classOrNull?.owner?.name?.asString()?.firstOrNull { it.isLetter() }?.lowercase() ?: "receiver"
        var n = base
        var k = 2
        while (!taken.add(n)) n = base + k++
        return n
    }

    private fun collectTypeParameters(t: IrType, into: MutableSet<IrTypeParameterSymbol>) {
        val st = t as? IrSimpleType ?: return
        (st.classifier as? IrTypeParameterSymbol)?.let { into += it }
        for (a in st.arguments) (a as? IrTypeProjection)?.type?.let { collectTypeParameters(it, into) }
    }

    /** The supertype of [t] that is an instance of [target], with the type arguments of [t] substituted along the way (as `Generics.supertypeOf`). */
    internal fun supertypeOf(t: IrType, target: IrClass): IrType? {
        val st = t as? IrSimpleType ?: return null
        (st.classifier.owner as? IrTypeParameter)?.let { tp -> for (b in tp.superTypes) supertypeOf(b, target)?.let { return it }; return null }
        val c = st.classOrNull?.takeIf { it.isBound }?.owner ?: return null
        if (c === target) return t
        val args = st.arguments.map { (it as? IrTypeProjection)?.type }
        val map = HashMap<IrTypeParameterSymbol, IrType>() // lookups only
        for ((k, p) in c.typeParameters.withIndex()) map[p.symbol] = args.getOrNull(k) ?: return null
        for (s in c.superTypes) supertypeOf(s.substitute(map), target)?.let { return it }
        return null
    }

    /**
     * One walk of a default expression: whether it names a declaration of the program that Go does not export ([hidden]), and the type parameters its types mention
     * that it does not declare itself ([typeParameters]). Declarations inside the expression (a lambda's parameters and locals, a local function) are its own. A call
     * of a function of [pkg] (the package of the default) that leaves out an argument brings in that default too ([visited] stops a cycle); one of another package
     * gets its own helper there when it needs one.
     */
    private class Scan(e: IrExpression, private val pkg: FqName, private val visited: MutableSet<IrValueParameter>, private val internalHidden: Boolean = false) {
        var hidden = false
        val typeParameters = HashSet<IrTypeParameterSymbol>()
        private val inside = HashSet<IrDeclaration>()

        init {
            e.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) {
                    if (element is IrDeclaration) inside += element
                    if (element is IrTypeParameter) inside += element
                    element.acceptChildren(this, null)
                }
            }, null)
            e.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) {
                    when (element) {
                        is IrExpression -> type(element.type)
                        is IrValueDeclaration -> type(element.type)
                        is IrFunction -> type(element.returnType)
                        else -> {}
                    }
                    when (element) {
                        is IrGetValue -> {} // a parameter of the function or a local of the expression
                        is IrDeclarationReference -> declaration(element.symbol.owner as? IrDeclaration)
                        else -> {}
                    }
                    if (element is IrMemberAccessExpression<*>) for (t in element.typeArguments) t?.let(::type)
                    if (element is IrTypeOperatorCall) type(element.typeOperand)
                    if (element is IrClassReference) type(element.classType)
                    if (element is IrFunctionAccessExpression) omitted(element)
                    element.acceptChildren(this, null)
                }
            }, null)
        }

        private fun omitted(call: IrFunctionAccessExpression) {
            val target = call.symbol.owner
            val file = target.fileOrNull ?: return
            if (hidden || file.packageFqName != pkg || !UserCode.isUser(file) || call.arguments.size != target.parameters.size) return
            for ((j, p) in target.parameters.withIndex()) {
                val default = p.defaultValue?.expression ?: continue
                if (call.arguments[j] != null || !visited.add(p)) continue
                if (Scan(default, pkg, visited, internalHidden).hidden) { hidden = true; return }
            }
        }

        private fun type(t: IrType) {
            val st = t as? IrSimpleType ?: return
            when (val owner = st.classifier.owner) {
                is IrClass -> declaration(owner)
                is IrTypeParameter -> if (owner !in inside) typeParameters += owner.symbol
                else -> {}
            }
            for (a in st.arguments) (a as? IrTypeProjection)?.type?.let(::type)
        }

        private fun declaration(d: IrDeclaration?) {
            if (d == null || hidden || d in inside) return
            val file = d.fileOrNull ?: return
            if (!UserCode.isUser(file)) return
            var cur: IrDeclaration? = d
            while (cur != null) {
                if (cur in inside) return
                val visibility = when (cur) {
                    is IrField -> cur.correspondingPropertySymbol?.owner?.visibility ?: cur.visibility
                    is IrDeclarationWithVisibility -> cur.visibility
                    else -> null
                }
                if (visibility != null && visibility != DescriptorVisibilities.PUBLIC && (visibility != DescriptorVisibilities.INTERNAL || internalHidden)) { hidden = true; return }
                cur = cur.parent as? IrDeclaration
            }
        }
    }
}
