# P-540 · A Go class of one module as a Go interface of another; a Go named integer as a map key

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | — |
| Route | major |
| Spec | docs/spec/04 (interop), ADR-0013, ADR-0024 |

## Goal
Go's interfaces are structural: a Go value goes where a Go interface it satisfies is expected, whichever module declares it.

## Evidence (0.19.0-alpha, gokt-physics; programs and Go output: `~/development/gokotlin/gokt-physics/docs/gokotlin-findings.md`)
- **PH-010, does not compile (major):** `fun read(r: go.compress.flate.Reader)`, `read(newBufferString("abc"))`: `Argument type mismatch: actual type is 'Buffer', but 'Reader' was expected`. With `as Reader`: the warning `This cast can never succeed`, which is wrong, then `unsupported: cast from go.bytes.Buffer to ...`. It is the documented line of gg, `canvas.Render(dc.RenderTarget())`. Way round: through `Any`
- **PH-011, does not compile:** `mutableMapOf<go.time.Month, String>()`: `unsupported: map key type go.time.Month`

## Scope
- in: the binder knows the implementations over all bound packages (`types.Implements`), or at least the cast of a Go class to a Go interface is a plain assignment when it holds and an error with the missing method when it does not; no "can never succeed" for Go interfaces
- in: cost of the check for large modules (time of `gokt-bind`, size of the stubs): measure
- in: named Go integers and strings as keys of maps and sets

## Acceptance criteria
- [ ] Goldens for every case of the evidence, output equal to JVM Kotlin where it exists
- [ ] The workaround in gokt-physics (marked `// PH-nnn`) can go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
