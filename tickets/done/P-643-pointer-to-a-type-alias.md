# P-643 · A Go function with a pointer to a type alias is left out of the binding

| Field | Value |
|---|---|
| Stage / WP | S5 (interop), after 0.20.0-alpha |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md |

## Goal
`func NewOwn() *OwnAlias` with `type OwnAlias = Own` is bound as `func NewOwn() *Own`.

## Evidence
GG-015 (`~/development/gokotlin/gokt-gg/3d-transform/docs/gokotlin-findings.md`): the stub only says `// omitted: func NewOwn: pointer to the alias OwnAlias`, the program gets `Unresolved reference`. In gg this removes `DrawImage`, `LoadImage`, `ImageBufFromImage` and `NewImageBuf`.

## Scope
- in: pointers to aliases of structs in results, parameters, fields; aliases of a type of another package; an unresolved name that the binding left out names the function and the reason

## Acceptance criteria
- [x] Interop case with an alias in the package and one of another package
- [x] `gg.Context.DrawImage` is bound
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-26
- Summary: the stub generator (`launcher/src/main/kotlin/StubTypes.kt`, `StubGen.kt`, generated into `gokt/`) decides about a pointer by the type that the alias names at the end of its chain (`TypeMapper.unaliased`), in results, parameters, fields, embedded fields and for the constructor and builder rules. A pointer to an alias of a func, map, slice, interface or pointer type is what a pointer to that type is. A type of an `internal` package or an unexported type is spelled in Go with its exported alias (`SpellableName`, `*gg.ImageBuf`), because Go refuses the import. An unresolved name that the binding left out names the Go declaration and the reason (`GoOmissions`, `ImportDiagnostics`).
- Evidence: a throwaway copy of the `go.mod` of 3d-transform draws a sprite with `dc.drawImage` and `dc.drawImageCircular` of gg 0.52.14 on the CPU, normal and `--prod`; the pixels are the ones of the sprite. In the stubs of the 180 packages of Go's standard library only `debug/buildinfo` and `encoding/json/v2` changed (functions that were left out are bound).
- Deviations: the case is an e2e project (`tests/e2e/go_type_aliases`, two packages and an internal one) and not a golden, since it needs a Go module of its own.
- Findings: P-660 (a type of an internal package through an alias has no members and no values).
- Verification: `:compiler:backend:test :compiler:driver:test :compiler:frontend-bridge:test checkStdlib` pass; e2e `go_type_aliases` (also `--prod`, by hand), `go_structural_interfaces`, `go_binder_gaps`, `go_generic_structs`, `go_fluent_builders`, `go_optional_numbers`; every golden `go_*`; `launcherSync`. The full gate is run by the sentinel.
