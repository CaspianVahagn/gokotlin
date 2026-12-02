# P-23 · `println(xs)` / `"$xs"` of a local `MutableList` (Q203)

| Field | Value |
|---|---|
| Stage / WP | S2 (plan), post-POC; pulled out of P-22 on 2026-12-02 (owner: next) |
| Depends on | P-10 |
| Route | scout |
| Spec | docs/open-questions.md Q203, Q72; docs/adr/0004 (collections, `MutableList` boxed vs plain) |

## Goal
Printing or templating a local `MutableList` works: `val xs = mutableListOf(1, 2); xs.add(3); println(xs)` prints `[1, 2, 3]`.

## Problem
`unsupported: list xs used as a MutableList value (internal: not boxed)`: the privacy analysis in `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/MutableLists.kt` treats `xs` as private (plain `[]T`), but the `println` / `rt.ToString` / template / `==` / `hashCode` paths added in P-10 then ask for the list as a `MutableList` value. The message is also an internal one leaking to the user.

## Scope
- in: every read-only whole-value use of a private `MutableList` local added by P-10: `println(xs)`, `print`, `"$xs"`, `xs.toString()`, `xs == ys`, `xs.hashCode()`, passing to a `List` / `Any` parameter. Each either reads the plain slice (preferred, no boxing) or makes the list boxed; no internal message reaches the user in any case.
- in: the same for `MutableSet` / `MutableMap` if they have the same analysis
- out: the rest of P-22

## Acceptance criteria
- [ ] golden `print_mutable_collections`: the shapes above for `MutableList` (and set / map if relevant), output as Kotlin/JVM
- [ ] no `(internal: ...)` message for any of them; existing golden `.go` byte-identical (list any change and why)
- [ ] Q203 resolved; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
