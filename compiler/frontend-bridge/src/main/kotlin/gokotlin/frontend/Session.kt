package gokotlin.frontend

import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.KtIoFileSourceFile
import org.jetbrains.kotlin.KtSourceFile
import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.builtins.KotlinBuiltIns
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.common.prepareWasmSessions
import org.jetbrains.kotlin.cli.create
import org.jetbrains.kotlin.cli.jvm.compiler.EnvironmentConfigFiles
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.setupIdeaStandaloneExecution
import org.jetbrains.kotlin.com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.config.AnalysisFlags
import org.jetbrains.kotlin.config.ApiVersion
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.config.LanguageVersion
import org.jetbrains.kotlin.config.LanguageVersionSettingsImpl
import org.jetbrains.kotlin.config.MessageCollectorAccess
import org.jetbrains.kotlin.config.languageVersionSettings
import org.jetbrains.kotlin.config.messageCollector
import org.jetbrains.kotlin.config.moduleName
import org.jetbrains.kotlin.diagnostics.Severity as KSeverity
import org.jetbrains.kotlin.diagnostics.impl.DiagnosticsCollectorImpl
import org.jetbrains.kotlin.diagnostics.impl.BaseDiagnosticsCollector
import org.jetbrains.kotlin.diagnostics.DiagnosticContext
import org.jetbrains.kotlin.diagnostics.KtDiagnostic
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithoutSource
import org.jetbrains.kotlin.fir.DependencyListForCliModule
import org.jetbrains.kotlin.fir.analysis.diagnostics.wasm.FirWasmErrorsDefaultMessages
import org.jetbrains.kotlin.fir.analysis.diagnostics.web.common.FirWebCommonErrors
import org.jetbrains.kotlin.fir.backend.Fir2IrConfiguration
import org.jetbrains.kotlin.fir.backend.Fir2IrExtensions
import org.jetbrains.kotlin.fir.backend.Fir2IrVisibilityConverter
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.scopes.FirDefaultImportsProviderHolder
import org.jetbrains.kotlin.fir.scopes.defaultImportsProvider
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.resolve.DefaultImportsProvider
import org.jetbrains.kotlin.resolve.ImportPath
import org.jetbrains.kotlin.wasm.resolve.WasmJsDefaultImportsProvider
import org.jetbrains.kotlin.fir.pipeline.AllModulesFrontendOutput
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors
import org.jetbrains.kotlin.fir.pipeline.SingleModuleFrontendOutput
import org.jetbrains.kotlin.fir.pipeline.buildFirViaLightTree
import org.jetbrains.kotlin.fir.pipeline.convertToIrAndActualize
import org.jetbrains.kotlin.fir.pipeline.runCheckers
import org.jetbrains.kotlin.fir.pipeline.runResolution
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.ir.backend.js.lower.serialization.ir.JsManglerIr
import org.jetbrains.kotlin.ir.types.IrTypeSystemContextImpl
import org.jetbrains.kotlin.js.config.wasmCompilation
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.storage.LockBasedStorageManager
import java.nio.file.Path

/**
 * Q20: fir2ir takes a descriptor-based `KotlinBuiltIns`; `DefaultBuiltIns.Instance` would load `.kotlin_builtins` from the
 * host kotlin-stdlib on the compiler's classpath. With `stdlibCompilation` fir2ir resolves builtins from the module itself, so
 * this never-initialised instance is enough and fails loudly (-> `Failure` with an internal error) if anything ever needs it.
 * If a future construct trips over it, fall back to `DefaultBuiltIns.Instance` (see docs/open-questions.md Q20).
 */
private object NoDescriptorBuiltIns : KotlinBuiltIns(LockBasedStorageManager("gokotlin-no-descriptor-builtins"))

/**
 * The ADR-0001 pipeline: Wasm-style FIR session without libraries, LightTree, common checkers only
 * (`runPlatformCheckers` is deliberately not called), FIR to IR via `convertToIrAndActualize`.
 * The session setup, the environment and the pipeline calls are here; the other files of `frontend-bridge` read the FIR tree (`ImportDiagnostics`,
 * `DestructuringCascade`, `IntConstEvaluator`, ...) or the light tree (`SourceNames`) for one rule each. Every compiler-internal API
 * they use stays in this module and is listed in ADR-0001.
 */
internal object Pipeline {
    @OptIn(CoreEnvironmentDeprecation::class, CompilerConfiguration.Internals::class, MessageCollectorAccess::class)
    internal val environmentReady: Boolean by lazy {
        // LightTree needs the IntelliJ application; it is process-wide, created once and never disposed.
        val configuration = CompilerConfiguration.create(DiagnosticsCollectorImpl(), MessageCollector.NONE)
        configuration.moduleName = "bootstrap"
        KotlinCoreEnvironment.createForProduction(Disposer.newDisposable("gokotlin-frontend"), configuration, EnvironmentConfigFiles.JS_CONFIG_FILES)
        true
    }

    /**
     * P-205: the parser alone (`SourceNames`) needs only the IntelliJ application, not the project environment of [environmentReady] (about 130 of 350 ms in a
     * fresh JVM): `gokt build` with nothing to do, `gokt stubs` and the other commands that load the project layout parse its files without analysing them. The
     * application is process-wide; [environmentReady] reuses it.
     */
    @OptIn(CoreEnvironmentDeprecation::class, CompilerConfiguration.Internals::class, MessageCollectorAccess::class)
    internal val parserReady: Boolean by lazy {
        setupIdeaStandaloneExecution() // what createForProduction does first
        val configuration = CompilerConfiguration.create(DiagnosticsCollectorImpl(), MessageCollector.NONE)
        configuration.moduleName = "bootstrap"
        KotlinCoreEnvironment.getOrCreateApplicationEnvironmentForProduction(Disposer.newDisposable("gokotlin-parser"), configuration)
        true
    }

    /** P-441: one analysis, and another one per round of [StubRepair] while a Go binding stub has a declaration that Kotlin rejects. */
    fun run(sources: List<Path>, options: FrontendOptions): FrontendResult {
        val repair = StubRepair()
        while (true) {
            val result = analyse(sources, options, repair)
            if (result is FrontendResult.Failure && repair.apply()) continue
            val warnings = repair.warnings { displayPath(it, options.root?.toAbsolutePath()?.normalize()) }
            return if (warnings.isEmpty()) result else result.withDiagnostics(warnings)
        }
    }

    @OptIn(CompilerConfiguration.Internals::class, MessageCollectorAccess::class, org.jetbrains.kotlin.fir.SessionConfiguration::class)
    private fun analyse(sources: List<Path>, options: FrontendOptions, repair: StubRepair): FrontendResult {
        val diagnostics = DiagnosticsCollectorImpl()
        val reporter = ExternalInterfaceChecks(diagnostics) // P-322: what the frontend and fir2ir report into
        val userSources: List<KtSourceFile> = sources.map { KtIoFileSourceFile(it.toFile()) }
        val stubFiles: List<KtSourceFile> = options.stubSources.map { p -> repair.source(p) { KtIoFileSourceFile(it.toFile()) } }
        // P-198c: library headers are analysed like the stubs (no platform checkers), the backend reaches their declarations but generates no Go for them
        val headerFiles: List<KtSourceFile> = options.libraryHeaders.map { KtIoFileSourceFile(it.toFile()) }
        val files: List<KtSourceFile> = (if (options.includeStdlib) StdlibSources.files() else emptyList()) + stubFiles + headerFiles + userSources
        var firFiles: List<FirFile> = emptyList() // the resolved user files, once there are any (P-193: dropping the cascade of a failed destructuring)
        var clashes: List<PrivateClassClash.Clash> = emptyList() // P-240: classes of one name in several files, one of them private
        var goCasts: Set<KtDiagnostic> = emptySet() // P-540: the warnings about casts to a Go interface, which Go decides (P-610: and ConversionNoise)
        fun fail(extra: List<Diagnostic> = emptyList()): FrontendResult.Failure =
            FrontendResult.Failure(collect(diagnostics, options, firFiles, clashes.mapTo(HashSet()) { it.classId }, goCasts) + extra)
        try {
            check(environmentReady)
            val configuration = CompilerConfiguration.create(reporter, MessageCollector.NONE)
            configuration.moduleName = options.moduleName
            configuration.languageVersionSettings = LanguageVersionSettingsImpl(
                LanguageVersion.LATEST_STABLE, ApiVersion.LATEST_STABLE,
                analysisFlags = mapOf(
                    AnalysisFlags.stdlibCompilation to true, // builtins come from the module itself
                    AnalysisFlags.allowKotlinPackage to true, // stdlib sources declare `package kotlin`
                    AnalysisFlags.dontWarnOnErrorSuppression to true, // bodyless stdlib stubs use @file:Suppress (Q24)
                ),
                // P-347 (ADR-0055): a `value class` is a full value class (any number of `val` properties), as in the IDE model (ADR-0010 / ADR-0026)
                specificFeatures = mapOf(
                    LanguageFeature.FullValueClasses to LanguageFeature.State.ENABLED,
                    // P-514: on in 2.5, it folds a table of functions (`canEvalOp`) in `const val`, unsigned arithmetic too: `4294967295u + 1u` is 0 there and 2^32 here (D1, D3),
                    // which [IntConstRewriter] does not see. Off is the behaviour of 2.4: such an initializer is "must be a constant value".
                    LanguageFeature.IntrinsicConstEvaluation to LanguageFeature.State.DISABLED,
                ),
            )
            configuration.wasmCompilation = true

            val moduleName = Name.special("<${options.moduleName}>")
            val sessions = prepareWasmSessions(
                files, configuration, moduleName, emptyList(),
                DependencyListForCliModule.build(moduleName) {},
                emptyList(),
                { false }, { _, _ -> true }, null,
            )
            // P-422 (Q1048): `kotlin.jvm.*` is a default import, as in Kotlin/JVM (before any file is resolved)
            sessions.forEach { it.session.register(FirDefaultImportsProviderHolder::class, (FirDefaultImportsProviderHolder.of(JvmAwareDefaultImports) as org.jetbrains.kotlin.fir.FirSessionComponent)) }
            // `buildResolveAndCheckFirViaLightTree`, without the checkers on the stdlib (P-255). The stubs and headers keep them: [StubRepair] reads what they report.
            val outputs = sessions.map {
                val (scopeSession, fir) = it.session.runResolution(it.session.buildFirViaLightTree(it.files, reporter, useMultiplatformParsing = false, reportFilesAndLines = null))
                it.session.runCheckers(scopeSession, if (options.checkStdlib) fir else fir.filterNot { f -> f.sourceFile?.path.orEmpty().startsWith(StdlibSources.PREFIX) }, reporter, MppCheckerKind.Common)
                SingleModuleFrontendOutput(it.session, scopeSession, fir)
            }
            val userPathSet = userSources.mapTo(HashSet()) { it.path }
            firFiles = outputs.flatMap { it.fir }.filter { it.sourceFile?.path in userPathSet }
            for (o in outputs) UserCheckers.run(o.session, o.scopeSession, o.fir.filter { it.sourceFile?.path in userPathSet }, reporter) // P-514
            goCasts = GoInterfaceCasts.neverSucceeds(firFiles, diagnostics.diagnosticsByFile) + ConversionNoise.find(firFiles, diagnostics.diagnosticsByFile) // P-610
            // P-240 (GK-062): reported instead of what the frontend makes of the clash, also when it reports nothing (one Go name for two types)
            clashes = runCatching { PrivateClassClash.find(firFiles) }.getOrDefault(emptyList())
            if (clashes.isNotEmpty()) return FrontendResult.Failure(fail(clashes.flatMap { clashDiagnostics(it, options) }).diagnostics.sortedWith(compareBy({ it.file ?: "" }, { it.line }, { it.col })))
            // P-155: `FirOverrideChecker.Regular` & co. are `MppCheckerKind.Platform` (the common pass skips them: no override type,
            // visibility, `final` or not-implemented checks), so they run on the user's files after fir2ir. Before it they change how
            // fir2ir links calls to inherited members of a Go stub type (the call keeps an unbound fake-override symbol). The Wasm-only
            // diagnostics of that set and the enum entry check (after fir2ir it reports entries that do implement the member) are dropped.
            // P-507: they also run when the resolution failed with an ambiguity, which an `override` that overrides nothing causes: `put(vararg xs: Int)` (an `IntArray`) next to
            // the inherited `put(vararg xs: T)` of a `Sink<Int>` (an `Array<out Int>`) is two members of one shape, and the error is at the `override`, not at the call.
            fun platformCheckers() {
                for (o in outputs) o.session.runCheckers(o.scopeSession, o.fir.filter { it.sourceFile?.path in userPathSet }, reporter, MppCheckerKind.Platform)
            }
            if (hasErrors(diagnostics)) {
                if (diagnostics.diagnostics.any { it.factory == FirErrors.OVERLOAD_RESOLUTION_AMBIGUITY }) platformCheckers()
                val stubPaths = stubFiles.mapTo(HashSet()) { it.path }
                repair.collect(outputs.flatMap { it.fir }.filter { it.sourceFile?.path in stubPaths }, diagnostics.diagnosticsByFile.filterKeys { it?.path in stubPaths }.mapValues { (_, all) -> all.filter { it.severity == KSeverity.ERROR && !isDropped(it) } })
                return fail()
            }
            // P-198b: the header of the library's files is cut from the resolved FIR before fir2ir, which drops the FIR bodies
            val headerDraft = if (options.headerSources.isEmpty()) null else {
                val wanted = options.headerSources.mapTo(HashSet()) { it.toFile().path }
                HeaderWriter.draft(firFiles.filter { it.sourceFile?.path in wanted })
            }
            if (headerDraft != null && headerDraft.problems.isNotEmpty()) return fail(headerDraft.problems.map { headerDiagnostic(it, options) })

            // S0-09a/b: D1 Int constants, before fir2ir builds (and inlines) the constants from the frontend's 32-bit results
            val constProblems = IntConstRewriter().run(outputs.flatMap { it.fir })
            if (constProblems.isNotEmpty()) return fail(constProblems.map { constDiagnostic(it, options) })
            // P-247: the const initializers as written, before fir2ir replaces them by stubs
            val constDrafts = SourceFormsCollector.constDrafts(firFiles)
            val comments = BodyComments.read(firFiles) // P-547
            val spellings = LiteralSpellings.read(firFiles) // P-542
            val headerPaths = headerFiles.mapTo(HashSet()) { it.path }
            val narrowed = SmartCastReceivers.read(firFiles + outputs.flatMap { it.fir }.filter { it.sourceFile?.path in headerPaths }) // P-514

            // P-809: 0 for the main sources, 1 for the test fixtures, 2 for the tests
            val tests = options.testSources.mapTo(HashSet()) { it.toFile().path }
            val fixtures = options.fixtureSources.mapTo(HashSet()) { it.toFile().path }
            val layer = { path: String -> if (path in tests) 2 else if (path in fixtures) 1 else 0 }
            val laterConsts = if (tests.isEmpty() && fixtures.isEmpty()) emptyMap() else ConstReferences.laterReads(firFiles, layer)

            val ir = try { AllModulesFrontendOutput(outputs).convertToIrAndActualize(
                Fir2IrExtensions.Default,
                Fir2IrConfiguration.forKlibCompilation(configuration, reporter),
                emptyList<IrGenerationExtension>(),
                JsManglerIr,
                Fir2IrVisibilityConverter.Default,
                NoDescriptorBuiltIns,
                ::IrTypeSystemContextImpl,
                null,
                { emptyList() },
            ) } catch (e: Exception) {
                platformCheckers() // an override error in the source may be what fir2ir stumbled over
                if (hasErrors(diagnostics)) return fail()
                throw e
            }
            platformCheckers()
            if (hasErrors(diagnostics)) return fail()

            val userPaths = userSources.map { it.path }
            val userFiles = userPaths.mapNotNull { p -> ir.irModuleFragment.files.firstOrNull { it.fileEntry.name == p } }
            val headerIrFiles = headerFiles.mapNotNull { h -> ir.irModuleFragment.files.firstOrNull { it.fileEntry.name == h.path } }
            PlainReferences.run(ir.irModuleFragment) // P-514
            SmartCastReceivers.mark(userFiles + headerIrFiles, narrowed, ir.irBuiltIns)
            // P-125: a read of a top-level `const val` is its name again, not the folded value; P-198c: also in the inline bodies of a library header, as in its sources
            ConstReferences.run(userFiles + headerIrFiles, laterConsts, layer)
            LiteralSpellings.mark(userFiles, spellings)
            val forms = SourceFormsCollector.collect(userFiles, constDrafts).withComments(comments) // P-247: KDoc and constants as written
            val header = headerDraft?.let { HeaderWriter.finish(it, userFiles) }
            return FrontendResult.Success(ir.irModuleFragment, ir.irBuiltIns, ir.symbolTable, userFiles, collect(diagnostics, options, firFiles, goCasts = goCasts), forms, header, headerIrFiles)
        } catch (e: Throwable) {
            if (e is VirtualMachineError) throw e
            return fail(listOf(Diagnostic(Severity.ERROR, null, 0, 0, "internal compiler error: $e\n" + e.stackTrace.take(15).joinToString("\n") { "    at $it" }, "INTERNAL")))
        }
    }

    /** Wasm interop rules (`WRONG_JS_INTEROP_TYPE`, ...) come with the platform checker set; the dialect needs `external fun` (ADR-0001). */
    private fun isPlatformNoise(d: KtDiagnostic) = FirWasmErrorsDefaultMessages.MAP.containsKey(d.factory) || d.factory == FirErrors.ABSTRACT_MEMBER_NOT_IMPLEMENTED_BY_ENUM_ENTRY

    /** [isPlatformNoise], and the nullable result of a Kotlin member that implements a checked result of a Go interface method (P-315, [NilableResultOverride]). */
    private fun isDropped(d: KtDiagnostic) = isPlatformNoise(d) || NilableResultOverride.allows(d)

    private fun hasErrors(diagnostics: DiagnosticsCollectorImpl) =
        diagnostics.diagnostics.any { it.severity == KSeverity.ERROR && !isDropped(it) }

    /**
     * The diagnostics without the Wasm noise and without the consequences of a failed destructuring in one of the user's [firFiles] ([DestructuringCascade]), with the
     * import messages and hints of [ImportDiagnostics] (P-199). Without the warnings [goCasts] either ([GoInterfaceCasts]).
     */
    internal fun collect(diagnostics: DiagnosticsCollectorImpl, options: FrontendOptions, firFiles: List<FirFile>, clashIds: Set<ClassId> = emptySet(), goCasts: Set<KtDiagnostic> = emptySet()): List<Diagnostic> {
        val root = options.root?.toAbsolutePath()?.normalize()
        val result = ArrayList<Diagnostic>()
        val goModules by lazy(LazyThreadSafetyMode.NONE) { GoModuleHint.modules(root) }
        // P-198f: a warning in a library header is the library's (an inline body or a default of its source): its own compile reports it at the source, as under A
        val headerPaths = options.libraryHeaders.mapTo(HashSet()) { it.toFile().path }
        // P-514: the collector of 2.5 files a diagnostic without a source under no file; it is shown with the file of its context, without a line
        val byFile = LinkedHashMap<KtSourceFile?, MutableList<KtDiagnostic>>()
        for ((file, all) in diagnostics.diagnosticsByFile) for (d in all) byFile.getOrPut(file ?: (d.context as? DiagnosticContext)?.containingFile) { ArrayList() } += d
        for ((file, all) in byFile) {
            val fir = file?.path?.let { p -> firFiles.firstOrNull { it.sourceFile?.path == p } }
            val header = file?.path in headerPaths
            // P-240 (GK-062): what the frontend makes of a clash of private classes is reported as the clash
            val kept = all.filterNot { isDropped(it) || it in goCasts || header && it.severity != KSeverity.ERROR }.let { k -> if (clashIds.isEmpty() || fir == null) k else PrivateClassClash.consequences(fir, k, clashIds).let { dropped -> k.filterNot { it in dropped } } }
            val list = if (fir == null) kept else DestructuringCascade.consequences(fir, kept).let { dropped -> kept.filterNot { it in dropped } }
            // the import messages and hints (P-199) concern the user's files and the binding stubs, not the stdlib
            val rewritten = if (file?.path?.startsWith(StdlibSources.PREFIX) == true) list.map { it to null } else ImportDiagnostics.rewrite(fir, list) { goModules }
            val text by lazy(LazyThreadSafetyMode.NONE) { runCatching { file!!.getContentsAsStream().use { it.readBytes().toString(Charsets.UTF_8) } }.getOrDefault("") }
            val shown = file?.let { displayPath(it.path ?: "", root) }
            for ((d, message) in rewritten) {
                val (line, col) = if (d is KtDiagnosticWithoutSource) 0 to 0 else d.firstRange.let { lineCol(text, it.startOffset) }
                result += Diagnostic(severity(d.severity), shown, line, col, message ?: AmbiguityMessages.render(d) ?: ContextualReferences.render(d) ?: VarargOverride.render(d) ?: ArrayDequeMismatch.render(d) ?: LinkedMismatch.render(d) ?: d.renderMessage(), d.factoryName)
            }
        }
        // P-810: after an ambiguity the platform checkers run on the bodies too, and two of them are also [UserCheckers]
        return result.distinct().sortedWith(compareBy({ it.file ?: "" }, { it.line }, { it.col }))
    }

    /** P-240 (GK-062): the clash [c] at each of its declarations after the first, naming the first one's file. */
    private fun clashDiagnostics(c: PrivateClassClash.Clash, options: FrontendOptions): List<Diagnostic> {
        val root = options.root?.toAbsolutePath()?.normalize()
        val (firstFile, first) = c.declarations.first()
        val firstPath = displayPath(firstFile.sourceFile?.path ?: "", root)
        return c.declarations.drop(1).filter { it.first !== firstFile }.map { (file, d) ->
            val text = runCatching { file.sourceFile!!.getContentsAsStream().use { it.readBytes().toString(Charsets.UTF_8) } }.getOrDefault("")
            val (line, col) = lineCol(text, d.source?.startOffset ?: 0)
            val path = displayPath(file.sourceFile?.path ?: "", root)
            Diagnostic(Severity.ERROR, path, line, col,
                "Go packages share one namespace: ${PrivateClassClash.describe(first)} in $firstPath and ${PrivateClassClash.describe(d)} in $path are one name in the package; rename one of them",
                "PRIVATE_CLASS_CLASH")
        }
    }

    /** P-198b: a declaration that the library header cannot write, at its place in the library's file. */
    private fun headerDiagnostic(p: HeaderWriter.Problem, options: FrontendOptions): Diagnostic {
        val (line, col) = lineCol(p.text, p.offset)
        return Diagnostic(Severity.ERROR, displayPath(p.path, options.root?.toAbsolutePath()?.normalize()), line, col, p.message, "LIBRARY_HEADER")
    }

    private fun constDiagnostic(p: ConstProblem, options: FrontendOptions, code: String = "INT_CONST_64BIT"): Diagnostic {
        val file = p.file ?: return Diagnostic(Severity.ERROR, null, 0, 0, p.message, code)
        val text = runCatching { file.getContentsAsStream().use { it.readBytes().toString(Charsets.UTF_8) } }.getOrDefault("")
        val (line, col) = lineCol(text, p.offset)
        return Diagnostic(Severity.ERROR, displayPath(file.path ?: "", options.root?.toAbsolutePath()?.normalize()), line, col, p.message, code)
    }

    private fun displayPath(path: String, root: Path?): String {
        if (path.startsWith(StdlibSources.PREFIX) || root == null) return path
        val p = Path.of(path).toAbsolutePath().normalize()
        return if (p.startsWith(root)) root.relativize(p).toString() else path
    }

    private fun severity(s: KSeverity) = when (s) {
        KSeverity.ERROR -> Severity.ERROR
        KSeverity.WARNING, KSeverity.FIXED_WARNING -> Severity.WARNING
        else -> Severity.INFO
    }

    private fun lineCol(text: String, offset: Int): Pair<Int, Int> {
        var line = 1
        var lineStart = 0
        for (i in 0 until minOf(offset, text.length)) if (text[i] == '\n') { line++; lineStart = i + 1 }
        return line to (offset - lineStart + 1)
    }
}

/**
 * P-322 (ADR-0001 amendment): the collector that the frontend and fir2ir report into, [inner] without the web rules that an external interface has no run-time type
 * (`CANNOT_CHECK_FOR_EXTERNAL_INTERFACE` for `x is Reader`, `UNCHECKED_CAST_TO_EXTERNAL_INTERFACE` for `x as Reader`): they are JS's, and an `external interface`
 * of the dialect is a Go interface (a binding stub), which Go's type assertion tests (S3-08). They are dropped when reported, not afterwards: an error in the
 * collector makes fir2ir leave the calls of inherited members with unbound fake-override symbols (it skips their resolution), so a later drop would not do.
 */
private class ExternalInterfaceChecks(private val inner: DiagnosticsCollectorImpl) : BaseDiagnosticsCollector() {
    override val diagnostics: List<KtDiagnostic> get() = inner.diagnostics
    override val diagnosticsByFile: Map<KtSourceFile?, List<KtDiagnostic>> get() = inner.diagnosticsByFile
    override val hasErrors: Boolean get() = inner.hasErrors
    override val hasWarningsForWError: Boolean get() = inner.hasWarningsForWError
    override fun report(diagnostic: KtDiagnostic?, context: DiagnosticContext) {
        if (diagnostic != null && (diagnostic.factory == FirWebCommonErrors.CANNOT_CHECK_FOR_EXTERNAL_INTERFACE || diagnostic.factory == FirWebCommonErrors.UNCHECKED_CAST_TO_EXTERNAL_INTERFACE)) return
        inner.report(diagnostic, context)
    }
}

/** The default imports of the Wasm JS platform plus `kotlin.jvm.*` (Q1048): `@JvmInline`, `@JvmStatic`, ... resolve without an import, as in Kotlin/JVM. */
private object JvmAwareDefaultImports : DefaultImportsProvider() {
    override val platformSpecificDefaultImports: List<ImportPath> = WasmJsDefaultImportsProvider.platformSpecificDefaultImports + ImportPath.fromString("kotlin.jvm.*")
    override val excludedImports: List<FqName> get() = WasmJsDefaultImportsProvider.excludedImports
}
