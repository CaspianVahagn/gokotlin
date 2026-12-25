# P-546 · A Go struct held in a local that is only read stays a value

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-543 |
| Route | major |
| Spec | docs/dialect.md |

Owner, 2026-12-25: all findings of gokt-physics belong to 0.20.0-alpha.

## Goal
`val begin = now()` is `begin := time.Now()`.

## Evidence (0.19.0-alpha; `~/development/gokotlin/gokt-physics/docs/gokotlin-findings.md`)
- PH-022 (Q1244): `val begin = now(); since(begin).seconds()` is `begin := rt.Ptr(time.Now())`, `time.Since(*begin)`: an allocation and a dereference for a value that nobody changes

## Scope
- in: a local `val` of a Go struct type whose uses all read it (argument by value, field read, method with a value receiver, `==`); every other use (stored, captured by a lambda that writes, passed as a pointer, `===`, nullable) keeps the pointer
- out: overrides of Go interface methods (Q1091 / P-434, won't fix)

## Acceptance criteria
- [ ] Goldens for the evidence and for the cases that must stay as they are
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
