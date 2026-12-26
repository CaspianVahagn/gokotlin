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
- [ ] Golden with `zip` as infix for `List`, `Set`, arrays, `IntArray`, `String`, `Sequence`; output of JVM Kotlin
- [ ] the comparison of the modifiers is in the completion note
- [ ] Definition of Done (CLAUDE.md) satisfied
