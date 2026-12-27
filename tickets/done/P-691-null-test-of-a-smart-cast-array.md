# P-691 · `o?.size` of an `Array<T>?` that is already smart-cast is refused

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (arrays, nullable types) |

## Goal
A null test that Kotlin knows to be unnecessary compiles for an `Array<T>` as it does for a list.

## Evidence
Found by P-673 (also in 0.20.0-alpha):
```kotlin
fun f(o: Array<String>?) {
    println(o!!.size)
    println(o?.size)            // also (o ?: return).size, o?.indices, o?.isEmpty()
}
```
`unsupported: operator EQEQ on kotlin.Array, kotlin.Nothing?`. After `o!!` (or in `if (o != null)`) the receiver has the type `Array<String>`, and `==` with null is only known for `Array<T>?` (P-680). Kotlin warns ("unnecessary safe call") and compiles. `List<T>` works.

## Scope
- in: `?.`, `?:` and `== null` of an `Array<T>` and of the primitive arrays whose type is not nullable
- out: `T : Array<X>` type parameters

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin, normal and `--prod`: safe call, elvis, `== null` after `!!` and inside `if (o != null)`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `InlinedConstantConditions` decides `== null` of an array of a type that is not nullable, as of a `String` (`o?.size` is `len(o)`); `IrToGo.operator` tests the variable itself where a nullable one is smart-cast (`o == nil`), as for a list. Golden `array_null_test_known`.
- Deviations from ticket/spec (+ ADR link): none.
- Findings / open questions added to docs/open-questions.md: none.
- Verification: 559 golden/debug cases (all with a template or a `+` chain of texts, and the new ones) pass, the new ones also with `goldenProdTest`; `:compiler:backend:test :compiler:driver:test :compiler:frontend-bridge:test :stdlib:checkStdlib` pass; `launcherSync` changes nothing. Not run here: the full `goldenTest`, a benchmark. The docs site is updated with the batch.
