# P-198d · Library mode: compile a library alone, helpers of a demand set

| Field | Value |
|---|---|
| Stage / WP | P-198 (ADR-0045 B') |
| Depends on | P-198b |
| Route | major |
| Spec | ADR-0045 amendment "Amended for P-198 (2026-12-14)"; docs/research/2026-12-p198-header-spike.md (decision #2, #6) |

## Goal
A library is compiled on its own into Go plus header, in multi-package naming, with exactly the program-only helpers of a given demand set.

## Scope
- in: library-mode entry in the driver; multi-package names always (P-41 exports, `exportInternal` independent of the program); `MapKeys`, `ErasedClasses`, `referencedInline` take the demand set as input instead of scanning program files; Go written relative to a placeholder import prefix and placeholder `//line` base.
- out: cache, copy and rewrite (P-198e).

## Acceptance criteria
- [ ] golden cases: a library with an empty demand set (no helpers), with a map-key data class, a star-projected generic class, a `::f` inline function
- [ ] no helper Go without a demand (no dead code)
- [ ] Definition of Done (CLAUDE.md) satisfied
