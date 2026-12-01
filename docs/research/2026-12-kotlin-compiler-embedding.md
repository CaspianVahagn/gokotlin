# Research: embedding the Kotlin compiler (2026-12-01)

Input for spike S0-01 / ADR-0001. Paths are for tag `v2.4.21` of github.com/JetBrains/kotlin. Items marked *unverified* must be checked during the spike.

## Versions
| Item | Value |
|---|---|
| Kotlin stable | 2.4.21 (2026-10-08); 2.5.0-RC2 on Central |
| JDK 25 | supported since Kotlin 2.3.0 |
| Gradle range (KGP 2.4) | 7.6.3 – 9.5.0 |
| Embedding artifact | `org.jetbrains.kotlin:kotlin-compiler-embeddable` (IntelliJ shaded to `org.jetbrains.kotlin.com.intellij.*`); jar contents for fir2ir / ir.inline / backend.js *unverified* |
| Go | 1.27.4 latest, local 1.27.2 (`X:nodwarf5`) |
| golang.org/x/tools | v0.53.0 |
| Delve | v1.27.2, not installed locally |

## Stdlib compilation (JS/Wasm precedent)
- config: `libraries/stdlib/build.gradle.kts`
- flags: `-Xstdlib-compilation`, `-Xallow-kotlin-package`, `-Xexpect-actual-classes`, `-Xklib-ir-inliner=intra-module`, `-Xir-module-name=…`, `-Xsuppress-missing-builtins-error`
- builtins sources: `libraries/stdlib/wasm/builtins/kotlin` + `libraries/stdlib/jvm/builtins`; `Unit` and function interfaces in `wasm/src/kotlin`
- fir2ir hard requirement (`Fir2IrBuiltinSymbolsContainer.kt`, fails with "Class not found"): Any, Nothing, Unit, Boolean, Char, Byte, Short, Int, Long, Float, Double, Number, CharSequence, String, Throwable, Array, all `<Primitive>Array`, UByte/UShort/UInt/ULong + arrays, annotations `ExtensionFunctionType`, `NoInfer`
- likely also needed (*unverified*): Enum, Annotation, Comparable, Iterator/Iterable/Collection, ranges/progressions, `kotlin.Function`, `kotlin.coroutines.Continuation`, KProperty/KFunction stubs

## Pipeline entry points
- `compiler/cli/cli-js/src/org/jetbrains/kotlin/cli/pipeline/web/`: `WebConfigurationPhase`, `WebFrontendPipelinePhase` (`prepareJsSessions`/`prepareWasmSessions`, `compileModuleToAnalyzedFir`, `runPlatformCheckers`), `WebFir2IrPipelinePhase` (`transformFirToIr` → `FirResult.convertToIrAndActualize(...)` → `Fir2IrActualizedResult{irModuleFragment, irBuiltIns}`), `WebKlibInliningPipelinePhase`, `WebKlibSerializationPipelinePhase`, `WebIrLoadingPipelinePhase`
- `compiler/fir/fir2ir/src/org/jetbrains/kotlin/fir/backend/Fir2IrConverter.kt`
- drivers: `K2JSCompiler.kt`, `KotlinWasmCompiler.kt`

## Options for ADR-0001
| Option | + | − |
|---|---|---|
| (a) klib, then deserialize | separate stdlib build, incremental, pre-inlined bodies | klib format + linker deps (mangler, BuiltInsPlatform) |
| (b) direct in-process FIR → IR | simpler | stdlib sources recompiled each build until klib added |

Researcher's recommendation: (b) first, with stdlib as a source module compiled with `-Xstdlib-compilation -Xallow-kotlin-package`; add klib serialization later via `WebIrLoadingPipelinePhase`.

## Reusable lowerings
- `compiler/ir/backend.common/.../lower/`: LocalDeclarationsLowering, LocalDeclarationPopupLowering, SharedVariablesLowering, DefaultArgumentStubGenerator, `loops/ForLoopsLowering`, RangeContainsLowering, StringConcatenationLowering, FlattenStringConcatenationLowering, InnerClassesLowering, InitializersLowering, PropertiesLowering, LateinitLowering, EnumWhenLowering, TailrecLowering, FinallyBlocksLowering, ReturnableBlockTransformer, InlineClassDeclarationLowering, ExpectDeclarationsRemoveLowering, ConstEvaluationLowering, AbstractFunctionReferenceLowering, SingleAbstractMethodLowering
- inliner: `compiler/ir/ir.inline/` (`FunctionInlining`, `PreSerializationFunctionInlining`, `SyntheticAccessorLowering`, `CommonLoweringPhases.kt`)
- phase-list templates: `backend.js/.../JsLoweringPhases.kt`, `backend.wasm/.../WasmLoweringPhases.kt` (Wasm order: inline, enums, callable refs, local decls, inner classes, suspend, for-loops, string concat, default args, inline classes, bridges)
- note: SharedVariablesLowering is NOT wanted (Go closures capture by reference natively)

## Prior art
- Dotlin (Kotlin IR → Dart source): https://github.com/copier1/dotlin
- https://discuss.kotlinlang.org/t/how-can-i-create-my-own-compiler-backend/25866
- no Kotlin → Go backend found

## Open
- Delve honouring `//line` for `break file.kt:N`: *unverified* (cmd/compile docs say debuggers see remapped positions). Research suggests absolute paths; spec says relative. S0-07 must test both.
