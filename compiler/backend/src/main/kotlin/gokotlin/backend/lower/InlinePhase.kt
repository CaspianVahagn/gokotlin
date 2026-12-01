package gokotlin.backend.lower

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
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrRichFunctionReferenceImpl
import org.jetbrains.kotlin.ir.types.classOrFail
import org.jetbrains.kotlin.ir.util.isInlineParameter
import org.jetbrains.kotlin.ir.util.selectSAMOverriddenFunction
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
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
class InlinePhase : GoktLowering {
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
        val resolver = object : InlineFunctionResolver() {
            override fun getFunctionDeclaration(symbol: IrFunctionSymbol): IrFunction? {
                if (!symbol.isBound) return null
                val f = symbol.owner as? IrSimpleFunction ?: return null
                return if (f.isInline && f.body != null) f else null
            }
        }
        module.files.forEach { MarkReified.lower(it) }
        module.files.forEach { UpgradeInlineLambdas(resolver).lower(it) }
        val inliner = object : FunctionInlining(lowering, resolver) {}
        module.files.forEach { inliner.lower(it) }
    }

    private fun unsupported(): Nothing = error("not available in the gokotlin inliner context")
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
private class UpgradeInlineLambdas(private val resolver: InlineFunctionResolver) : IrElementTransformerVoid() {
    fun lower(file: IrFile) = file.transformChildrenVoid(this)

    override fun visitCall(expression: IrCall): IrExpression {
        expression.transformChildrenVoid(this)
        val callee = expression.symbol.takeIf { it.isBound }?.owner
        if (callee == null || !callee.isInline || callee.body == null) return expression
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
