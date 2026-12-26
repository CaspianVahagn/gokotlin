package gokotlin.backend.lower

import org.jetbrains.kotlin.ir.util.packageFqName
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.types.typeOrNull
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.backend.common.PreSerializationLoweringContext
import org.jetbrains.kotlin.backend.common.ir.PreSerializationSymbols
import org.jetbrains.kotlin.backend.common.ir.SharedVariablesManager
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.LanguageVersionSettingsImpl
import org.jetbrains.kotlin.config.LanguageVersion
import org.jetbrains.kotlin.config.ApiVersion
import org.jetbrains.kotlin.config.languageVersionSettings
import org.jetbrains.kotlin.diagnostics.impl.DiagnosticsCollectorImpl
import org.jetbrains.kotlin.ir.KtDiagnosticReporterWithImplicitIrBasedContext
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrInlinedFunctionBlock
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrRichFunctionReferenceImpl
import org.jetbrains.kotlin.ir.types.classOrFail
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.AbstractIrTypeSubstitutor
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.util.TypeRemapper
import org.jetbrains.kotlin.ir.types.defaultType
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.originalOfPreparedInlineFunctionCopy
import org.jetbrains.kotlin.ir.util.parentClassOrNull
import org.jetbrains.kotlin.ir.util.remapTypes
import org.jetbrains.kotlin.ir.util.isInlineParameter
import org.jetbrains.kotlin.ir.util.selectSAMOverriddenFunction
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.inline.FunctionInlining
import org.jetbrains.kotlin.ir.inline.InlineFunctionResolver
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.util.KotlinMangler

/**
 * S2-01: Kotlin's IR inliner (`ir.inline.FunctionInlining`) over the whole module. Stdlib and user code are one
 * `IrModuleFragment` (ADR-0001), so the body of every `inline fun` is present and no klib pre-inlining is needed.
 * After this pass a call of an inline function is an `IrInlinedFunctionBlock` (the body with its parameters bound to
 * temporaries, a lambda argument spliced in at its `invoke`, `return`s of the callee targeting the block); the later
 * passes see no `inline` call, and [ReturnableBlocks] turns those blocks into plain statements.
 * `PreSerialization*FunctionInlining` are internal API, so the public base class is used with an own [InlineFunctionResolver].
 */
@OptIn(CompilerConfiguration.Internals::class)
class InlinePhase(private val userOnly: Boolean = false) : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val settings = LanguageVersionSettingsImpl(LanguageVersion.LATEST_STABLE, ApiVersion.LATEST_STABLE)
        val configuration = CompilerConfiguration()
        configuration.languageVersionSettings = settings
        val reporter = KtDiagnosticReporterWithImplicitIrBasedContext(DiagnosticsCollectorImpl(), settings)
        val lowering = object : PreSerializationLoweringContext(ctx.irBuiltIns, configuration, reporter) {
            // The inliner needs only the plain symbols; everything else (coroutines, shared variables, ...) is never asked for.
            override val symbols: PreSerializationSymbols = object : PreSerializationSymbols.Impl(ctx.irBuiltIns) {
                override val throwUninitializedPropertyAccessException: IrSimpleFunctionSymbol by lazy { unsupported() }
                override val throwUnsupportedOperationException: IrSimpleFunctionSymbol by lazy { unsupported() }
                override val syntheticConstructorMarker: IrClassSymbol by lazy { unsupported() }
                override val coroutineContextGetter: IrSimpleFunctionSymbol by lazy { unsupported() }
                override val suspendCoroutineUninterceptedOrReturn: IrSimpleFunctionSymbol by lazy { unsupported() }
                override val coroutineGetContext: IrSimpleFunctionSymbol by lazy { unsupported() }
            }
            // SharedVariablesLowering is deliberately not run: Go closures capture by reference.
            override val sharedVariablesManager: SharedVariablesManager by lazy { unsupported() }
            override val irMangler: KotlinMangler.IrMangler = org.jetbrains.kotlin.ir.backend.js.lower.serialization.ir.JsManglerIr
        }
        fun inlined(symbol: IrFunctionSymbol): IrFunction? {
            if (!symbol.isBound) return null
            val f = symbol.owner as? IrSimpleFunction ?: return null
            if (userOnly && f.fileOrNull?.let(UserCode::isUser) != true) return null
            return if (f.isInline && f.body != null) f else null
        }
        val resolver = object : InlineFunctionResolver() {
            override fun getFunctionDeclaration(symbol: IrFunctionSymbol): IrFunction? = inlined(symbol)
        }
        // P-143: the first round inlines the program's own inline functions only, in the program's files (nothing else calls them)
        val files = if (userOnly) module.files.filter(UserCode::isUser) else module.files
        if (userOnly && files.none(::declaresInline)) return
        files.forEach { MarkReified.lower(it) }
        files.forEach { UpgradeInlineLambdas(::inlined).lower(it) }
        files.forEach { SpecializeGenericReceivers(::inlined).lower(it) }
        if (!userOnly) {
            val overloads = files.flatMap { it.declarations.filterIsInstance<IrSimpleFunction>() }.filter { f ->
                (f.name.asString() == "addAll" || f.name.asString() == "insertAll") && f.fileOrNull?.packageFqName?.asString() == "kotlin.collections"
            }
            files.forEach { ArrayAddAll(overloads).lower(it) }
            val like = LikeReceivers(::inlined)
            files.forEach { like.lower(it) }
        }
        val inliner = object : FunctionInlining(lowering, resolver) {}
        files.forEach { inliner.lower(it) }
    }

    private fun unsupported(): Nothing = error("not available in the gokotlin inliner context")

    /** Whether [file] declares an inline function or accessor with a body (the first round has nothing to do without one). */
    private fun declaresInline(file: IrFile): Boolean {
        var found = false
        file.acceptChildrenVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildrenVoid(this) }
            override fun visitSimpleFunction(declaration: IrSimpleFunction) {
                if (declaration.isInline && declaration.body != null) found = true else super.visitSimpleFunction(declaration)
            }
        })
        return found
    }
}

/**
 * The program's own code, as opposed to the stdlib, the compiler-shipped extensions (`kotlin.*`, `gokotlin.*`) and the Go binding stubs (`go.*`): the files whose
 * collection chains [CollectionChainFusion] fuses and whose `inline` functions the first round of [InlinePhase] inlines (P-143).
 */
internal object UserCode {
    fun isLibrary(file: IrFile): Boolean =
        file.fileEntry.name.startsWith("<") || file.packageFqName.asString().let { it == "kotlin" || it.startsWith("kotlin.") || it == "gokotlin" || it.startsWith("gokotlin.") }

    fun isUser(file: IrFile): Boolean = !isLibrary(file) && !file.packageFqName.asString().let { it == "go" || it.startsWith("go.") }
}

/**
 * S3-23: the inliner substitutes the type arguments of the call site into the inlined body only for a `reified` type parameter; for any other it
 * substitutes the upper bound (`Any?`, Q60), so a local `val result = mutableListOf<R>()` of an inlined `map` would be a `MutableList<Any?>` and
 * lose its Go type. The frontend has already checked the program (so a generic user function may call `xs.map { }` on its own `T`); here every
 * type parameter of an `inline` function is marked reified in the IR, which makes the inliner substitute the real type argument (a type
 * parameter of the caller included). Nothing else in the IR depends on the flag, and nothing is checked at run time.
 */
private object MarkReified : IrVisitorVoid() {
    fun lower(file: IrFile) = file.acceptVoid(this)

    override fun visitElement(element: IrElement) = element.acceptChildren(this, null)

    override fun visitSimpleFunction(declaration: IrSimpleFunction) {
        if (declaration.isInline) for (p in declaration.typeParameters) p.isReified = true
        super.visitSimpleFunction(declaration)
    }
}

/**
 * The inliner splices in only lambdas that arrive as `IrRichFunctionReference` (the form fir2ir produces for klib compilation with
 * `IrRichCallableReferencesInKlibs`); our frontend setup yields plain `IrFunctionExpression`. Kotlin's `UpgradeCallableReferences`
 * would convert every lambda and reference of the program; this pass converts exactly the lambda arguments of inline parameters
 * (not `noinline`), so every other lambda keeps the shape [gokotlin.backend.IrToGo] prints as a Go func literal. A `noinline`
 * lambda and a `::f` reference stay a value (called through the parameter variable).
 */
private class UpgradeInlineLambdas(private val inlined: (IrFunctionSymbol) -> IrFunction?) : IrElementTransformerVoid() {
    fun lower(file: IrFile) = file.transformChildrenVoid(this)

    override fun visitCall(expression: IrCall): IrExpression {
        expression.transformChildrenVoid(this)
        val callee = expression.symbol.takeIf { it.isBound }?.owner
        if (callee == null || inlined(expression.symbol) == null) return expression
        for ((i, p) in callee.parameters.withIndex()) {
            val arg = expression.arguments.getOrNull(i) as? IrFunctionExpression ?: continue
            if (!p.isInlineParameter()) continue
            expression.arguments[i] = upgrade(arg)
        }
        return expression
    }

    private fun upgrade(e: IrFunctionExpression): IrExpression {
        val f = e.function
        for (p in f.parameters) {
            if (p.kind == IrParameterKind.ExtensionReceiver) p.origin = IrDeclarationOrigin.LAMBDA_EXTENSION_RECEIVER
            p.kind = IrParameterKind.Regular // the receiver of `T.() -> R` is the first ordinary parameter of the lambda
        }
        val sam = e.type.classOrFail.owner.selectSAMOverriddenFunction().symbol
        return IrRichFunctionReferenceImpl(e.startOffset, e.endOffset, e.type, null, sam, f, e.origin, false, false, false, false)
    }
}

/**
 * P-156 (GK-035): the inliner erases the type parameters of the callee's class (`S` of `class B<S> { inline fun <reified T> on(..) }`): they are not visible at
 * the call site, and only the function's own parameters are substituted from the call's type arguments. The body would print `S` as `any`. Before inlining,
 * a call of an inline member whose dispatch receiver has type arguments (`B<Tally>`, or a subclass of it) is pointed at a copy of the member in which the class's
 * type parameters are substituted by the receiver's arguments (a type parameter of the caller stays as it is, it is visible after inlining). The copy is not a member
 * of the class: only the call refers to it, and the inlined block still names the original ([originalOfPreparedInlineFunctionCopy]). A call on `this` inside the
 * class, a star projection and a receiver without type arguments need no copy.
 */
private class SpecializeGenericReceivers(private val inlined: (IrFunctionSymbol) -> IrFunction?) : IrElementTransformerVoid() {
    fun lower(file: IrFile) = file.transformChildrenVoid(this)

    override fun visitCall(expression: IrCall): IrExpression {
        expression.transformChildrenVoid(this)
        val callee = inlined(expression.symbol) as? IrSimpleFunction ?: return expression
        val owner = callee.parentClassOrNull?.takeIf { it.typeParameters.isNotEmpty() } ?: return expression
        val receiverIndex = callee.parameters.indexOfFirst { it.kind == IrParameterKind.DispatchReceiver }.takeIf { it >= 0 } ?: return expression
        val receiverType = expression.arguments.getOrNull(receiverIndex)?.type as? IrSimpleType ?: return expression
        val substitutor = AbstractIrTypeSubstitutor.forSuperClass(owner.symbol, receiverType) ?: return expression
        val own = owner.typeParameters
        val mapped = own.map { substitutor.substitute(it.defaultType) }
        if (mapped.zip(own).all { (t, p) -> (t as? IrSimpleType)?.classifier == p.symbol }) return expression
        val copy = callee.deepCopyWithSymbols(callee.parent)
        copy.remapTypes(object : TypeRemapper {
            override fun enterScope(irTypeParametersContainer: org.jetbrains.kotlin.ir.declarations.IrTypeParametersContainer) {}
            override fun leaveScope() {}
            override fun remapType(type: IrType): IrType = substitutor.substitute(type)
        })
        copy.originalOfPreparedInlineFunctionCopy = callee.originalOfPreparedInlineFunctionCopy ?: callee
        copy.transformChildrenVoid(this)
        expression.symbol = copy.symbol
        return expression
    }
}

/**
 * P-337 (MK-35, Q852): `list.addAll(array)` is the stdlib's `MutableList<E>.addAll(Array<out E>)` (Kotlin's only form), a loop of `add` calls: an `Array<out E>`
 * may be a Go slice of a subtype, `[]*Circle` for an `Array<Circle>` into a `MutableList<Shape>`, which one `append` cannot spread. When the argument's static
 * element type is the list's `E` (an `Array<E>`, an `Array<out E>` such as a `vararg` parameter), its Go type is the `[]E` of the list, and the call is
 * pointed at the hidden intrinsic `appendArray`, the one `append(*l, arr...)`. Implicit casts on the argument must keep the element type. Calls inside an
 * `inline` function, and inside the body of one that the first round has already inlined (an `IrInlinedFunctionBlock`, lambda arguments included), are left
 * alone: there an argument of the caller (`Array<Circle>` for `Array<out T>`, `T` = `Shape`) stands for the parameter with its own Go type. Runs in the second
 * round before the stdlib is inlined (`buildList { }`, `apply { }` still are calls). One instance per file (the nesting depth is its only state).
 */
private class ArrayAddAll(private val overloads: List<IrSimpleFunction>) : IrElementTransformerVoid() {
    private var inlineDepth = 0

    fun lower(file: IrFile) = file.transformChildrenVoid(this)

    override fun visitFunction(declaration: IrFunction): org.jetbrains.kotlin.ir.IrStatement {
        if (!declaration.isInline) return super.visitFunction(declaration)
        inlineDepth++
        try {
            return super.visitFunction(declaration)
        } finally {
            inlineDepth--
        }
    }

    override fun visitContainerExpression(expression: org.jetbrains.kotlin.ir.expressions.IrContainerExpression): IrExpression {
        if (expression !is IrInlinedFunctionBlock) return super.visitContainerExpression(expression)
        inlineDepth++
        try {
            return super.visitContainerExpression(expression)
        } finally {
            inlineDepth--
        }
    }

    override fun visitCall(expression: IrCall): IrExpression {
        expression.transformChildrenVoid(this)
        val callee = expression.symbol.takeIf { it.isBound }?.owner ?: return expression
        addAllOfSet(expression, callee)?.let { return it }
        if (inlineDepth > 0) return expression
        if (callee.name.asString() != "addAll" || !callee.isInline || (callee.parent as? IrFile)?.packageFqName?.asString() != "kotlin.collections") return expression
        val receiver = callee.parameters.firstOrNull { it.kind == IrParameterKind.ExtensionReceiver } ?: return expression
        if (receiver.type.classOrNull?.owner?.name?.asString() != "MutableList" || expression.arguments.size != 2) return expression
        val e = expression.typeArguments.singleOrNull() ?: return expression
        val arg = expression.arguments[1] ?: return expression
        if (!sameElements(arg, e)) return expression
        val target = (callee.parent as IrFile).declarations.firstOrNull { d ->
            d is IrSimpleFunction && d.name.asString() == "appendArray" && !d.isInline && d.body == null && d.typeParameters.size == 1 && d.parameters.size == 2 &&
                d.parameters[0].type.classOrNull == receiver.type.classOrNull
        } as? IrSimpleFunction ?: return expression
        return org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl(expression.startOffset, expression.endOffset, expression.type, target.symbol, typeArgumentsCount = 1, origin = expression.origin).also { c ->
            c.typeArguments[0] = e
            c.arguments[0] = expression.arguments[0]
            c.arguments[1] = arg
        }
    }

    /**
     * P-560: `list.addAll(set)` and `addAll(index, set)` are the members, which take a slice. A `Set` is a Go map: the call becomes the stdlib's loop over it
     * (`addAll(Iterable)`, `insertAll`). Null when [c] is another call.
     */
    private fun addAllOfSet(c: IrCall, callee: IrFunction): IrExpression? {
        if (callee.name.asString() != "addAll") return null
        val owner = callee.parent as? IrClass ?: return null
        if (owner.kotlinFqName.asString() != "kotlin.collections.MutableList") return null
        val elements = c.arguments.lastOrNull() ?: return null
        if (!TypeMapper.isSet(elements.type.makeNotNull())) return null
        val indexed = c.arguments.size == 3
        val name = if (indexed) "insertAll" else "addAll"
        val target = overloads.firstOrNull { f ->
            f.name.asString() == name && f.parameters.size == c.arguments.size && f.parameters.last().type.classOrNull?.owner?.name?.asString() == "Iterable" &&
                f.parameters.first().type.classOrNull?.owner == owner
        } ?: return null
        val e = (c.arguments[0]?.type as? IrSimpleType)?.arguments?.firstOrNull()?.typeOrNull ?: return null
        return org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl(c.startOffset, c.endOffset, c.type, target.symbol, typeArgumentsCount = 1, origin = c.origin).also { n ->
            n.typeArguments[0] = e
            for (i in c.arguments.indices) n.arguments[i] = c.arguments[i]
        }
    }

    /**
     * [arg] is a `kotlin.Array` of the element type [e] whose Go type is `[]E`. An invariant `Array<E>` holds only such arrays. An `Array<out E>` may hold
     * an `Array<Circle>` that Go never converted (`val a: Array<out Shape> = cs` is `a := cs`, a `[]*Circle`), so only a value whose Go type is declared
     * counts: a parameter of a named function that is not inline, a field, the default getter of a final property. Implicit casts keep the element type.
     */
    private fun sameElements(arg: IrExpression, e: IrType): Boolean {
        val t = arg.type as? IrSimpleType ?: return false
        if (t.isMarkedNullable() || t.classOrNull?.owner?.let { it.name.asString() == "Array" && (it.parent as? org.jetbrains.kotlin.ir.declarations.IrPackageFragment)?.packageFqName?.asString() == "kotlin" } != true) return false
        val p = t.arguments.singleOrNull() as? org.jetbrains.kotlin.ir.types.IrTypeProjection ?: return false
        if (p.type != e) return false
        if (arg is org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall) return arg.operator in IMPLICIT && sameElements(arg.argument, e)
        return when (p.variance) {
            org.jetbrains.kotlin.types.Variance.INVARIANT -> true
            org.jetbrains.kotlin.types.Variance.OUT_VARIANCE -> declaredGoType(arg)
            else -> false
        }
    }

    private fun declaredGoType(arg: IrExpression): Boolean = when (arg) {
        is org.jetbrains.kotlin.ir.expressions.IrGetValue -> (arg.symbol.owner as? org.jetbrains.kotlin.ir.declarations.IrValueParameter)?.parent.let { f ->
            f is IrSimpleFunction && !f.isInline && (f.parent is org.jetbrains.kotlin.ir.declarations.IrClass || f.parent is IrFile) ||
                f is org.jetbrains.kotlin.ir.declarations.IrConstructor
        }
        is org.jetbrains.kotlin.ir.expressions.IrGetField -> true
        is IrCall -> arg.symbol.takeIf { it.isBound }?.owner?.let { g ->
            g.origin == org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR && !g.isFakeOverride &&
                g.modality == org.jetbrains.kotlin.descriptors.Modality.FINAL && g.correspondingPropertySymbol?.owner?.backingField != null
        } == true
        else -> false
    }

    private companion object {
        val IMPLICIT = setOf(
            org.jetbrains.kotlin.ir.expressions.IrTypeOperator.IMPLICIT_CAST,
            org.jetbrains.kotlin.ir.expressions.IrTypeOperator.IMPLICIT_NOTNULL,
            org.jetbrains.kotlin.ir.expressions.IrTypeOperator.IMPLICIT_DYNAMIC_CAST,
        )
    }
}
