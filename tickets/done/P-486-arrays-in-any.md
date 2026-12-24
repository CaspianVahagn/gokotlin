# P-486 · **Silently wrong.** An array held in an `Any` is compared by its elements

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-481 |
| Route | major |
| Spec | docs/dialect.md; ADR-0004, ADR-0059 |

## Goal
An array is equal to itself only, also where its static type is not known, or the difference is an accepted, documented one.

## Evidence
Q1221, also in 0.18.0-alpha: `(intArrayOf(1) as Any) == intArrayOf(1)` is true and an array in an `Any` equals a `List` of the same elements (JVM: false). The same in a `Pair`, a type parameter value and two lists deep. Both are the Go slice `[]int`. With the static type known it is identity since P-481.

## Scope
- needs an owner decision first: accept and document, or a named Go type for arrays inside an `any` (touches type tests, texts and what a Go function with an `any` parameter receives)

## Acceptance criteria
- [x] accepted by the owner as a documented difference; no code change
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

- Date: 2026-12-24
- Decision (owner): accepted, not fixed. Arrays and lists are Go slices; a separate type in an `any` would change what Go functions receive.
- Documented: `docs/dialect.md` (Equality, Arrays), `CHANGELOG.md` (Won't fix), docs site guide/collections, reference/not-supported, reference/agents, decisions/equality. Q1221 closed.
