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
- [x] Goldens, output from the Go run checked by hand (no JVM form)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: `DelegatedMemberLowering` (new, first of the program's passes) takes the `@GoName` off the generated members: they are overrides. The Go method of a delegated member in a final class forwards to the Go method of the delegate (`return t.R.Read(p)`), so Go gets a count together with an error; in an open class it calls the member through `self`.
- A library header has no text for a generated member; `GoNaming` gives one of a Go interface the name that Go fixes (`Read_`, `String`), so that a program can call and override it (`super.read(p)` was "no Go method").
- Also fixed: delegation of a Kotlin interface whose member has a `@GoName` (`error: @GoName("Title"): an override has the Go name of the member it overrides`).
- Deviations from ticket/spec (+ ADR link): none. A generic class that delegates a Go interface with an `error` or a conversion stays the diagnostic of P-115.
- Findings / open questions added to docs/open-questions.md: none.
- Goldens (output checked by hand): `go_iface_delegation`, `go_iface_delegation_more`, `go_iface_delegation_packages`.
- Verification: no JVM form; the output of the Go run was checked by hand and is the same with `--prod`; the related goldens, `:compiler:backend:test`, `:compiler:driver:test`, `:compiler:frontend-bridge:test`, `:checkStdlib`: see the report. The full `goldenTest` runs with the sentinel.
- Docs site: not changed in this lane (shared sources in `../gokotlinDocs`); the text for its pages is in the report to the sentinel.
