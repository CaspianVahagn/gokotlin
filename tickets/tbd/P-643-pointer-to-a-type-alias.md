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
- [ ] Interop case with an alias in the package and one of another package
- [ ] `gg.Context.DrawImage` is bound
- [ ] Definition of Done (CLAUDE.md) satisfied
