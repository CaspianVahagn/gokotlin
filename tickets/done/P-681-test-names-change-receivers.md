# P-681 · A top-level name of a test file renames receivers of the main code

| Field | Value |
|---|---|
| Stage / WP | S3 (names), 0.21.0-alpha |
| Depends on | P-336 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
A main file is the same Go under `gokt build` and `gokt test`, receivers included.

## Evidence
2026-12-26, found in the review of P-645: `private val c = Vec3(...)` in a test file of gokt-gg/ray-trace makes `func (c *Convex) HitBy` of the main code `func (c_ *Convex) HitBy` under `gokt test`. In nats-gokt 101 receivers are `s_` under `gokt test` and none under `gokt build`. `GoNaming.receiver` (and `typeParam`) ask `packageLevelNames`, which holds the names of the test sources; P-336 has `packageNamesFor(file)` and `mainQualifiers` for this. Same with 0.20.0-alpha; the Go is correct either way.

## Acceptance criteria
- [x] Main files are byte-identical under build and test for a class whose receiver letter is a top-level name of a test file (golden or CLI test); a test file that reads such a name still compiles
- [x] nats-gokt: `gen/` of the main code does not change with `gokt test`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-26
- Summary: `GoNaming.takenFor(declaration, name)` asks `packageNamesFor` and `mainQualifiers` for the declaration's file; receivers, the capture parameter of an anonymous object and type parameters use it (qualifiers of Go packages that only tests name too), and the four made-up names of IrToGo (`err`, `result`, the named result, `ok`) use `packageNamesFor(file)`. New case in `TestSourcesIndependenceTest`, also a test subclass of a main class.
- Deviations from ticket/spec: a driver unit test instead of a golden or CLI test
- Findings / open questions added: none
- Verification: TestSourcesIndependenceTest; a copy of nats-gokt: the main `gen/` of `gokt-jvm build` is byte-identical after `gokt-jvm test`, which passes.

