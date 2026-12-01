package gokotlin.spike

import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.jvm.compiler.EnvironmentConfigFiles
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.KtIoFileSourceFile
import org.jetbrains.kotlin.KtSourceFile
import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.builtins.DefaultBuiltIns
import org.jetbrains.kotlin.cli.create
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.common.messages.PrintingMessageCollector
import org.jetbrains.kotlin.cli.common.messages.MessageRenderer
import org.jetbrains.kotlin.cli.common.prepareWasmSessions
import org.jetbrains.kotlin.config.AnalysisFlags
import org.jetbrains.kotlin.config.ApiVersion
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.MessageCollectorAccess
import org.jetbrains.kotlin.config.LanguageVersion
import org.jetbrains.kotlin.config.LanguageVersionSettingsImpl
import org.jetbrains.kotlin.config.languageVersionSettings
import org.jetbrains.kotlin.config.messageCollector
import org.jetbrains.kotlin.config.moduleName
import org.jetbrains.kotlin.js.config.wasmCompilation
import org.jetbrains.kotlin.platform.wasm.WasmTarget
import org.jetbrains.kotlin.wasm.config.wasmTarget
import org.jetbrains.kotlin.diagnostics.impl.DiagnosticsCollectorImpl
import org.jetbrains.kotlin.fir.DependencyListForCliModule
import org.jetbrains.kotlin.fir.backend.Fir2IrConfiguration
import org.jetbrains.kotlin.fir.backend.Fir2IrExtensions
import org.jetbrains.kotlin.fir.backend.Fir2IrVisibilityConverter
import org.jetbrains.kotlin.fir.pipeline.AllModulesFrontendOutput
import org.jetbrains.kotlin.fir.pipeline.buildResolveAndCheckFirViaLightTree
import org.jetbrains.kotlin.fir.pipeline.convertToIrAndActualize
import org.jetbrains.kotlin.fir.pipeline.runPlatformCheckers
import org.jetbrains.kotlin.ir.backend.js.lower.serialization.ir.JsManglerIr
import org.jetbrains.kotlin.ir.types.IrTypeSystemContextImpl
import org.jetbrains.kotlin.ir.util.dump
import org.jetbrains.kotlin.backend.common.PreSerializationLoweringContext
import org.jetbrains.kotlin.backend.common.ir.PreSerializationSymbols
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.backend.common.ir.SharedVariablesManager
import org.jetbrains.kotlin.ir.util.KotlinMangler
import org.jetbrains.kotlin.fir.pipeline.Fir2IrActualizedResult
import org.jetbrains.kotlin.ir.KtDiagnosticReporterWithImplicitIrBasedContext
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrExternalPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.expressions.IrDeclarationReference
import org.jetbrains.kotlin.ir.inline.FunctionInlining
import org.jetbrains.kotlin.ir.inline.InlineFunctionResolver
import org.jetbrains.kotlin.ir.symbols.IrFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI
import org.jetbrains.kotlin.ir.util.getPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.name.Name
import java.io.File

@OptIn(CoreEnvironmentDeprecation::class, CompilerConfiguration.Internals::class, MessageCollectorAccess::class)
fun main(args: Array<String>) {
    val inline = "--inline" in args
    val dirs = args.filter { !it.startsWith("--") }.map(::File)
    val files: List<KtSourceFile> = dirs
        .flatMap { d -> d.walkTopDown().filter { it.isFile && it.extension == "kt" }.sortedBy { it.path }.toList() }
        .map { KtIoFileSourceFile(it) }
    println("source files: " + files.joinToString { it.name })

    val mc: MessageCollector = PrintingMessageCollector(System.err, MessageRenderer.PLAIN_RELATIVE_PATHS, true)
    val diagnostics = DiagnosticsCollectorImpl()
    val configuration = CompilerConfiguration.create(diagnostics, mc)
    configuration.moduleName = "main"
    configuration.languageVersionSettings = LanguageVersionSettingsImpl(
        LanguageVersion.LATEST_STABLE, ApiVersion.LATEST_STABLE,
        analysisFlags = mapOf(
            AnalysisFlags.stdlibCompilation to true,
            AnalysisFlags.allowKotlinPackage to true,
            AnalysisFlags.dontWarnOnErrorSuppression to true,
        ),
    )
    configuration.wasmCompilation = true
    if ("--wasi" in args) configuration.wasmTarget = WasmTarget.WASI // default is WasmTarget.JS

    // Creates the IntelliJ application environment that LightTree parsing needs (no stdlib roots are configured).
    val disposable = Disposer.newDisposable("s0-01")
    @OptIn(CoreEnvironmentDeprecation::class)
    KotlinCoreEnvironment.createForProduction(disposable, configuration, EnvironmentConfigFiles.JS_CONFIG_FILES)

    // Libraries passed to the session: NONE (stdlib is source, same module).
    val libraries = emptyList<org.jetbrains.kotlin.library.KotlinLibrary>()
    println("session libraries: $libraries")

    val moduleName = Name.special("<main>")
    val sessions = prepareWasmSessions(
        files, configuration, moduleName, libraries,
        DependencyListForCliModule.build(moduleName) {},
        emptyList(),
        { false }, { _, _ -> true }, null,
    )
    val outputs = sessions.map { buildResolveAndCheckFirViaLightTree(it.session, it.files, diagnostics, null) }
    if ("--no-platform-checkers" in args) println("platform checkers: SKIPPED") else outputs.runPlatformCheckers(diagnostics)
    report(diagnostics)

    val ir = AllModulesFrontendOutput(outputs).convertToIrAndActualize(
        Fir2IrExtensions.Default,
        Fir2IrConfiguration.forKlibCompilation(configuration, diagnostics),
        emptyList<IrGenerationExtension>(),
        JsManglerIr,
        Fir2IrVisibilityConverter.Default,
        DefaultBuiltIns.Instance,
        ::IrTypeSystemContextImpl,
        null,
        { emptyList() },
    )
    report(diagnostics)
    if (inline) {
        runInliner(ir, configuration, diagnostics)
        report(diagnostics)
    }
    println(ir.irModuleFragment.dump())
    println("--- external package fragments referenced from the module (anything not from our sources):")
    println(externalFragments(ir.irModuleFragment).joinToString("\n"))
}

/** Minimal IR inliner run: bodies of inline functions come straight from the same IrModuleFragment. */
private fun runInliner(ir: Fir2IrActualizedResult, configuration: CompilerConfiguration, diagnostics: DiagnosticsCollectorImpl) {
    val ctx = object : PreSerializationLoweringContext(
        ir.irBuiltIns, configuration,
        KtDiagnosticReporterWithImplicitIrBasedContext(diagnostics, configuration.languageVersionSettings),
    ) {
        // Own symbols container: the Web/Wasm ones eagerly require kotlin.internal.SharedVariableBox & co.
        override val symbols: PreSerializationSymbols = object : PreSerializationSymbols.Impl(ir.irBuiltIns) {
            override val throwUninitializedPropertyAccessException: IrSimpleFunctionSymbol by lazy { error("not in spike") }
            override val throwUnsupportedOperationException: IrSimpleFunctionSymbol by lazy { error("not in spike") }
            override val syntheticConstructorMarker: IrClassSymbol by lazy { error("not in spike") }
            override val coroutineContextGetter: IrSimpleFunctionSymbol by lazy { error("not in spike") }
            override val suspendCoroutineUninterceptedOrReturn: IrSimpleFunctionSymbol by lazy { error("not in spike") }
            override val coroutineGetContext: IrSimpleFunctionSymbol by lazy { error("not in spike") }
        }
        // SharedVariablesLowering is NOT wanted for Go (closures capture by reference): never materialised.
        override val sharedVariablesManager: SharedVariablesManager by lazy { error("not in spike") }
        override val irMangler: KotlinMangler.IrMangler = JsManglerIr
    }
    val resolver = object : InlineFunctionResolver() {
        override fun getFunctionDeclaration(symbol: IrFunctionSymbol): IrFunction? =
            if (symbol.isBound && (symbol.owner as? IrSimpleFunction)?.isInline == true && symbol.owner.body != null) symbol.owner else null
    }
    val inliner = object : FunctionInlining(ctx, resolver) {}
    ir.irModuleFragment.files.forEach { inliner.lower(it) }
}

@OptIn(UnsafeDuringIrConstructionAPI::class)
private fun externalFragments(module: IrModuleFragment): Set<String> {
    val found = sortedSetOf<String>()
    module.acceptVoid(object : IrVisitorVoid() {
        override fun visitElement(element: IrElement) {
            if (element is IrDeclarationReference && element.symbol.isBound) {
                val owner = element.symbol.owner
                if (owner is IrDeclaration) {
                    val pf = owner.getPackageFragment()
                    if (pf is IrExternalPackageFragment) found += pf.packageFqName.asString()
                }
            }
            element.acceptChildrenVoid(this)
        }
    })
    return found
}

private var reported = 0

private fun report(d: DiagnosticsCollectorImpl) {
    val all = d.diagnosticsByFile.flatMap { (file, list) -> list.map { file to it } }
    all.drop(reported).forEach { (file, it) ->
        System.err.println("DIAG ${it.severity} ${file?.name}@${it.firstRange?.startOffset} ${it.factoryName}: ${it.renderMessage()}")
    }
    reported = all.size
}
