# P-92 · 458 Kotlin compiler warnings in the JVM build

| Field | Value |
|---|---|
| Stage / WP | post-POC (developer experience) |
| Depends on | — |
| Route | drone |
| Spec | CLAUDE.md (conventions), ADR-0001 |

## Goal
`./gradlew build` and the JitPack build log show no compiler warnings, so a new one is noticed.

## Scope
- in: the v0.2.0-alpha.4 JitPack log has 458 `w:` lines: 417 "This declaration needs opt-in ... UnsafeDuringIrConstructionAPI" (module-wide `optIn` in `compiler/backend` and `frontend-bridge`, via `compilerOptions.optIn`), 15 "Cast is redundant", 4 redundant elvis, 6+ unnecessary `!!`, "Condition is always 'false'" (`goast/Qualifiers.kt:19`), unnecessary safe call (`frontend-bridge/Session.kt:131`). Fix them; then consider `allWarningsAsErrors` for the compiler modules.
- out: warnings of generated Go (`go vet` is already clean).

## Acceptance criteria
- [ ] `./gradlew build --rerun-tasks` prints no `w:` lines for the compiler, cli and gradle-plugin modules
- [ ] `./gradlew check` green

## Completion note
- Date: 2026-12-05
- Summary: 458 warnings before, 0 now (`./gradlew build --rerun-tasks --continue`, all modules). The 417 `UnsafeDuringIrConstructionAPI` opt-ins are one module-wide `optIn` (root `build.gradle.kts`: `:compiler:backend`, and the tests of `:compiler:driver` and `:compiler:frontend-bridge`), not per-site annotations. The other 41 are fixed without behaviour change: redundant casts and non-null assertions, a `x == null` and a `type !is IrSimpleType` that are always false, the elvis chain of `TypeMapper.mapFq` (now a `when` with the same order and results), `?.let` on non-null values, `firstRange`, an instance check that is always true, `isSubtypeOfClass` from `kotlin.ir.util`. `allWarningsAsErrors` is set on `:compiler:goast`, `:compiler:frontend-bridge`, `:compiler:backend` and `:compiler:driver`.
- Deviations: the ticket named `frontend-bridge` for the opt-in; the warnings were in `backend` only, and `frontend-bridge` and `driver` tests use the IR API too (needed for warnings as errors). Two reads of `.symbol` on IR annotation calls (`GoCalls.goAlias`, `GoOverloadsLowering`) carry the `@DeprecatedCompilerApi` marker, which names no replacement: opted in module-wide (Q426).
- Findings: Q426.
- Verification: `./gradlew build --rerun-tasks --continue`: BUILD SUCCESSFUL, 0 `w:` lines; all module unit tests pass (cli 55, driver 159, frontend-bridge 18, backend 6, goast 41, tests/runner 31, gradle-plugin 19 incl. the TestKit ones) with 0 failures; `./gradlew launcherCheck` OK.
