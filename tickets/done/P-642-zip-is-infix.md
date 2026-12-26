# P-642 · `zip` is not `infix`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib), after 0.20.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md |

## Goal
`listOf(1, 2) zip listOf("a", "b")` compiles, as in Kotlin.

## Evidence
GG-014 (`~/development/gokotlin/gokt-gg/3d-transform/docs/gokotlin-findings.md`): `'infix' modifier is required on ...`. Confirmed in the source: only the overload of `Sequence` is `infix` (`Transforms.kt`, `Iterables.kt`, `Array.kt`, `ArrayFunctions.kt`, `CharFunctions.kt`). The other standard infix functions that were tried agree with the JVM.

## Scope
- in: `infix` on every `zip` without a transform; compare the modifiers `infix` and `operator` of all stdlib functions with those of Kotlin, not only `zip`

## Acceptance criteria
- [x] Golden with `zip` as infix for `List`, `Set`, arrays, `IntArray`, `String`, `Sequence`; output of JVM Kotlin
- [x] the comparison of the modifiers is in the completion note
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-26
- Summary: `infix` on every `zip` without a transform, on `Comparator.then` / `thenDescending`, and a new `infix fun <T : Comparable<T>> T.compareTo` (`rt.Compare`). Golden `zip_infix`. Comparison of the modifiers: every `fun` of the sources jar of kotlin-stdlib 2.4.21 (common and JVM) against `stdlib/src/kotlin`, by receiver, name and number of parameters. Missing in gokotlin: `infix` of `zip`, `then`, `thenDescending`, `compareTo` (fixed). `operator` is missing only textually, on overrides of `compareTo` that inherit it, and on the two parameter `String.contains(other, ignoreCase)`, which `in` cannot use. Extra in gokotlin: `operator` on members that inherit it in Kotlin (`get`, `set`, `contains`, `iterator`, `next`).
- Deviations from ticket/spec: none
- Findings / open questions added: none
- Verification: golden `zip_infix`, probe SAME with JVM Kotlin (but for the order of a set).
