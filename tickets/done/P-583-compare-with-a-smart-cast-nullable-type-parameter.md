# P-583 · `a > b` with a `T?` that a null test narrowed is Go that does not compile

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening), 0.20.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | ADR-0021 |

## Goal
`fun <T : Comparable<T>> gt(a: T, b: T?): Boolean = b != null && a > b` compiles.

## Evidence (reproduced in lane C, 2026-12-25)
`in call to rt.Compare, type rt.Opt[T] of b does not match inferred type T for T` (an internal error of `gokt`). The IR has no cast node for the smart cast: the argument of `Comparable.compareTo` is the read of the `T?` itself (`IrToGo.compareCall`). `b < a` works. Found by P-550, also before it.

## Scope
- in: both operands of `<`, `<=`, `>`, `>=` and `compareTo` whose type is `T?` where Kotlin has narrowed it: the value of the `rt.Opt`
- in: the same read as the argument of other members of a generic supertype

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin: a parameter, a `val`, the maximum of a list with `var m: T? = null`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: a `T?` that Kotlin narrowed is read as its value wherever a `T` is expected: comparisons and `compareTo` (`compareCall`), `compareValues` (`rt.CompareOpts` for two `T?`), arguments of templates and members, `S : T` widened with `rt.Widen`.
- Deviations from ticket/spec (+ ADR link): none.
- Findings / open questions added to docs/open-questions.md: ticket P-587 (`xs += b` with a narrowed `b: S?`, `S : T`).
- Golden: `compare_narrowed_type_parameter`.
- Verification: output equal to JVM Kotlin, normal and `--prod` (probes and goldens); the related goldens, `:compiler:backend:test`, `:compiler:driver:test`, `:compiler:frontend-bridge:test`, `:checkStdlib`: see the report. The full `goldenTest` runs with the sentinel.
- Docs site: not changed in this lane (shared sources in `../gokotlinDocs`); the text for its pages is in the report to the sentinel.
