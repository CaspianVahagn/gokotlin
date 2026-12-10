# P-157 · Reified `as T` / `as? T` lower like non-generic casts (GK-023)

| Field | Value |
|---|---|
| Stage / WP | S3-08 casts, genki findings 2026-12-10 |
| Priority | high |
| Depends on | — |
| Route | scout |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-023"; `docs/dialect.md` casts (S3-08) |

## Goal
`m as T` / `m as? T` with a reified `T` compile after inlining: `m.(*PingA)` (mismatch panics as ClassCastException, as the non-generic cast does) and `p, ok := m.(*PingA)` (nil when not ok).

## Problem
```kotlin
class PingA(val n: Int)
val hs = mutableListOf<(Any) -> String>()
inline fun <reified T> on(noinline f: (T) -> String) { hs.add { m -> if (m is T) f(m as T) else "" } }
inline fun <reified T> on2(noinline f: (T?) -> String) { hs.add { m -> f(m as? T) } }
fun main() { on<PingA> { p -> "a" + p.n }; on2<PingA> { p -> "b" + p?.n }; hs.forEach { println(it(PingA(1))) } }
```
is rejected: `unsupported: cast from PingA to PingA (the operand must be Any or an interface ...; S3-08)`. The check sees the smart-cast-narrowed operand type (or runs before substitution).

## Scope
- in: run the S3-08 operand check on the declared operand type after reified substitution; an identity / upcast (operand already a subtype of the target) is a no-op, no type assertion.
- in: the diagnostic for a cast that stays unsupported names both types correctly and mentions that `if (m is T)` smart casts work.

## Acceptance criteria
- [ ] golden `reified_casts` with the probe above (plus a failing `as T` caught as `ClassCastException` if the non-generic cast supports that) builds and runs
- [ ] identity cast `x as PingA` where `x: PingA` emits no assertion
- [ ] `./gradlew goldenTest` green; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10
- Summary: `IrToGo.typeOperator`: `as` / `as?` of a non-null operand whose static type is a subtype of the target (same Go type) is the value itself; a cast of a user-class operand to an unrelated class asserts on it as `any` (`operatorTarget`); a discarded cast statement is `_ = rt.As[...](...)`; the unsupported message for casts mentions `if (x is T)`. Golden `reified_casts` (probe, identity, CCE). Docs: dialect.md Casts, guide/generics.mdx.
- Deviations from ticket/spec (+ ADR link): none
- Findings / open questions added to docs/open-questions.md: none
- Verification: `./gradlew goldenTest -Pcase=<new case>` PASS; `./gradlew goldenTest :compiler:backend:test :compiler:driver:test`: all failures are in binding / stub / frontend cases (JS interop checks of generated stubs, `generics_unsupported`, `value_class_unsupported`, `override_type_mismatch`, the driver tests that analyse stubs) caused by concurrent uncommitted work in `frontend-bridge/Session.kt` and the stub generator, none by this change; every other golden passes (314 passed).
