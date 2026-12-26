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
- [ ] Main files are byte-identical under build and test for a class whose receiver letter is a top-level name of a test file (golden or CLI test); a test file that reads such a name still compiles
- [ ] nats-gokt: `gen/` of the main code does not change with `gokt test`
- [ ] Definition of Done (CLAUDE.md) satisfied
