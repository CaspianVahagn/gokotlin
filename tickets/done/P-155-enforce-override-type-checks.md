# P-155 · The compiler accepts overrides with a wider return type (`String?` for `String`)

| Field | Value |
|---|---|
| Stage / WP | frontend correctness, found 2026-12-10 while checking genki's `tea.Model` override |
| Priority | high (soundness: a Kotlin type error is silently accepted) |
| Depends on | P-154 (the bubbletea showcase and genki rely on the gap until the stub says `Cmd?`) |
| Route | major (needs a look at Kotlin FIR checker internals; ADR-0001 amendment if a new internal API is used) |
| Spec | ADR-0001 (frontend configuration: "common checkers only, `runPlatformCheckers` is deliberately not called", `compiler/frontend-bridge/src/main/kotlin/gokotlin/frontend/Session.kt:48`), CLAUDE.md "never silently wrong Go" |

## Goal
gokotlin reports the override type errors that Kotlin reports, so code that the IDE marks red does not compile with `gokt build` either.

## Problem
Probe (via `./gradlew :compiler:driver:irDump -Pfiles=...`, which does print frontend errors):
```kotlin
interface I { fun s(): String; fun p(): Pair<Int, String> }
class C : I {
    override fun s(): String? = null                     // Kotlin: RETURN_TYPE_MISMATCH_ON_OVERRIDE
    override fun p(): Pair<Int, String?> = Pair(1, null)  // same
}
```
compiles without a diagnostic. The same holds for `typealias Cmd = () -> Int` with `Cmd?` overriding `Cmd`. Callers through `I` get a Go `nil` (or a `*string` where Go expects `string`) where Kotlin promises a value.

## Scope
- in: find which FIR checker reports `RETURN_TYPE_MISMATCH_ON_OVERRIDE` / `PROPERTY_TYPE_MISMATCH_ON_OVERRIDE` / `VAR_TYPE_MISMATCH_ON_OVERRIDE` in Kotlin 2.4.21 and why it does not run in the bridge's session (platform checker set? checker container of the Wasm-style session?). Enable it with the smallest change, or, if enabling platform checkers brings JVM-only noise, add those checkers explicitly; record the API use in ADR-0001.
- in: a short survey of other declaration checks that might be missing for the same reason (visibility of overrides, `final` override, abstract member not implemented, nullability of parameters in overrides): a diagnostic golden per check found missing and fixed, a Q row for each not fixed.
- out: changes to stubs (P-154).

## Acceptance criteria
- [ ] diagnostic golden `override_type_mismatch` (.kt + .err) with the probe above reports the Kotlin errors at the override's `.kt:line:col`
- [ ] the stdlib, every golden and e2e project still compile (fix real violations found, list them in the completion note)
- [ ] ADR-0001 amended if the frontend configuration changes; `docs/dialect.md` sentence if user-visible
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Run after P-154, otherwise `bubbletea_showcase` (`Dsl.kt:61-68`) and the launcher's bubbletea code fail on their `Cmd?` overrides.

## Completion note (2026-12-10)
- Cause: `FirOverrideChecker.Regular`, `FirNotImplementedOverrideChecker` and `FirImplementationMismatchChecker.Regular` are `MppCheckerKind.Platform` (only their `ForExpectClass` forms are common), and the bridge ran only the common pass. So overrides with a wider type, `final` overrides, reduced access, `overrides nothing` and missing implementations were all silently accepted.
- Fix (`frontend-bridge/.../Session.kt`): `FirSession.runCheckers(scopeSession, files, collector, MppCheckerKind.Platform)` on the user's files, after fir2ir (also in the handler when fir2ir throws). Wasm-only diagnostics (`FirWasmErrorsDefaultMessages.MAP`) and `ABSTRACT_MEMBER_NOT_IMPLEMENTED_BY_ENUM_ENTRY` (false positive after fir2ir) are dropped (`isPlatformNoise`, also from the error gate). Before fir2ir (shared or fresh `ScopeSession`, all files or user files) the pass leaves an unbound `IrFunctionFakeOverrideSymbol` in calls such as `List<Byte>.size` inside an override of a Go interface method (go_iface_*), hence the order. ADR-0001 amended ("Amended in P-155").
- Goldens: new `override_type_mismatch` (the ticket probe + typealias `Cmd?` + parameter nullability + property + missing implementation) and `override_modifier_checks` (final, access privilege, val for var, changed parameter list). Changed: `generics_unsupported.err` (Kotlin's warning `Type 'Fixed' is final...` now precedes), `go_iface_missing.err` (Kotlin's "not abstract and does not implement" replaces the backend's unsupported message, which Kotlin now preempts), `go_iface_open_unsupported` (`abstract class Both : Hash, FileInfo` removed: Kotlin reports the clashing `size` result types first; the backend check for it is untested, Q503).
- Real violations in repo sources: none (stdlib and stubs verified by a one-off run over all files; goldens, e2e incl. `bubbletea_showcase`, the launcher sources and its tests compile).
- Not fixed: Q503 (enum entry check dropped, stdlib/stubs not checked in a build).
- Docs: `docs/dialect.md` (Inheritance section), site guide `interfaces-and-inheritance`, ADR-0001.
- Verification: run in a snapshot copy of the tree (other agents rebuild jars in the shared tree, which broke 4 min golden runs with `NoClassDefFoundError`). `goldenTest`: 388 cases, all pass except `go_nullable_vararg`, `go_package_import_qualifier`, `inline_member_generic_class` (fail identically without this change: other tickets in flight); `e2eTest` 23/23; `build` all green except `launcherCheck` step 1 (`gokt/init/templates/gokt.yaml.tmpl` stale from a concurrent template edit, not this ticket); launcher unit tests (`gokt-jvm test` in `launcher/`) pass.
