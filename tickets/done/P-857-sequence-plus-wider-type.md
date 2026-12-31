# P-857 · `+` of a sequence and a sequence of a wider type

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.x |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md |

## Goal
`a + b` of two sequences compiles when the result has a wider element type than one of them.

## Scope
- in: the program below and its sibling forms, compared with JVM Kotlin
- in: `b + a`, `plusElement`, a list or set on the right side

```kotlin
val a = sequenceOf(1, 2)
val b: Sequence<Any> = sequenceOf("x")
println((a + b).toList())
```

Now an internal error: `type iter.Seq[any] of b does not match inferred type iter.Seq[int]`; `b + a` fails the same way.

## Acceptance criteria
- [x] The program and its sibling forms give the output of JVM Kotlin, in normal and `--prod` builds; golden `sequence_plus_wider`
- [x] A form that stays unsupported is a diagnostic with a way out
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-849 (2026-12-30), older than that work. Not silently wrong: the build stops.

## Completion note

- Date: 2026-12-31
- **Cause.** A sequence is an `iter.Seq[T]`, which Go treats as invariant. The conversion of P-511 (`sequenceWidens`, `sequenceAdapter`) was used where an expression has an expected type, but not for the arguments of an intrinsic, where P-849 had opened it for `Nothing` only.
- **Change.** `IrToGo.intrinsicArg` converts every sequence whose Go type differs from the parameter type of the call, receiver included; equal types give the same Go as before. New pass `SequencePlusLowering`: a right side that Go cannot take as it is (a set or an array of a narrower type, a set of elements that Go does not compare, a `MutableList`) is read through its `asSequence()`. `asSequence()` of a hashed set, and `Sequence<T>.plus(Array<out T>)`, are new.
- **Silently wrong before, found on the way and corrected here because it is the same operator:** `sequence + array` added the array as one element; `sequence + mutableList` read the list at the `+`.
- Stays refused with a message: a set of data classes on the right side; way out `+ set.toList()`.
- Goldens: `sequence_plus_wider`, `sequence_plus_collections`, `sequence_plus_hashed`, `sequence_plus_lazy` (`.out` from JVM Kotlin 2.5.0).
- Findings, reported for tickets: `sequence - collection`, `list + sequence` and `list - sequence` are silently wrong (older).
- Deviations: none.
- Verification: on the final code of P-857, P-862 and P-859 together: `:compiler:backend:test` 60 and `:compiler:driver:test` 361 (2 skipped), 0 failed; `:stdlib:checkStdlib` green; `goldenTest` 1333 passed, 2 failed, 0 skipped. The two are `unit_type_argument_lists` and `unit_type_argument_lists_way_out`, whose Go changed on purpose (P-859); written again and run alone they pass, the full run was not repeated. The new goldens and these two also with `--prod`. Not run: the full `goldenProdTest`, `compareJvm`, `e2eTest`, the showcase projects.
