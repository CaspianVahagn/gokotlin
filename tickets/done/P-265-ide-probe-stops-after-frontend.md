# P-265 · `-PideProbe` ends in a JVM backend crash: `Class kotlin/ranges/ClosedRange is not found` (GK-100)

| Field | Value |
|---|---|
| Stage / WP | genki findings v0.6.2 / v0.7.0 (2026-12-12) |
| Depends on | — |
| Route | scout |
| Spec | ADR-0045 amendment P-189 ("Probe"); `gradle-plugin/src/main/kotlin/gokotlin/gradle/GokotlinPlugin.kt` (~line 146-165); docs/ide.md; genki `docs/gokotlin-findings.md` GK-100 |

> Verified 2026-12-13: reproduced on v0.7.0-alpha in a scratch project; fails even on a hello-world project.

## Goal
`./gradlew -PideProbe --continue :compileKotlin` on a clean project ends `BUILD SUCCESSFUL`, so the probe can serve as a check of what the IDE's analysis reports.

## Scope
- in: the probe runs the JVM backend after the frontend, which needs JVM symbols (`kotlin.ranges.ClosedRange`, `BackendSymbols` / `JvmSymbols`) the gokotlin stdlib (`-no-jdk`) does not have. Stop the probe after the frontend: a compiler option of the Kotlin Gradle plugin that ends after analysis (e.g. `-Xcheck-phase-only` / an equivalent in Kotlin 2.4.21: research which exists), or add the missing declarations only if they are harmless for the gokotlin stdlib (prefer the former); `e: file.kt:` diagnostics still reported.
- out: making the IDE (IntelliJ) analysis itself different.

## Acceptance criteria
- [ ] TestKit test (gradle-plugin): a clean project with `-PideProbe` succeeds; a project with a Kotlin type error fails with the `e: file.kt:line:col` line
- [ ] genki root and `app/` probe green (state the result in the completion note)
- [ ] docs/ide.md / ADR-0045 P-189 amendment updated
- [ ] Definition of Done (CLAUDE.md) satisfied

## Research 2026-12-13 (scout, blocked: needs an owner decision)
- Kotlin 2.4.21 has **no frontend-only switch**: every `-X` flag of `CommonCompilerArguments`, `K2JVMCompilerArguments`, `CommonToolArguments` listed; nearest are `-Xcheck-phase-conditions` (validation only), `-Xdisable-phases`, `-Xlist-phases`, `-Xmetadata-klib`, `-Xheader-mode`, `-XXlenient-mode`. `JvmCliPipeline.createRegularPipeline` always runs `JvmFir2IrPipelinePhase` → `JvmBackendPipelinePhase`; nothing skips the backend.
- Tried on the probe's `freeCompilerArgs` in TestKit (`the IDE model resolves go imports…`): `-Xmetadata-klib` and `-Xheader-mode` both still crash (`JvmBackendPipelinePhase.runLowerings` → `JvmSymbols.<init>` → `SymbolFinder.classSymbol`: `kotlin/ranges/ClosedRange`). The frontend's `e: file:` lines are printed before the crash.
- Options:
  - **A**: with `-PideProbe`, the probe's `compileKotlin` runs the metadata compiler (KGP `KotlinCompileCommon` / `K2MetadataCompiler`): FIR analysis and checkers without Fir2Ir/JVM codegen. To check first: same checkers and `e: file:line:col` output, and acceptance of `-Xstdlib-compilation`, `-no-jdk`, `-XXLanguage:+FullValueClasses`. Task name `compileKotlin` and the generated-stdlib `dependsOn` stay. Size M.
  - **B**: a custom probe task that runs `K2MetadataCompiler` through the Build Tools API. Size M-L.
  - **C**: won't fix: the probe stays "read the `e: file:` lines, the JVM backend failure is expected" (today's TestKit helpers already assert exactly that); document it in docs/ide.md and `CHANGELOG.md`.
  - Rejected: JVM-only declarations (`kotlin.ranges.ClosedRange` and whatever `JvmSymbols` needs next) in the gokotlin stdlib.
- A test update for a future fix exists in the scout's scratch copy `../gokotlin-P-265` (the `probe()` helpers expect a clean probe to succeed); not ported.
- **Owner decision 2026-12-13: option A** (metadata compiler for the probe's `compileKotlin`).
## Completion note (2026-12-13)
Kotlin 2.4.21 has no option that ends the JVM pipeline after the frontend (`-Xmetadata-klib` and `-Xheader-mode` were tried on the probe's `compileKotlin`: both still reach `JvmBackendPipelinePhase` and crash in `JvmSymbols.<init>`; `JvmCliPipeline.createRegularPipeline` has no stop condition, and there is no `-Xcheck-phase-only`). Decision (owner): with `-PideProbe` the analysis runs Kotlin's metadata compiler.
- `gradle-plugin/.../Tasks.kt`: `GoktProbeTask` (`goktProbe`): `javaexec` of `org.jetbrains.kotlin.cli.metadata.KotlinMetadataCompiler` (classpath: the `kotlinCompilerClasspath` configuration of the Kotlin Gradle plugin, 768 MB heap) over the source roots of the `main` Kotlin source set (the same ones the JVM compile saw: sources, tests, stdlib, stubs, library roots). Its `path:line:col: error: msg` lines are printed as `e: file:///abs/path:line:col msg` (warnings as `w:`), any error fails the task. A KotlinCompileCommon task was not used: its configuration is internal to the Kotlin Gradle plugin.
- `GokotlinPlugin.kt`: only with `-PideProbe`, arguments `-Xstdlib-compilation -Xallow-kotlin-package -Xdont-warn-on-error-suppression -XXLanguage:+FullValueClasses -Xtarget-platform=JVM -nowarn` (the metadata compiler rejects the JVM-only `-no-stdlib -no-reflect -no-jdk`; it needs no JDK/stdlib classpath, the gokotlin stdlib sources are the only stdlib). `-Xtarget-platform=JVM` is required: without it 418 false errors (`only top-level functions can be external`, `@WasmImport`). `compileKotlin` of the probe is disabled and depends on `goktProbe`, `goktStdlib` and (for a project with go.mod) `goktStubs`. Normal builds and the IDE import are unchanged.
- Tests (`GokotlinPluginTest`): the `probe` helpers now require a clean probe to be `BUILD SUCCESSFUL` and an erroneous one to fail, in both cases with the `e: file:` lines asserted (type mismatch at its line in the sample, the app and the extension-sources checks); the workspace and root+library probes use `build()`.
- docs/ide.md ("Checking the setup without the IDE"), ADR-0045 P-189 "Probe" bullet updated. Docs site: the probe wording of the IDE page (guide) in `../gokotlinDocs` needs the same change.
- genki root and `app/` probe: not run (genki is not available in this copy).
- Verification: `./gradlew :cli:installDist`; `-p gradle-plugin test --tests` for the IDE-model sample (clean + error), P-45 goktTest, P-173 stubs, P-189 library, P-169 workspace, P-170 single project + added project: pass (P-189 re-run after the helper fix).
