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
- [x] Golden `map_entry_list_live` has the line of the lambda
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: Two causes. (1) `LocalObjectLowering` lifts the class of an anonymous object out of an inlined body before `ReturnableBlocks` maps inlined code to the call site, so an object of an inline function of another file kept that file's offsets; its code is now mapped to the call, lambdas of the call site keep their lines. (2) The temporary of `LiveMapEntries.beforeRemovals` in a loop or lambda of the stdlib took the offsets of the stdlib's variable or call; it takes those of the first statement of the body. The golden runner now fails a case whose `//line` points past the end of its source (`LineDirectives`, new FAIL kind `line directive`); all 102924 directives of tests/golden pass a script of the same rule.
- Deviations: the check cannot see an offset of another file that happens to fall inside the source.
- Findings: none.
- Verification: goldens `map_entry_list_live` (one `//line`), `anonymous_object_generic_packages`, `anonymous_object_inferred_packages` (`//line` only; their `App.go.header` differed in nothing but those places and is gone), `LineDirectivesTest`.
