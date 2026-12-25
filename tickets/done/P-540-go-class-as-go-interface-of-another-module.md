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
- [x] Goldens for every case of the evidence, output equal to JVM Kotlin where it exists
- [x] The workaround in gokt-physics (marked `// PH-nnn`) can go
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: `gokt-bind` writes the method set of every type (`TYPE.methodSet`, `bind/internal/walk/methodset.go`); the stub generator compares the sets of all bound packages and writes the
  interfaces that a type satisfies as further supertypes (`StubGen.structuralSupertypes`, `interfaceForms`). A test or cast of a Go class for a Go interface is decided at compile time
  (`codegen/GoClassCasts.kt`, `IrToGo.goClassCast`), with an error that names the missing method; the frontend's `This cast can never succeed` is dropped for Go interfaces
  (`GoInterfaceCasts.kt`). Defined Go integers, strings and bools are keys of maps and sets (`TypeMapper.isGoScalarKey`); a Go constant has its value in the stub (`GoName.value`), so equal
  constants are one key of a literal, and `rt.Variable(k)` where Go would reject or reorder keys.
- Decision: [ADR-0066](../../docs/adr/0066-structural-go-interfaces-in-stubs.md) with the measurements (binder time unchanged, bind JSON +5 %, stubs +0.8 %); ADR-0024 amended.
- Deviations: an `is` that Go refuses keeps the frontend's error `Check for instance is always 'false'`. Defined Go floats are no keys (NaN, `-0.0`).
- Fixed on the way: a defined non-struct type was given the interfaces that only its pointer satisfies.
- Tests: goldens `go_class_as_go_iface`, `go_class_as_go_iface_unsupported`, `go_scalar_map_keys`, `go_scalar_map_keys_unsupported`; e2e `go_structural_interfaces` (four Go packages); 6 cases in
  `StubGeneratorTest`; `methodset_test.go` (the text comparison equals `types.Implements` for every pair of about 30 packages). Changed: `go_struct_set_unsupported.err` (new reason).
- Findings: P-570 (Go interface as a type parameter bound), P-571 (make defined Go strings and bools), P-572 (silently wrong: constant key after a variable key), Q1245.
- Verification (no full `goldenTest`, that is the batch gate): `bind`: gofmt, vet, `go test ./...` pass. `:compiler:backend:test` 46 pass, `:compiler:driver:test` 325 pass (2 skipped),
  `:compiler:frontend-bridge:test` 71 of 72: `ImportDiagnosticsTest` "onTimeout in a select" fails, its text dates from before the `select<R>` of P-541. By name: 54 goldens, 12 e2e projects,
  2 interop projects pass. `launcherCheck` OK. A copy of gokt-physics without the PH-010 and PH-011 workarounds builds, vets and passes its tests.
