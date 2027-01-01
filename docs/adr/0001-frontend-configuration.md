# 0001 · Frontend configuration: direct in-process FIR to IR, stdlib as sources

## Status

Accepted

## Date

2026-12-01

## Context

Plan §2 / `00-decisions.md` T3 left open how gokt drives the K2 frontend: (a) compile the stdlib to a klib and deserialize it, or (b) run FIR to IR in-process. Constraints: Kotlin 2.4.21 (`kotlin-compiler-embeddable`), a stdlib with **no JVM and no JS code**, and the IR inliner (S2-01) needs the bodies of stdlib `inline` functions. Ticket S0-01 built a throwaway prototype (`spikes/s0-01`) to decide. Facts below were produced by running it, not assumed.

Verified in the 2.4.21 embeddable jar (no switch to unshaded `kotlin-compiler` needed): `cli.pipeline.web.*` (Web/Wasm phases), `fir.pipeline.*` (`convertToIrAndActualize`), `fir.backend.Fir2IrConverter`, `ir.inline.*` (`FunctionInlining`, `InlineFunctionResolver`), `backend.common.*`, `backend.wasm.*`. IntelliJ is shaded under `org.jetbrains.kotlin.com.intellij`.

## Decision

**Option (b): direct in-process FIR to IR. The gokt stdlib is compiled as Kotlin sources, in the same module as the user sources, on every compilation. No klib is produced or read.**

### Session type and entry points

- Wasm-style session: `org.jetbrains.kotlin.cli.common.prepareWasmSessions(...)` with `resolvedLibraries = emptyList()`, `DependencyListForCliModule` without dependencies, one source session. Target stays `WasmTarget.JS` (default). Reason: the Wasm builtins need no JS stdlib; the JS target would need `kotlin.js.*` declarations.
- Sources are parsed with LightTree: `buildResolveAndCheckFirViaLightTree`, since P-255a its three steps (see the amendment) (files = stdlib sources followed by user and generated binding sources).
- FIR to IR: `AllModulesFrontendOutput(outputs).convertToIrAndActualize(Fir2IrExtensions.Default, Fir2IrConfiguration.forKlibCompilation(...), emptyList(), JsManglerIr, Fir2IrVisibilityConverter.Default, DefaultBuiltIns.Instance, ::IrTypeSystemContextImpl, null, { emptyList() })` yields `Fir2IrActualizedResult { irModuleFragment, irBuiltIns, symbolTable, ... }`. This is the body of `WebFir2IrPipelinePhase.transformFirToIr` without the library-descriptor loop.
- Configuration must come from `CompilerConfiguration.create(diagnosticsCollector, messageCollector)` (registers `diagnosticFactoriesStorage` and the extension storage; a bare `CompilerConfiguration()` fails in `createSourceSession`). `LanguageVersionSettingsImpl(LATEST_STABLE, LATEST_STABLE, analysisFlags = ...)` carries the flags, `moduleName` and `wasmCompilation` are set on the configuration.
- LightTree needs the IntelliJ application: `KotlinCoreEnvironment.createForProduction(disposable, configuration, EnvironmentConfigFiles.JS_CONFIG_FILES)` is called once and its result ignored (`@CoreEnvironmentDeprecation`). No stdlib roots are configured.

### Flags

| CLI flag in the research doc | How it is set | Needed |
|---|---|---|
| `-Xstdlib-compilation` | `AnalysisFlags.stdlibCompilation = true` | yes: fir2ir resolves builtins from the module itself (`IrBuiltInsOverFir.moduleDescriptor`), not from `moduleData.dependencies.first()` |
| `-Xallow-kotlin-package` | `AnalysisFlags.allowKotlinPackage = true` | yes: sources declare `package kotlin` |
| (none) | `AnalysisFlags.dontWarnOnErrorSuppression = true` | cosmetic, silences `ERROR_SUPPRESSION` for the bodyless stub declarations |
| `-Xexpect-actual-classes`, `-Xklib-ir-inliner`, `-Xir-module-name`, `-Xsuppress-missing-builtins-error` | not set | no: they only matter for the klib-producing stdlib build |

### Stdlib sources and inline bodies

The stdlib and the user program are one FIR module, hence one `IrModuleFragment`: every stdlib `inline` function **has its body in the same IR tree**. The inliner needs no deserialization. Proof (`:spikes:s0-01:runInline`): stdlib `inline fun <R> run(block: () -> R): R = block()` called from user code is inlined by `FunctionInlining` with a 5-line `InlineFunctionResolver` that returns `symbol.owner` when `isInline && body != null`; the dump shows an `INLINED_BLOCK` whose `inlinedFunctionFileEntry` is the stdlib source file.

Consequence for S2-01: use `ir.inline.FunctionInlining` + a custom `InlineFunctionResolver` (both `public abstract`). The ready-made `PreSerialization*FunctionInlining` classes are `internal` and cannot be used (their names are also crossed: `...IntraModule...` is built with `inlineCrossModuleFunctions = true`).

### Platform checkers

(Changed by P-155 and P-819: the checkers of the kind `Platform` run on the user's files before fir2ir, without the messages about JavaScript. See the amendments below.)

`runPlatformCheckers` (the Wasm-JS/WASI FIR checker set) must **not** be called. Both sets reject things the dialect needs: `external fun` gives `WRONG_JS_INTEROP_TYPE` (JS) or `WASI_EXTERNAL_FUNCTION_WITHOUT_IMPORT` (WASI); Wasm-JS also registers `FirWasmJsCastChecker`/`FirWasmJsEqualityChecker` as session components. The common checkers run inside `resolveAndCheckFir` (`MppCheckerKind.Common`) and are kept. Verified with `:spikes:s0-01:runExternalNoPlatformCheckers`. `runWebKlibCallCheckers` / `WasmKlibCheckers` (IR level, in `WebFir2IrPipelinePhase`) are likewise not called. Go-specific restrictions become gokt diagnostics in the backend (CLAUDE.md convention), not FIR checkers.

### Internal APIs used (S9.2 upgrade checklist)

All FIR/CLI items live only in `:compiler:frontend-bridge` (T11); IR items may be used in `:compiler:backend`.

| Area | Class / function | Package | Where |
|---|---|---|---|
| config | `CompilerConfiguration.Companion.create`, `diagnosticsCollector`, `diagnosticFactoriesStorage` | `org.jetbrains.kotlin.cli` / `.cli.common` | bridge |
| config | `CompilerConfiguration.Internals`, `MessageCollectorAccess` (opt-ins), `languageVersionSettings`, `moduleName`, `messageCollector` | `org.jetbrains.kotlin.config` | bridge |
| config | `wasmCompilation`, `wasmTarget` | `org.jetbrains.kotlin.js.config`, `org.jetbrains.kotlin.wasm.config` | bridge |
| flags | `AnalysisFlags.stdlibCompilation`, `.allowKotlinPackage`, `.dontWarnOnErrorSuppression`, `LanguageVersionSettingsImpl` (`specificFeatures`), `LanguageFeature.FullValueClasses` / `LanguageFeature.State.ENABLED` (P-347, experimental, KT-84904) | `org.jetbrains.kotlin.config` | bridge |
| environment | `KotlinCoreEnvironment.createForProduction`, `EnvironmentConfigFiles` | `org.jetbrains.kotlin.cli.jvm.compiler` | bridge |
| sessions | `prepareWasmSessions`, `SessionWithSources` | `org.jetbrains.kotlin.cli.common` (`FirSessionConstructionUtils.kt`) | bridge |
| sessions | `DependencyListForCliModule`, `FirWasmSessionFactory` (indirect) | `org.jetbrains.kotlin.fir`, `.fir.session` | bridge |
| FIR | `buildResolveAndCheckFirViaLightTree`, `runPlatformCheckers` (not called), `SingleModuleFrontendOutput`, `AllModulesFrontendOutput` | `org.jetbrains.kotlin.fir.pipeline` | bridge |
| FIR | `KtIoFileSourceFile`, `KtSourceFile`, `DiagnosticsCollectorImpl`, `KtDiagnostic` | `org.jetbrains.kotlin`, `.diagnostics.impl` | bridge |
| FIR | `AmbiguityMessages`: `KtDiagnosticWithParameters1/2/3`, `FirDiagnosticRenderers.SYMBOL`, `FirBasedSymbol`, `FirCallableSymbol.callableId`, `FirConstructorSymbol`, `FirNamedFunctionSymbol` with `valueParameterSymbols` / `typeParameterSymbols`, `ConeTypeParameterType.lookupTag` (P-871), `CallableId.isLocal` (opt-in `ClassIdBasedLocality`), `asSingleFqName` | `org.jetbrains.kotlin.diagnostics`, `.fir.analysis.diagnostics`, `.fir.symbols[.impl]`, `.name` | bridge (`frontend/AmbiguityMessages.kt`, P-162) |
| FIR | `MissingFeatures`: `FirErrors.UNSUPPORTED_FEATURE` (parameter `Pair<LanguageFeature, LanguageVersionSettings>`), `DATA_CLASS_COPY_VISIBILITY_WILL_BE_CHANGED`, `UNSUPPORTED_ARRAY_LITERAL_OUTSIDE_OF_ANNOTATION`, `LanguageFeature.presentableName`, `KtSourceElement.elementType`; in the test the message maps `FirErrorsDefaultMessages`, `FirWebCommonErrorsDefaultMessages`, `FirWasmErrorsDefaultMessages` (`factories`, `KtDiagnosticRenderer.message`) | `org.jetbrains.kotlin.config`, `.diagnostics`, `.fir.analysis.diagnostics` | bridge (`frontend/MissingFeatures.kt`, P-805) |
| FIR | `DestructuringCascade`: `FirVisitorVoid`, `FirFile.sourceFile`, `FirBlock.statements`, `FirDoWhileLoop`, `FirProperty` (`isLocal`, `initializer`, `symbol`), `FirFunction.valueParameters`, `FirNamedFunction`, `FirClass.declarations` (opt-in `DirectDeclarationsAccess`), `FirCallableDeclaration.symbol.callableId`, `FirCatch.parameter`, `FirWhenExpression`, `FirComponentCall`, `FirQualifiedAccessExpression` (`explicitReceiver`, `calleeReference`), `FirSmartCastExpression`, `FirWrappedExpression`, `FirErrorNamedReference`, `FirResolvedNamedReference.resolvedSymbol`, `FirReference.isError`, `resolvedType`, `ConeErrorType`, `SpecialNames.ITERATOR`, `KtNodeTypes.DESTRUCTURING_DECLARATION_ENTRY` / `FOR`, `KtSourceElement.elementType`, `KtDiagnosticWithSource.element`, `FirErrors.COMPONENT_FUNCTION_MISSING` / `UNRESOLVED_REFERENCE` | `org.jetbrains.kotlin.fir.visitors`, `.fir.declarations`, `.fir.expressions`, `.fir.references`, `.fir.types`, `.fir.symbols`, `.name`, `org.jetbrains.kotlin`, `.diagnostics`, `.fir.analysis.diagnostics` | bridge (`frontend/DestructuringCascade.kt`, P-193) |
| FIR | `ImportDiagnostics`: `FirFile.imports`, `FirImport` (`importedFqName`, `aliasName`, `isAllUnder`, `source`), `getSourceForImportSegment` (`FirSourceUtils.kt`), `FirQualifiedAccessExpression` (`explicitReceiver`, `calleeReference`), `FirPropertyAccessExpression`, `FirCallableReferenceAccess`, `FirNamedReference.name`, `FirReference.isError`, `FirUserTypeRef.qualifier` (`FirQualifierPart.name` / `source`), `FirResolvedTypeRef.delegatedTypeRef`, `ConeKotlinType.hasError`, `ConeClassLikeType.lookupTag.classId`, `KtSourceElement.kind` / `elementType`, `KtRealSourceElementKind`, `KtNodeTypes.DOT_QUALIFIED_EXPRESSION` / `REFERENCE_EXPRESSION`, `KtDiagnostic.factory` / `firstRange` / `renderMessage`, `KtDiagnosticWithParameters1/2/3`, `FirErrors.UNRESOLVED_REFERENCE` (parameters name, operator, receiver type) / `UNRESOLVED_IMPORT` (name) / `FUNCTION_CALL_EXPECTED` (name) / `PACKAGE_CANNOT_BE_IMPORTED`, `Name.render` / `FqName.pathSegments`; P-240: `FirDeclaration.moduleData.session`, `FirSession.symbolProvider.getClassLikeSymbolByClassId`, `FirClassLikeSymbol.fir` (opt-in `SymbolInternals`), `FirRegularClass` (`declarations`, opt-in `DirectDeclarationsAccess`; `superTypeRefs` with `coneType`), `FirProperty` / `FirNamedFunction` `.name`, `FirDeclaration.annotations` with `toAnnotationClassIdSafe` / `getStringArgument`, `FirFunctionCall`, `FirResolvedNamedReference.resolvedSymbol`, `FirCallableSymbol.callableId`, `CallableId` / `ClassId`; P-295: `FirResolvedQualifier.qualifierSymbol`, `FirTypeAliasSymbol` (`classId`), `FirErrors.CONFLICTING_IMPORT`, `FirSymbolProvider.getClassLikeSymbolByClassId` | `org.jetbrains.kotlin.fir.declarations`, `.fir.analysis`, `.fir.expressions`, `.fir.references`, `.fir.types`, `.fir.visitors`, `.fir.resolve.providers`, `.fir.symbols`, `org.jetbrains.kotlin`, `.diagnostics`, `.fir.analysis.diagnostics`, `.name` | bridge (`frontend/ImportDiagnostics.kt`, P-199, P-240, P-295) |
| FIR | `PrivateClassClash`: `FirFile.declarations` (opt-in `DirectDeclarationsAccess`), `FirRegularClass` (`classKind`), `FirTypeAlias`, `FirClassLikeDeclaration` (`symbol.classId`, `status.visibility`), `Visibilities.Private`, `ClassKind`, `FirVisitorVoid`, `FirFunctionCall.calleeReference` as `FirResolvedNamedReference.resolvedSymbol`, `FirClassLikeSymbol.classId`, `FirCallableSymbol.callableId`, `ConeClassLikeType.lookupTag.classId`, `ConeKotlinType.typeArguments` / `ConeKotlinTypeProjection.type`, `KtDiagnosticWithParameters1..4`, `FirErrors.REDECLARATION` / `CLASSIFIER_REDECLARATION` / `NONE_APPLICABLE` / `INVISIBLE_REFERENCE` / `INAPPLICABLE_CANDIDATE` / `UNRESOLVED_REFERENCE` / `TYPE_MISMATCH` / `ARGUMENT_TYPE_MISMATCH` / `INITIALIZER_TYPE_MISMATCH` / `RETURN_TYPE_MISMATCH` / `ASSIGNMENT_TYPE_MISMATCH` / `NO_VALUE_FOR_PARAMETER` / `TOO_MANY_ARGUMENTS` / `NAMED_PARAMETER_NOT_FOUND` | `org.jetbrains.kotlin.fir.declarations`, `.fir.expressions`, `.fir.references`, `.fir.symbols.impl`, `.fir.types`, `.fir.visitors`, `.descriptors`, `.diagnostics`, `.fir.analysis.diagnostics`, `.name` | bridge (`frontend/PrivateClassClash.kt`, P-240) |
| FIR | `NilableResultOverride` (P-315): `FirErrors.RETURN_TYPE_MISMATCH_ON_OVERRIDE` (parameters overriding / overridden symbol), `KtDiagnosticWithParameters2`, `FirNamedFunctionSymbol` (`resolvedReturnType`, `resolvedAnnotationsWithArguments`, `moduleData.session`), `FirAnnotation.toAnnotationClassIdSafe` / `getStringArgument` / `findArgumentByName`, `FirLiteralExpression.value`, `ConeClassLikeType` (`typeArguments`, `withArguments`), `ConeKotlinType.withNullability`, `isNothingOrNullableNothing`, `isSubtypeOf`, `FirSession.typeContext` | `org.jetbrains.kotlin.diagnostics`, `.fir.analysis.diagnostics`, `.fir.declarations`, `.fir.expressions`, `.fir.symbols.impl`, `.fir.types`, `.name` | bridge (`frontend/NilableResultOverride.kt`, P-315) |
| parser | `SourceNames`: `KotlinLightParser.buildLightTree` (no source file, no error listener), `FlyweightCapableTreeStructure` (`root`), `LighterASTNode` (`tokenType`, `startOffset`, `endOffset`), `getChildren` (`LightTreeUtils.kt`), `KtNodeTypes.IMPORT_DIRECTIVE` / `IMPORT_ALIAS` / `PACKAGE_DIRECTIVE` / `DOT_QUALIFIED_EXPRESSION` / `REFERENCE_EXPRESSION` / `CALL_EXPRESSION` / `USER_TYPE` / `TYPE_ARGUMENT_LIST` / `FUN` / `TYPE_REFERENCE` / `TYPE_PARAMETER_LIST` / `VALUE_PARAMETER_LIST` / `FILE_ANNOTATION_LIST` / `ANNOTATION` / `ANNOTATION_ENTRY` / `CONSTRUCTOR_CALLEE` / `VALUE_ARGUMENT_LIST` / `VALUE_ARGUMENT` / `VALUE_ARGUMENT_NAME` / `STRING_TEMPLATE` / `LITERAL_STRING_TEMPLATE_ENTRY` / `ESCAPE_STRING_TEMPLATE_ENTRY` (P-205), `KtTokens.COMMENTS` / `DOT` / `IDENTIFIER` / `MUL` / `OPEN_QUOTE` / `CLOSING_QUOTE`, `TokenType.WHITE_SPACE` / `ERROR_ELEMENT`, `TokenSet` | `org.jetbrains.kotlin.parsing`, `org.jetbrains.kotlin.com.intellij.lang` / `.util.diff` / `.psi[.tree]`, `org.jetbrains.kotlin.util`, `org.jetbrains.kotlin`, `.lexer` | bridge (`frontend/SourceNames.kt`, P-200, P-205) |
| environment | `KotlinCoreEnvironment.getOrCreateApplicationEnvironmentForProduction`, `setupIdeaStandaloneExecution` (`compat.kt`): the IntelliJ application alone, for the parser | `org.jetbrains.kotlin.cli.jvm.compiler` | bridge (`Pipeline.parserReady`, P-205) |
| fir2ir | `convertToIrAndActualize`, `Fir2IrActualizedResult`, `Fir2IrConfiguration.forKlibCompilation`, `Fir2IrExtensions.Default`, `Fir2IrVisibilityConverter.Default` | `org.jetbrains.kotlin.fir.pipeline`, `.fir.backend` | bridge |
| fir2ir | `JsManglerIr`, `IrTypeSystemContextImpl`, `DefaultBuiltIns.Instance` | `org.jetbrains.kotlin.ir.backend.js.lower.serialization.ir`, `.ir.types`, `.builtins` | bridge |
| inliner | `FunctionInlining`, `InlineFunctionResolver`, `PreSerializationLoweringContext`, `PreSerializationSymbols.Impl`, `BodyLoweringPass` | `org.jetbrains.kotlin.ir.inline`, `.backend.common`, `.backend.common.ir` | backend |
| fir2ir | `wasInlined` (`IrConst` attribute set by fir2ir's `ConstInliner`) | `org.jetbrains.kotlin.fir.pipeline` | bridge (`ConstReferences`, P-125) |
| FIR / IR | `SourceForms` (P-247): `IrMetadataSourceOwner.metadata`, `FirMetadataSource` (`.fir`), `FirDeclaration.source`, `KtLightSourceElement` (`lighterASTNode`, `treeStructure`), `KtRealSourceElementKind`, `KtFakeSourceElementKind.PropertyFromParameter`, `getChildren` (`LightTreeUtils.kt`), `KtTokens.DOC_COMMENT`, `KtNodeTypes.INTEGER_CONSTANT` / `PREFIX_EXPRESSION` / `OPERATION_REFERENCE`, `TokenType.WHITE_SPACE`, `FirRegularClass.declarations` / `FirEnumEntry` (opt-in `DirectDeclarationsAccess`), `FirProperty` (`initializer`, `symbol`, `returnTypeRef.coneType.classId`, `isConst`), `FirLiteralExpression` (`kind`, `value`, `source`), `ConstantValueKind`, `FirFunctionCall` (`calleeReference.toResolvedCallableSymbol`, `explicitReceiver`, `argumentList`), `FirPropertyAccessExpression`, `FirPropertySymbol`, `StandardClassIds`. The constant initialisers are read **before** fir2ir: fir2ir replaces a converted property's FIR initializer with `FirExpressionStub` | `org.jetbrains.kotlin`, `.fir.backend`, `.fir.declarations`, `.fir.expressions`, `.fir.references`, `.fir.symbols.impl`, `.fir.types`, `.ir.declarations`, `.lexer`, `.util`, `.types` | bridge (`SourceForms.kt`; every entry point falls back to no forms on an exception or a `LinkageError`) |
| FIR / IR | `LibraryHeader` (P-198b): `FirFile.declarations` / `FirRegularClass.declarations` (opt-in `DirectDeclarationsAccess`), `FirDeclaration.source` as `KtLightSourceElement` (`lighterASTNode`, `treeStructure`), `FlyweightCapableTreeStructure.toString`, `getChildren` (`LightTreeUtils.kt`), `KtRealSourceElementKind`, `KtFakeSourceElementKind.PropertyFromParameter`, `KtNodeTypes.BLOCK` / `PROPERTY_ACCESSOR` / `PROPERTY_DELEGATE` / `VALUE_PARAMETER_LIST` / `TYPE_REFERENCE` / `VALUE_ARGUMENT_LIST`, `KtTokens.EQ` / `IDENTIFIER` / `COMMENTS`, `TokenType.WHITE_SPACE`, `FirMemberDeclaration.visibility` / `isInline` / `isConst` / `isSealed`, `Visibilities.Private` / `PrivateToThis` / `Local`, `FirCallableSymbol.unwrapFakeOverrides`, `FirResolvedNamedReference.resolvedSymbol`, `toResolvedCallableSymbol`, `FirConstructorSymbol.typeAliasConstructorInfo`, `ConeClassLikeLookupTag.toSymbol`, `FirResolvedQualifier.qualifierSymbol`, `FirAnonymousObjectExpression`, `FirAnonymousInitializer`, `FirField`, `FirBackingField`, `FirEnumEntry.initializer`, cone types (`ConeClassLikeType`, `ConeTypeParameterType`, `ConeDefinitelyNotNullType`, `ConeFlexibleType`, `ConeIntersectionType`, `ConeCapturedType`, `ConeKotlinTypeProjection`, `ProjectionKind`, `abbreviatedType`, `customAnnotations`, `functionTypeKind`, `FunctionTypeKind`, `isExtensionFunctionType`, `contextParameterNumberForFunctionType`, `isMarkedNullable`), `ClassId.isLocal` (opt-in `ClassIdBasedLocality`), `FirAnnotation.argumentMapping`, `FirLiteralExpression` / `ConstantValueKind`, `FirCollectionLiteral`, `FirVarargArgumentsExpression`, `FirGetClassCall`, `StandardClassIds.Annotations`; after fir2ir `IrMetadataSourceOwner.metadata` as `FirMetadataSource` (`.fir`) | `org.jetbrains.kotlin`, `.fir.*`, `.lexer`, `.util`, `.name`, `.types`, `.ir.declarations` | bridge (`frontend/LibraryHeader.kt`) |
| IR | `IrModuleFragment`, `IrBuiltIns`, `dump()`, `KtDiagnosticReporterWithImplicitIrBasedContext` | `org.jetbrains.kotlin.ir.*` | backend / driver (`irDump`) |

### Rules for the stub stdlib (details in `docs/research/s0-01-builtins.md`)

- Eager builtin set (all primitives, 9 array classes, ~30 collection/reflect/function interfaces, `Enum`, `Annotation`, `Deprecated`, `Comparable`, `Throwable`) must exist; fir2ir throws `Class ... is not found` otherwise.
- `Enum` constructor parameters need default values.
- Bodyless declarations use `@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", ...)` (as the JVM builtins do) or real bodies.

### Int constant folding (input for S0-09)

- `const val K = 2147483647 + 1` is folded **in the frontend** to `-2147483648` (32-bit wrap) by `FirExpressionEvaluator` (`org.jetbrains.kotlin.fir.expressions`, `isCompileTimeBuiltinCall`: callee must be `fromStdlib()` and match a built-in operation table keyed on `callableId` and operand types). Same evaluator for annotation arguments and default values.
- Plain expressions (`val a = 2147483647 + 1`, `1 + 2 * 3`) are **not** folded by FIR or fir2ir: the IR keeps `CALL Int.plus` with `CONST Int` arguments (`:spikes:s0-01:runFold`). Folding of those happens only in IR lowerings we choose to run (`ConstEvaluationLowering`).
- No flag that changes the width or disables the evaluator was found in the evaluator source (only the `IntrinsicConstEvaluation` language feature switches between table lookup and `@IntrinsicConstEvaluation`-annotated functions; not tested). Integer literal typing (ILT, `2147483648` typed as `Long`) is frontend logic too; not tested. If D1 (`Int` = 64-bit) is kept, `const val` arithmetic and literal range checks need a decision in S0-09 (options: reject/diagnose in the bridge by walking FIR, or re-evaluate `const` initializers from the IR).

## Consequences

- **S0-02** (bridge): implement exactly the pipeline above behind `FrontendBridge`; expose `IrModuleFragment` + `IrBuiltIns` + our own diagnostics type, never FIR types. Delete `spikes/` afterwards. Configuration/opt-in details in this ADR are the starting point.
- **S0-03** (stdlib): the stdlib is a plain source directory with `package kotlin...` declarations; no klib, no Gradle task that compiles it to an artifact. `:stdlib` only packages the `.kt` files (and `rt/` Go runtime). Start from the eager list in the builtins doc. Frontend cost grows with stdlib size on every run; spike with 16 tiny files: about 1.7 s wall including JVM start. Re-measure after S2; klib caching (option a) stays the escape hatch (Q23).
- **S2-01** (inliner): bodies are available for free; write a gokt `InlineFunctionResolver` (and own `PreSerializationSymbols`, since the Web/Wasm ones eagerly require `kotlin.internal.SharedVariableBox`, `...SyntheticConstructorMarker`; they are unused for Go). Do not run `SharedVariablesLowering`.
- `docs/spec/01-pipeline.md` flow shows "gokt stdlib klib/IR" as an input to FIR; it is actually "stdlib sources" in the same FIR session. Update the diagram when S0-02 lands (not changed by the spike).
- Dialect doc: no user-visible change.
- Risks: (1) error-suppression for bodyless stubs is officially unspecified; (2) `DefaultBuiltIns.Instance` reads descriptor builtins from the compiler's own classpath (Q20); (3) every Kotlin bump may move the internals listed above.

## Alternatives rejected

- **(a) klib then deserialize** (`WebKlibSerializationPipelinePhase`, `WebIrLoadingPipelinePhase`, `WebKlibInliningPipelinePhase` exist in the jar): gives incremental stdlib builds and pre-inlined bodies, but needs the klib writer, `JsFactories` descriptor loading, mangler consistency, `-Xklib-ir-inliner` semantics and the `NonLinkingIrInlineFunctionDeserializer` path for cross-module inline bodies, plus a stdlib build step in Gradle. None of it is needed to reach the milestone M0 goal. Not prototyped (time-box); revisit if stdlib compile time dominates (Q23).
- **JS-like session** (`prepareJsSessions`): needs the JS builtins/`kotlin.js` declarations and JS checkers; no benefit.
- **Common/metadata session**: no fir2ir for platform code; actualization pipeline unnecessary here.
- **Reusing `WasmPreSerializationLoweringContext`**: constructing it throws (`kotlin/internal/SharedVariableBox is not found`); a gokt context is a few lines (see `spikes/s0-01/.../Main.kt` `runInliner`).
- **Switching to unshaded `kotlin-compiler`**: not needed, all required classes are in the embeddable jar.

## Implemented in S2-01

The inliner runs inside `:compiler:backend` as the first lowering (`InlinePhase`): `FunctionInlining` with an own `InlineFunctionResolver`
(any `isInline` function with a body in the one module, stdlib and user code alike) and an own `PreSerializationLoweringContext` /
`PreSerializationSymbols.Impl` (everything coroutine- or shared-variable-related fails loudly if ever asked for). Lambda arguments are
upgraded to `IrRichFunctionReference` first (Q59). `ReturnableBlocks` turns the resulting returnable blocks into plain blocks. The S0-01
spike is deleted (`spikes/`, its Gradle include); nothing else referenced it. `:compiler:frontend-bridge` is unchanged.

## Added in S3-14

`frontend/ValueClassGuard.kt` (bridge only) read the FIR of value classes before fir2ir: fir2ir threw the internal error "Value class has no
representation" on a value class with other than one primary-constructor parameter, so such a class was reported as an unsupported construct
instead.

## Amended in P-347 (ADR-0055)

The session enables `LanguageFeature.FullValueClasses` (`LanguageVersionSettingsImpl(..., specificFeatures = ...)`), as the IDE model does with
`-XXLanguage:+FullValueClasses` (ADR-0010, ADR-0026): fir2ir represents a value class with several properties (`FullValueClassRepresentation`, generated
members of origin `GENERATED_FULL_VALUE_CLASS_MEMBER`, an IR API the backend reads). `ValueClassGuard` and its FIR APIs are gone. The feature is
experimental (`sinceVersion = null`): a Kotlin upgrade re-checks it (`docs/release.md`, Kotlin upgrade step 3; Q813), the value-class goldens are the net.

## Added in P-125

`frontend/ConstReferences.kt` (bridge only) uses one more internal: `org.jetbrains.kotlin.fir.pipeline.wasInlined`, the attribute that fir2ir's `ConstInliner` sets on an `IrConst` it made from a read of a `const val` (the constant keeps the offsets of the read). The pass reads the source text at those offsets and, for the plain name of a unique top-level `String` / `Int` / `Long` / `Boolean` const with the same value, puts the read back as the property's getter call, so the Go code says `SCHEMA` instead of repeating the text. It depends on the `ConstInliner` behaviour (the marker, use-site offsets). If a Kotlin bump removes or changes it, the pass is fail-safe: the marker missing (null) or a `LinkageError` / any exception, an unreadable source file, or a name that does not match leaves the constants folded, the same Go with the value inlined; only the goldens `const_reference`, `int_consts`, `int64_semantics` and `toplevel_props` would change.

## Amended in P-155

(The order below, after fir2ir, is replaced by P-819: before it. The cause of the unbound symbols is in the amendment P-819.)

The common checkers (`resolveAndCheckFir`, `MppCheckerKind.Common`) miss the override checks: `FirOverrideChecker.Regular` (return and property type mismatch on override, `final` override, access privilege, `overrides nothing`), `FirNotImplementedOverrideChecker`, `FirImplementationMismatchChecker.Regular` are `MppCheckerKind.Platform` (only their `ForExpectClass` forms are common), so an override with a wider return type compiled silently. The bridge now calls `org.jetbrains.kotlin.fir.pipeline.runCheckers(session, scopeSession, files, collector, MppCheckerKind.Platform)` (an extension of `FirSession`; `runPlatformCheckers` is still not called, the Wasm session components stay unregistered). Constraints found:

- That pass also runs the Wasm checkers (`WRONG_JS_INTEROP_TYPE`, ...). Diagnostics whose factory is in `FirWasmErrorsDefaultMessages.MAP` are dropped from the error gate and from the output (`isPlatformNoise`).
- It runs **after** fir2ir, on the user's files only. Before fir2ir, with a shared or a fresh `ScopeSession`, it makes fir2ir leave an unbound `IrFunctionFakeOverrideSymbol` on calls to inherited members (`List<Byte>.size` in an override of a Go interface method); on the Go stub files alone it did the same. If fir2ir throws, the checkers run in the handler and their errors replace the exception.
- After fir2ir `ABSTRACT_MEMBER_NOT_IMPLEMENTED_BY_ENUM_ENTRY` is reports enum entries with a body that do implement the member (cause not analysed); it is dropped (Q503).
- The stdlib and the stubs are not checked in a build; a one-off run over all files found nothing in the stdlib.

Internal APIs added to the table: `runCheckers` (`org.jetbrains.kotlin.fir.pipeline`), `MppCheckerKind` (`...fir.analysis.checkers`), `FirWasmErrorsDefaultMessages`, `FirErrors` (`...fir.analysis.diagnostics[.wasm]`), `KtDiagnostic.factory` (bridge only).

## Amended in P-162

`frontend/AmbiguityMessages.kt` (bridge only) rewrites the message of the ambiguity errors whose candidates are a `Collection<FirBasedSymbol<*>>` (`OVERLOAD_RESOLUTION_AMBIGUITY`, `ASSIGN_OPERATOR_AMBIGUITY`, `ITERATOR_AMBIGUITY`, `HAS_NEXT_FUNCTION_AMBIGUITY`, `NEXT_AMBIGUITY`, `COMPONENT_FUNCTION_AMBIGUITY`, `DELEGATE_SPECIAL_FUNCTION_AMBIGUITY`): each candidate line gets its fully qualified name, and candidates that are top-level declarations of different packages get the imports that choose one. The diagnostic id is unchanged. Fail-safe: when Kotlin's message does not end with the candidates as `FirDiagnosticRenderers.SYMBOL` renders them (one per line), or anything throws, the message is Kotlin's.

Internal APIs added to the table: `KtDiagnosticWithParameters1/2/3` (`.a`, `.b`, `.c`, `org.jetbrains.kotlin.diagnostics`), `FirDiagnosticRenderers.SYMBOL` (`...fir.analysis.diagnostics`), `FirBasedSymbol`, `FirCallableSymbol.callableId`, `FirConstructorSymbol` (`...fir.symbols[.impl]`), `CallableId.isLocal` with the opt-in `ClassIdBasedLocality`, `CallableId.asSingleFqName`, `ClassId.asSingleFqName` (`org.jetbrains.kotlin.name`).

## Amended in P-193

`frontend/DestructuringCascade.kt` (bridge only) drops the follow-up errors of a destructuring whose destructured expression failed (`val (ctx, cancel) = background().withCancel()` with an unresolved `withCancel`, `for ((i, s) in xs.nosuch())`): the `COMPONENT_FUNCTION_MISSING` errors of its variables and the `UNRESOLVED_REFERENCE` of each call of a variable. It walks the resolved FIR of each user file (kept from `buildResolveAndCheckFirViaLightTree` for `collect`) with the local scopes of the tree, finds the destructurings the way `FirDestructuringDeclarationChecker` does (an entry property whose initializer is a failed `FirComponentCall` on the `<destruct>` property; for a loop, `<destruct> = <iterator>.next()` and the iterable is the receiver of `<iterator>`'s `iterator()`), and matches the diagnostics by factory and source range. It replaces P-187's text scan in the driver. Fail-safe: a destructuring drops only when an error inside its expression is reported that it does not drop itself; an unexpected tree or an exception drops nothing (Kotlin's diagnostics as they are). It depends on the checker reporting at the initializer's source (with LightTree the `next()` call of a loop, whose source is the `in` expression); if that moves, the errors come back, nothing else changes (goldens `destructuring_unresolved_extension`, `destructuring_unresolved_scopes`, `destructuring_unresolved_for`).

Internal APIs added to the table: see the `DestructuringCascade` row.

## Amended in P-199

`frontend/ImportDiagnostics.kt` (bridge only, called from `collect` after `DestructuringCascade`) makes the import messages and hints that the driver made with regexes over the source line of a diagnostic and over its message (P-60, P-165, P-148, P-162, P-180, P-187). It reads the diagnostic's factory and typed parameters (`UNRESOLVED_REFERENCE`'s name, operator and receiver type, `UNRESOLVED_IMPORT`'s and `FUNCTION_CALL_EXPECTED`'s name) and the FIR of the file: the imports with the source range of each segment (`getSourceForImportSegment`, the helper `FirImportsChecker` reports with), the receiver chains of qualified accesses and the qualifiers of user types (an error type keeps the type as written in `delegatedTypeRef`). Diagnostics are matched by the range they are reported at (`firstRange`). The messages are unchanged; forms the regexes missed now get them (a trailing comment, `;`, backticks, an import or a qualified name over several lines, an alias of a Go package import). Fail-safe: an exception while reading the tree leaves Kotlin's messages (the library hints that need only the parameters stay). If a checker moves the range it reports at, the rewrite stops matching and Kotlin's message comes back (goldens `go_import_unbound`, `go_import_unbound_formatting`, `go_package_import_qualifier`, `go_package_import_formatting`, `chan_named_import`, `chan_named_import_formatting`, `unresolved_gokotlin_annotation`, `destructuring_unresolved_extension`).

Internal APIs added to the table: see the `ImportDiagnostics` row.

## Amended in P-200

`frontend/SourceNames.kt` (bridge only) reads the `go.*` and `gokotlin.*` names of a source for the binder (`GoBindings.request`, `ExtSources.usedBy`), which runs before the analysis because the analysis needs the stubs those names select. It parses the text with `KotlinLightParser.buildLightTree`, the parser `LightTree2Fir` uses (non-lazy, so bodies and lambdas are parsed), without a FIR session or resolution, and walks the light tree: the path of each import directive the way `convertImportDirective` collects it (the names of its reference or qualified expression, backticks removed, without `.*` and alias), the selectors of a qualified expression on a receiver-less root (up to the first call, with its callee, or any other selector) and the names of a user type (up to a name with type arguments). Comments, KDoc and string literals are no names of the tree. It needs the IntelliJ application like the analysis (`Pipeline.environmentReady`, now `internal`), so `gokt stubs` creates it too. It replaces the regexes over source lines (`GoBindings.IMPORT` / `QUALIFIED`, the pattern of `ExtSources.usedBy`). Measured (2026-12-11, warm JVM): genki's 53 files (222 kB) parse in about 100 ms (260 ms on the first round), the regexes took 27-98 ms; `GoBindings` parses each text once per build (the request is asked up to five times). If the parser API moves, this file is the one to adapt; the binder's set is pinned by `GoImportScanTest` and `SourceNamesTest`.

Internal APIs added to the table: see the `SourceNames` row.

## Amended in P-205

`frontend/SourceNames.kt` also reads, for the CLI's project layout (through `gokotlin.driver.SourceFacts`, plain types, since the CLI does not see the bridge) and for the `@GoBlankImport` check of `GoBindings`, the package directive, whether the file declares a top-level `fun main(...)` (a `FUN` child of the file named `main`, no receiver type before the name, no type parameters; any modifiers and parameters), the `@file:` annotations with their type as written and their string-literal arguments (plain and raw strings, escapes decoded; a template is no literal), and the 1-based position of every name and annotation (an import at its directive, a qualified name at its root). It replaces `ProjectLayout.PACKAGE` / `MAIN` / `QUALIFIED_GO` and `GoBindings.BLANK_IMPORT`. The parser no longer needs the project environment: `Pipeline.parserReady` creates the IntelliJ application alone (`getOrCreateApplicationEnvironmentForProduction` after `setupIdeaStandaloneExecution`, what `createForProduction` does first), which the analysis then reuses; in a fresh JVM that is about 220 ms instead of 350 ms. Measured: `ProjectLayout.load` of genki (49 files) takes 462 ms in a fresh JVM and about 65 ms warm (Q552).

Internal APIs added to the table: see the `SourceNames` and `parserReady` rows.

## Amended in P-206

No new internal API. The parse of the project layout is no longer paid on every command: `gokotlin.driver.SourceFactsCache` keeps the `SourceFacts` of each source (package, `fun main`, `go.*` names) in `build/gokt/source-facts`, keyed by the SHA-256 of the file's bytes and valid for one toolchain (the class path fingerprint of the build digest); only a file whose content it has not seen is parsed, so a `gokt build` with nothing to do does not create the IntelliJ application (genki, fresh JVM: about 580 ms before, 200-230 ms after; Q552). A missing, damaged or foreign cache is a parse, never another result. `gokt add` of the JVM CLI reads `SourceFacts.declaresMain` too. The two tools without the Kotlin compiler, the native `gokt` launcher (`mainFileOf`) and the Gradle plugin (`programFile`), decide `fun main` with a text rule (`MainDeclaration`, a token scan that skips comments, strings, character literals and bracketed code; the plugin compiles it from `compiler/driver/src/shared`, the launcher has a copy): an exception to "tree, not text" that the owner approved for these two (2026-12-11, Q553 option a), pinned by the corpus `tests/main-detection`, which every detector and the parse run over.

## Amended in P-322

The common checkers of the Wasm session include the web rules for `external` declarations. Two of them reject what the dialect needs: `CANNOT_CHECK_FOR_EXTERNAL_INTERFACE` (an error for `x is Reader`, also a `when` branch) and `UNCHECKED_CAST_TO_EXTERNAL_INTERFACE` (a warning for `x as Reader`). In JS an external interface has no run-time type; in the dialect an `external interface` is a Go interface of a binding stub, which Go's type assertion tests (S3-08, P-322). The bridge reports into `ExternalInterfaceChecks` (`Session.kt`), a `BaseDiagnosticsCollector` around the `DiagnosticsCollectorImpl` that drops these two factories when they are reported. Dropping them afterwards (as `isPlatformNoise` does for the Wasm set) is not enough: with the error in the collector, `convertToIrAndActualize` leaves the calls of inherited members with unbound `IrFunctionFakeOverrideSymbol`s (291 in a program of one `x is Reader`; seen as `should not be called` in the first lowering that reads `symbol.owner`). `EXTERNAL_INTERFACE_AS_REIFIED_TYPE_ARGUMENT` (Q709) is not dropped. If a Kotlin bump moves the rules to other factories, `x is Reader` is an error again (golden `go_iface_to_go_class_cast`).

Internal APIs added: `FirWebCommonErrors` (`org.jetbrains.kotlin.fir.analysis.diagnostics.web.common`), `BaseDiagnosticsCollector` (`org.jetbrains.kotlin.diagnostics.impl`), `DiagnosticContext` (`org.jetbrains.kotlin.diagnostics`), bridge only.

## Amended in P-198b

The library header (ADR-0045, amendment "Amended in P-198b") is drafted from FIR between `resolveAndCheckFir` and fir2ir, because fir2ir's content cleaner replaces FIR bodies and initializers with stubs: what the header keeps is decided by FIR declarations and resolved references, the text is cut at light-tree nodes of the declarations' source elements, and the draft is linked to IR by the `FirMetadataSource` that fir2ir sets. The usages are in the table above (row `LibraryHeader`); all are in the bridge. If a Kotlin bump moves the bodies' cleaning earlier, or stops setting `metadata` on a declaration kind, the goldens `header_library` / `header_cuts` and `LibraryHeaderTest` fail (a slot without IR gets no names, the consumer check of the runner then fails on the program side in P-198c).

## Amended in P-255a

`buildResolveAndCheckFirViaLightTree` is replaced by its three steps `buildFirViaLightTree`, `runResolution` and `runCheckers(MppCheckerKind.Common)`, so that the checkers skip the files of the stdlib (`<stdlib>/`). They are the same for every program and are checked when `gokt` is built: `:stdlib:checkStdlib` (part of `check`) analyses them with `FrontendOptions.checkStdlib`. Binding stubs, library headers and `stdlib/ext` keep the checkers: `StubRepair` works from the errors they report in a stub. In a Kotlin upgrade compare the three calls with `resolveAndCheckFir` (header mode is not used here).

Internal APIs added: `buildFirViaLightTree`, `runResolution`, `SingleModuleFrontendOutput` (constructor), all `org.jetbrains.kotlin.fir.pipeline`, bridge only.

## Amended in P-514 (Kotlin 2.5)

Kotlin 2.5.0 replaces 2.4.21. Of the 332 compiler sources that we use, 77 changed; `docs/research/2026-12-kotlin-2-5-spike.md` lists the changed internals and
`docs/research/2026-12-kotlin-2-5-silent-changes.md` what changes behaviour without a compile error. The parts of the frontend-bridge that this adds:

| Part | Why | Internals |
|---|---|---|
| `PlainReferences` | fir2ir makes an `IrRichFunctionReference` / `IrRichPropertyReference` of every callable reference. The pass rebuilds the plain references, and the block with an adapter function, that the backend reads | `IrRichFunctionReference`, `IrRichPropertyReference`, `IrFunctionReferenceImpl`, `IrPropertyReferenceImpl`, `IrLocalDelegatedPropertyReferenceImpl` |
| `SmartCastReceivers` | fir2ir puts no `IMPLICIT_CAST` around a smart-cast receiver any more, so the generated Go lost what is known about null. The FIR is read before fir2ir, the cast is put back after it. If fir2ir changes the offsets, casts are missing and the Go is less tidy, not wrong | `FirSmartCastExpression`, `IrTypeOperatorCallImpl` |
| `UserCheckers` | `FirTailrecFunctionChecker` left the common checkers (the backends of Kotlin run it, also ours must): run on the user's files, together with two checkers of our own for value classes (ADR-0055, amendment P-514) and one for the annotations of `kotlin.jvm`, which have no effect (ADR-0069) | `DeclarationCheckers`, `CliDiagnosticsCollector`, `DiagnosticCollectorComponents`, `PendingDiagnosticsReporterImpl`, `KtDiagnosticsContainer`, `FirPropertyChecker`, `FirNamedFunctionChecker`, `ExpressionCheckers`, `ExpressionCheckersDiagnosticComponent`, `FirAnnotationChecker`, `KtFakeSourceElementKind.DesugaredNameBasedDestructuring` |
| `lower/IrConsts.kt` (backend) | the constructor of `IrConstImpl` is internal | the factories `IrConstImpl.int` and so on |

Language features set in `Session.kt`: `FullValueClasses` on (as before), **`IntrinsicConstEvaluation` off** (on by default in 2.5). With it the frontend computes `const val` with functions on unsigned
numbers in 32 bits, and `UInt` has 64 here: `4294967295u + 1u` was 0 (P-804 switches it on after `IntConstRewriter` knows them). The feature reads a table (`canEvalOp`) and no longer the annotation
`@IntrinsicConstEvaluation`, so the check of S0-09c for that annotation is replaced: `ConstEvaluationTableTest` calls every integer function of the table in a `const val` and compares the accepted set.
A new function there, or the feature switched on, fails the test.

A diagnostic without a source is filed under no file by the collector of 2.5; `Pipeline.collect` shows it with the file of its context.

## Amended in P-819

The checkers of the kind `Platform` run **before** fir2ir, still on the user's files only. After it they saw no bodies: fir2ir replaces the bodies and initializers in the FIR by stubs, so
`val o = object : A { }` in a function compiled without the members of `A`, an object could override a `final` member, and `UserCheckers` had to repeat two checkers (P-810). These two are gone from it.

**Why P-155 could not do it, and what is different.** `Fir2IrPipeline.runActualizationPipeline` returns before `resolveFakeOverrideSymbols()` when `diagnosticReporter.hasErrors`. The platform set of the
Wasm session reports errors that are no rules of the dialect (`NON_EXTERNAL_TYPE_EXTENDS_EXTERNAL_TYPE` for a class that implements a Go interface, `WRONG_JS_INTEROP_TYPE`). P-155 removed them from the output, not
from the collector, so fir2ir saw an error and left the calls of inherited members unlinked. It is the cause that P-322 found for its two factories. The collector (`DialectCollector` in `Session.kt`, until now
`ExternalInterfaceChecks`) drops all of them when they are reported: the factories of `FirWasmErrorsDefaultMessages`, the two of P-322 and the case of `NilableResultOverride` (P-315). fir2ir therefore never
starts with an error in the collector. It then checks for unbound symbols itself (`checkUnboundSymbols`), so a call that is not linked is an error of the build, not wrong Go.

`ABSTRACT_MEMBER_NOT_IMPLEMENTED_BY_ENUM_ENTRY` is reported now (Q503). It was wrong after fir2ir because `FirNotImplementedOverrideSimpleEnumEntryChecker` tells an entry with a body by its `initializer`, which fir2ir had removed.

The checkers of the kind `Platform` that the session registers in Kotlin 2.5.0 (38), and what each does here. All of them run; none is chosen by hand, so a checker that Kotlin moves into or out of the kind needs no change here.

| Checker | Inside bodies |
|---|---|
| `FirNotImplementedOverrideChecker`, `FirOverrideChecker`, `FirImplementationMismatchChecker`, `FirSupertypesChecker`, `FirMultipleDefaultsInheritedFromSupertypesChecker`, `FirMixedFunctionalTypesInSupertypesChecker`, `FirConflictsDeclarationChecker` | new: errors for anonymous objects and local classes (goldens `local_class_checks*`) |
| `FirNotImplementedOverrideSimpleEnumEntryChecker` | an enum is never local; new at the top level, see above (golden `enum_entry_missing_member`) |
| `FirInlineExposedLessVisibleTypeQualifiedAccessChecker`, `FirInlineExposedLessVisibleTypeChecker`, `FirInlineExposedLessVisibleThisReceiverChecker` | new: errors of Kotlin 2.5 for a private type in an `internal inline` function (golden `inline_less_visible_type`). Where the function was called from another package the Go did not compile |
| `FirExpressionAnnotationChecker` | new: an annotation that is not allowed on an expression |
| `FirExtensionShadowedByMemberChecker`, `FirTypeParameterBoundsChecker`, `FirDslMarkerUseSiteChecker`, `FirParenthesizedLhsVariableAssignmentChecker`, `FirParenthesizedLhsSetOperatorChecker`, the hidden member of `by` in `FirNotImplementedOverrideChecker` | new: the warnings of kotlinc |
| `FirContextParametersDeclarationChecker`, `FirContextualFunctionTypeChecker` | as before (P-810), no longer through `UserCheckers` |
| `FirValueClassDeclarationChecker`, `FirFunInterfaceDeclarationChecker` | nothing new: a local value class or interface is refused by the common checkers first |
| `FirContextParameterInCalledSignatureChecker`, `FirEqualityBoundOverrideChecker`, `FirCompanionExtensionChecker`, `FirVersionOverloadsChecker`, `FirExpectActualDeclarationChecker` | run, silent: they need a language feature, an annotation or `expect` / `actual`, which the dialect does not have |
| `FirVolatileAnnotationChecker`, `FirCommonAtomicReferenceToPrimitiveCallChecker`, `FirCommonAtomicArrayToPrimitiveCallChecker`, `FirCoroutineContextAsContextParameterDeclarationChecker`, `FirCoroutineContextAsContextParameterTypeRefChecker` | run, silent: the stdlib of gokt has no `@Volatile`, `AtomicReference`, `AtomicArray` or `kotlin.coroutines.CoroutineContext` |
| `FirBadInheritedJavaSignaturesChecker`, `FirImplicitReturnTypeAnnotationMissingDependencyChecker`, `FirPackageConflictsWithClassifierChecker` | run, silent in bodies: Java classes, missing dependencies, files |
| `FirWasmExternalInheritanceChecker`, `FirWasmJsInteropTypesChecker` | left out by `DialectCollector`: rules of JavaScript |
| `FirWasmEagerInitializationChecker`, `FirWasmJsNativeInvokeChecker` | run, silent: annotations that the stdlib does not have |

The checkers of the same kind in the JVM set (`FirAccidentalOverrideClashChecker` and ten more), and in the JS and Native sets, are not registered in this session. They are rules of their platforms.

After an error of the common checkers the platform checkers do not run (except after an ambiguity, P-507), where kotlinc shows both at once. The errors come in two rounds, none is lost.

Internal APIs: no new ones. `UserCheckers` no longer uses `FirContextParametersDeclarationChecker`, `FirContextualFunctionTypeChecker` and `TypeCheckers`.
