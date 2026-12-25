# P-584 · `class Twice(val r: Reader) : Reader by r` with a Go interface

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md |

## Goal
A Kotlin class can delegate a Go interface with `by`; a case that cannot work is reported in words that fit the program.

## Evidence (review of P-570, 2026-12-25; the same on master before it)
`import go.io.Reader; class Twice(val r: Reader) : Reader by r` gives `error: @GoName: recv, params, error, results are for the generated Go binding stubs; user code writes only the name: @GoName("ParseUser")`. The program has no `@GoName`: the generated delegate members carry the one of the stub.

## Scope
- in: delegation of a bound Go interface, to a parameter, a property, an expression; with overrides of single members beside it; members with `(T, error)` results, nullable results, embedded interfaces; the class passed to Go code that takes the interface
- out: overrides of Go interface methods with other names (Q1091 / P-434, won't fix)

## Acceptance criteria
- [ ] Goldens, output from the Go run checked by hand (no JVM form)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
