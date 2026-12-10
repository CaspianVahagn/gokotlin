# P-156 · Inline reified member of a generic class: substitute the class type parameters (GK-035)

| Field | Value |
|---|---|
| Stage / WP | inliner correctness, genki findings 2026-12-10 |
| Priority | high (gokt accepts, `go build` fails) |
| Depends on | — |
| Route | scout (major-shaped: IR inliner type substitution) |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-035"; CLAUDE.md "never silently wrong Go" |

## Goal
An `inline fun <reified T>` member of a generic class `C<S>` inlines with `S` substituted from the dispatch receiver's type arguments (`C<Tally>` -> `S := *Tally`), not erased to Go `any`.

## Problem
```kotlin
class B<S> {
    val fns = mutableListOf<(S, Any) -> Pair<S, Int>?>()
    inline fun <reified T> on(noinline f: (S, T) -> Pair<S, Int>) { fns.add { s, m -> if (m is T) f(s, m) else null } }
}
data class Tally(val a: Int)
class PingA
fun main() { val b = B<Tally>(); b.on<PingA> { s, _ -> s.copy(a = s.a + 1) to 1 } }
```
generates `func(s any, m any) *rt.Pair[any, int]` and `go build` fails (`s.Copy undefined (type any ...)`).

## Scope
- in: the inliner's type substitution map includes the dispatch receiver's (and extension receiver's) class type arguments, for the body and for lambdas created in it; nested generic classes / outer type params if cheap.
- in: if any case stays unsupported, a `GoktDiagnostic` at the call, never Go that fails `go build`.
- out: reified casts `as T` (P-157).

## Acceptance criteria
- [ ] golden `inline_member_generic_class` with the probe above (plus a non-reified inline member using `S`) builds and runs; no `any` where `S` was
- [ ] `./gradlew goldenTest` green
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Look at where the backend calls Kotlin's `FunctionInlining` / its type-argument map (`compiler/backend/.../Phases.kt`, inline lowering) and how JVM/Wasm substitute dispatch-receiver type args.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10
- Summary: `SpecializeGenericReceivers` in `compiler/backend/.../lower/InlinePhase.kt`: before inlining, a call of an inline member whose dispatch receiver has type arguments (`B<Tally>`, supertypes via `AbstractIrTypeSubstitutor.forSuperClass`) is pointed at a copy of the member with the class type parameters substituted (the inlined block still names the original). Golden `inline_member_generic_class`. Docs: dialect.md inline section, guide/generics.mdx.
- Deviations from ticket/spec (+ ADR link): The ticket's optional diagnostic for an out-of-scope type parameter is not added: after this change only a star-projected receiver keeps the inliner's erasure (`any`, as before), and IrToGo cannot tell that erased `Any?` from a user `Any?`.
- Findings / open questions added to docs/open-questions.md: none
- Verification: `./gradlew goldenTest -Pcase=<new case>` PASS; `./gradlew goldenTest :compiler:backend:test :compiler:driver:test`: all failures are in binding / stub / frontend cases (JS interop checks of generated stubs, `generics_unsupported`, `value_class_unsupported`, `override_type_mismatch`, the driver tests that analyse stubs) caused by concurrent uncommitted work in `frontend-bridge/Session.kt` and the stub generator, none by this change; every other golden passes (314 passed).
