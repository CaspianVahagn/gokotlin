# P-477 · `MutableList.clear()` keeps the removed elements reachable; `kotlin.math.acos`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (lists) |

## Goal
A list that was cleared does not keep its old elements alive.

## Evidence (0.18.0-alpha, eva-ui-task-manager EV-022, EV-023)
`xs.clear()` is `xs = xs[:0]`: the backing array still holds the pointers. `holder.xs.clear()` of one 64 MiB element, then a GC: 64 MiB stay on the heap. In eva a cleared `MutableList<ScanNode>` kept a dropped scan tree of 1.24 million objects alive.

## Scope
- in: `clear()` zeroes the elements that hold pointers (`slices.Delete(xs, 0, len(xs))` or `clear(xs)` before `xs[:0]`); `[:0]` may stay for elements without pointers (numbers, `Boolean`, `Char`), where it is only cheaper
- in: the same check for every other operation that shortens a list or a queue: `removeLast`, `removeFirst`, `removeAll`, `retainAll`, `removeIf`, `subList(..).clear()`, `ArrayDeque`, `StringBuilder.clear`
- in: `kotlin.math.acos` and the other missing functions of the same family (`asin`, `atan`, `sinh`, ...), as intrinsics of Go's `math` (EV-023)

## Acceptance criteria
- [x] golden for `clear()` of a list of classes, strings, numbers and nullable values, as a local, a property and a parameter; the capacity is kept (no new allocation after `clear()` and `add`)
- [x] a test that the old elements are collected (`runtime.SetFinalizer` or a weak pointer in a Go test)
- [x] a table in the ticket: which shortening operations kept references before and after
- [x] Definition of Done (CLAUDE.md) satisfied

## Shortening operations (P-477)

| Operation | Go | Kept references before | after |
|---|---|---|---|
| `MutableList.clear()` | `slices.Delete` (was `xs[:0]`; `[:0]` stays for numbers, `Boolean`, `Char`, enums) | yes, all | no |
| `removeAt(i)`, `remove(x)` | `slices.Delete` | no (Go zeroes the tail) | no |
| `removeAll { }`, `retainAll { }`, `removeAll(array)` | `slices.DeleteFunc` | no | no |
| `MutableSet` / `MutableMap` `clear()`, `remove` | `clear`, `delete`; `rt.HashMap.Clear` sets its slices to nil | no | no |
| `StringBuilder.clear()` | `strings.Builder.Reset` (drops the buffer) | no | no |
| `ByteBuilder.clear()` | `data[:0]` | no pointers | no pointers |
| `removeLast`, `removeFirst`, `removeIf`, `subList(..).clear()`, `ArrayDeque` | not provided by the stdlib | - | - |

## Completion note

- Date: 2026-12-24
- Summary: `clear()` carries `scalarTarget`, a new argument of `@GoIntrinsic` (`IntrinsicSpec.forScalar`, `IrToGo.scalarElements`): `slices.Delete(xs, 0, len(xs))`, `xs[:0]` for elements without pointers. The nine inverse / hyperbolic functions in `stdlib/src/kotlin/math/Math.kt`. Goldens `list_clear`, `list_clear_gc` (heap after `runtime.GC`; with 0.18.0 every line is "kept"), `math_trig`; outputs of `list_clear` and `math_trig` are those of JVM Kotlin. `docs/dialect.md`, CHANGELOG.
- Deviations: the collection test is a golden that reads `runtime.MemStats`, not a separate Go test.
- Findings: none as Q rows. A `List` view of a `MutableList` (Q198) reads zero values after `clear()` (documented in dialect.md).
- Verification: targeted goldens pass; full `goldenTest` at the end of the batch.
