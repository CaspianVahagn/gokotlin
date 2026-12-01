# S0-03 · Minimal gokotlin stdlib (builtins) + build wiring

| Field | Value |
|---|---|
| Stage / WP | S0.2 (plan) |
| Depends on | S0-01 |
| Route | scout |
| Spec | docs/spec/01-pipeline.md#flow, docs/spec/00-decisions.md |

## Goal
`stdlib/` holds the gokotlin `kotlin.*` declarations and is the **only** stdlib the frontend sees.

## Scope
- in: builtins from `docs/research/s0-01-builtins.md`; `Any`, `Nothing`, `Unit`, `Boolean`, `Int`, `Long`, `Double`, `Char`, `String`, `Array`, `println`; `@GoIntrinsic`-free intrinsic marker for `println` (temporary, S2-06 generalises); Gradle task building it in stdlib-compilation mode per ADR-0001
- out: collections, exceptions, ranges content beyond what the frontend demands (S2, S4)

## Deliverables
- `stdlib/src/kotlin/*.kt` (new), `stdlib/src/gokotlin/Intrinsics.kt` (new): annotation(s) recognised by the backend
- `stdlib/build.gradle.kts`: task `compileStdlib` producing the artifact the driver loads (klib or source set per ADR-0001)
- `stdlib/README.md` (new): layout, rule "every declaration is inline, an intrinsic, or emitted Go"

## Acceptance criteria
- [ ] plan S0.2: S0-02 resolves `kotlin.*` against this stdlib only
- [ ] `./gradlew :stdlib:compileStdlib` green; incremental no-op on second run
- [ ] each non-inline, non-intrinsic stdlib function is listed in README with its Go mapping
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- copy shapes (not bodies) from `libraries/stdlib/wasm/builtins/kotlin`; check license headers (Apache-2.0, keep notices)
- `Int` is 64-bit Go `int` (D1) but Kotlin declarations stay unchanged; semantics live in codegen

<!-- On completion: append below, then `git mv` this file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: `stdlib/src/kotlin/**` (builtins from the S0-01 prototype, cleaned; added `minus div rem unaryMinus inc dec`, bit ops and `toLong/toDouble` conversions for numeric types, `Boolean and/or/xor`, `println()`/`print`) and `stdlib/src/gokotlin/Intrinsics.kt` (`gokotlin.internal.GoBuiltin(go: String)`, used as `@GoBuiltin("fmt.Println")`). `stdlib/README.md` documents layout, the rule, packaging, the Q24 decision and the Go mapping of every bodyless declaration. Packaging: root `build.gradle.kts` task `syncStdlibResources` copies `stdlib/src` plus `index.txt` into the bridge resources; `StdlibSources` loads them from the classpath (works from a jar). `./gradlew :stdlib:checkStdlib` (second run UP-TO-DATE) runs `StdlibCheckTest` in the bridge: stdlib alone analyses to IR with zero errors.
- Deviations from ticket/spec (+ ADR link): the `compileStdlib` task is replaced by `checkStdlib` because ADR-0001 produces no stdlib artifact (stdlib = sources analysed with user code); "incremental no-op" is satisfied by Gradle UP-TO-DATE of `checkStdlib`/`syncStdlibResources`. `stdlib/build.gradle.kts` only applies `base`. Q24 decided: keep `@file:Suppress` for bodyless declarations.
- Findings / open questions added to docs/open-questions.md: Q24 (decision), Q28 (stdlib warnings reach every compile; suppressed in stdlib files, driver should filter).
- Verification: `./gradlew :stdlib:checkStdlib` green; `./gradlew build` green; irDump of hello/fib resolves `kotlin.io.println` and `kotlin.Int.plus/minus` from this stdlib only.
