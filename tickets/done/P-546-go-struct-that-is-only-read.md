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
- [x] Goldens for the evidence and for the cases that must stay as they are
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: `unboxed` in `codegen/GoTidy.kt`: a local `x := rt.Ptr(v)` of a Go struct whose uses in the function are all `*x`, a field or a method becomes `x := v`. Go takes the address itself for a pointer receiver.
- A value also where a lambda captures the local (Go's closure shares the variable, also one that outlives the function), in a loop body, and with a method value. A `Mutex` is `&sync.Mutex{}` as before, never a copy.
- Stays a pointer: a local whose reference is used itself: passed to a Kotlin function or as a type parameter, `===`, stored in a list, a property or another local, returned, nullable, or a `var` that gets another struct. Golden `go_struct_values` has both groups.
- Deviations: wider than "only read". A field that is written through the local and a method with a pointer receiver also work on the value, as nobody else has the pointer; so do boxes such as `Int?` that are only dereferenced.
- Findings: none new. Q1244 updated.
- Goldens: new `go_struct_values`. The four tickets of this batch (P-543, P-546, P-542, P-547) change the Go of 405 existing golden files, read in full; no existing `.out` changed. `inline_pair_escape.escape` has another column (same line, same allocation).
- Verification (all four tickets together, 2026-12-25): the 413 affected golden cases pass, 411 of them also with `--prod` (2 export cases are skipped there); the probes for JVM Kotlin are equal, dev and `--prod`; `:compiler:goast:test`, `:compiler:backend:test`, `:compiler:frontend-bridge:test`, `:stdlib:checkStdlib`, `launcherSync`, `launcherCheck` green; `:compiler:driver:test`: 3 of 326 failed on expectations that treated `fun x() = 1` as a call with an effect; corrected, their two classes are green. The full `goldenTest` and `e2eTest` are the sentinel's.
