# P-26 · Struct type arguments of Go generics, `fResult` on interfaces, open classes implementing Go interfaces (from P-19)

| Field | Value |
|---|---|
| Stage / WP | S5 (plan), post-POC; split from P-19 on 2026-12-03 |
| Depends on | P-19 |
| Route | research → scout |
| Spec | docs/open-questions.md Q157 Q159 Q160 Q162 Q164; docs/adr/0025 |

## Goal
`atomic.Pointer[Config]` and the other generics over a struct work, constraints that are type sets are stubbed, a Kotlin class can implement the `fResult` twin of a Go interface method, and an open class or a Kotlin interface can implement a Go interface.

## Scope
- in: Q159 a class as a type argument of a generic Go function or type (the Go struct by value, a conversion at every bare `T`); Q157 type-set constraints (`slices.SortFunc[S ~[]E, E any]`: `S` as `List<E>`), generic Go interfaces, `fResult` on interface methods; Q164 open classes (wrappers on the `Base` struct) and Kotlin interfaces that extend a Go interface; Q160 arrays, a function value that returns an `error` or two results, `*int32`, the `fResult` of several converted results; Q162 `===` of an `error` value
- out: P-03 knobs (`bind.transitive`, `bind.extra`)

## Acceptance criteria
- [ ] ADR (extends 0025); golden / e2e cases per Q: `atomic.Pointer[Config]`, `slices.SortFunc`, a Kotlin open class as an `io.Writer`
- [ ] Q157 Q159 Q160 Q162 Q164 dispositioned; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
