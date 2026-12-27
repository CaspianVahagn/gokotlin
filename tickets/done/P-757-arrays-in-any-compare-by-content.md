# P-757 · Silently wrong: two arrays in an `Any` are equal keys and list elements when their content is

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/adr/0068-any-pass-through-not-type-guessing.md (point 1) |

## Goal
An array in an `Any` is equal to itself only, as on the JVM, or the difference is documented or reported.

## Evidence
Found by P-755, while running the ways out of its message; the same before it:

```kotlin
val a = arrayOf(1)
println(linkedSetOf<Any>(a, arrayOf(1)).size)                  // JVM 2, Go 1
val xs = listOf<Any>(a, arrayOf(1))                            // a `!in` / `add` loop over a list: JVM 2, Go 1
```

An array and a list are both a Go slice (ADR-0068, Context).

## Scope
- in: `rt.Equals` / `rt.HashCode` of arrays held as `Any`
- out: other `Any` differences (Q669, Q904)

## Acceptance criteria
- [x] The result of JVM Kotlin, or an owner decision (Won't fix in CHANGELOG.md)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: no code change. This is the limit that the owner accepted on 2026-12-24 (P-486, Q1221, Won't fix in `CHANGELOG.md`): an array in an `Any` is compared by its elements. Checked again: `Array<Int>`, `IntArray` and `List<Int>` are all the Go type `[]int` in an `any`, so `rt.Equals` has nothing to tell them apart by; a Go type for arrays in an `any` is what Go functions would receive. The Won't fix row and `docs/dialect.md` (Arrays) now name sets, `in` and keys, also that a key array that is changed afterwards is not found (JVM: found).
- Deviations from ticket/spec: none.
- Verification: 13 programs against JVM Kotlin: identity is right wherever the static type names the array (`List<IntArray>`, a data class property, `===` of non-empty arrays); 6 programs with an `Any` differ as documented.
