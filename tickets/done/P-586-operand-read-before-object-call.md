# P-586 · **Silently wrong.** `n + o.next()` where the object changes the `var n`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening), 0.20.0-alpha |
| Depends on | P-476 |
| Route | scout |
| Spec | docs/dialect.md (order of evaluation) |

## Goal
An operand that a later call changes through an anonymous object is read before the call.

## Evidence (reproduced on master and in lane C, 2026-12-25)
```kotlin
interface P { fun next(): Int }
fun a(): Int { var n = 0; val o = object : P { override fun next(): Int { n++; return n } }; return n + o.next() }
```
Kotlin gives 1, the Go `return n + o.Next()` gives 2: Go reads `n` after the call. The same through a list (`n + l[0].next()`). With a lambda (`val f = { n++; n }`, `n + f()`) and with a field of a class (`n + next()`) the operand is in a temporary (`_t1 := n`), as it has to be.
Read, not proven: the effects of a function (`lower/Effects`) look at its lambdas and local functions; an anonymous object is lifted to the file by then, and its writes are not seen.

## Scope
- in: a `var` that an object captures counts as changed by any call that is not known, for operands, arguments, receivers, templates and assignments (the list of P-476)
- in: an object made in a lambda, an object that makes another one, `n` captured by two objects

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-26
- Summary: done with P-543 (`Evaluation.kt`, marks `assignedInObject`, `changedInObject`, `capturedByObject`, set in `AddressedValues` before the object is lifted): a captured `var` that an object writes counts as changed by every call. Details in the completion note of P-543.
- Findings fixed with it: an object that only assigns a captured `var` was not given it; `xs[xs.size - 1] = f()` where `f` appends to `xs`; a `MutableList` captured by an object.
- Verification: goldens `object_writes_captured_var`, `object_changes_captured_list`, `sizes_beside_a_call`; review probe of the coordinator (36 lines, normal and `--prod`) equal to JVM Kotlin
