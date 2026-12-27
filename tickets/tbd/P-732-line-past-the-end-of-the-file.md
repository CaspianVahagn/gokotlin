# P-732 · A `//line` points past the end of the `.kt` file

| Field | Value |
|---|---|
| Stage / WP | S1, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | CLAUDE.md, Definition of Done 4 |

## Goal
Every `//line` of a generated file names a line and column of its source.

## Evidence
Found by the golden run of P-716, 2026-12-27; older than that ticket. `tests/golden/map_entry_list_live/map_entry_list_live.go` has `//line map_entry_list_live.kt:310:17514` (now `:17594`), in the loop of `f36` (`m.entries.map { e -> m["a"] = 45; m.remove("a"); e.value }`), before `_t1 := value`. The source has 309 lines. The column moves with the size of a file of the stdlib (`InternalHelpers.kt`), so the offset is one of a stdlib declaration read against the file of the program.

## Scope
- in: that statement and any other `//line` with such an offset
- out: —

## Acceptance criteria
- [ ] Golden `map_entry_list_live` has the line of the lambda
- [ ] Definition of Done (CLAUDE.md) satisfied
