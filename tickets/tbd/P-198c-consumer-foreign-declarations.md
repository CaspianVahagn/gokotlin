# P-198c · Consumer side: library header declarations as a foreign Go package

| Field | Value |
|---|---|
| Stage / WP | P-198 (ADR-0045 B') |
| Depends on | P-198b |
| Route | major |
| Spec | ADR-0045 amendment "Amended for P-198 (2026-12-14)"; docs/research/2026-12-p198-header-spike.md (rough size, "consumer-side foreign declarations") |

## Goal
A program compiled against library headers generates Go that calls the library's Go under the names the header records, and generates no Go for the header itself.

## Scope
- in: `GoNaming` takes library names from the header annotations; `TypeMapper`, `GoCalls`, class lowerings (`XBase`, `InitX`, `SetXSelf`, `X_Method`) treat header classes as another Go package; `inline` bodies of the header inlined as today; review of the `userFiles` gates in `IrToGo` (15) and `GoNames` (13); computing the program's helper demand set (key structs, erased interfaces, `::f` of a library `inline fun`) from the header declarations used.
- out: producing the library's Go (P-198d), the cache (P-198e).

## Acceptance criteria
- [ ] golden: program + header produces the same program Go as program + library sources under A (modulo the documented library-mode name differences, ADR-0045 P-198 #6)
- [ ] demand set computed and deterministic, unit-tested
- [ ] Definition of Done (CLAUDE.md) satisfied
