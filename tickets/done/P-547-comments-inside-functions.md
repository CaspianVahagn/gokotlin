# P-547 · Comments inside a function body reach the generated Go

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-543 |
| Route | scout |
| Spec | docs/dialect.md |

Owner, 2026-12-25: all findings of gokt-physics belong to 0.20.0-alpha.

## Goal
The reasons that stand in a function body can be read in the Go file.

## Evidence (0.19.0-alpha; `~/development/gokotlin/gokt-physics/docs/gokotlin-findings.md`)
- PH-020 (Q1243): the KDoc of a declaration is the Go doc comment (P-247), a `//` comment inside the body is lost

## Scope
- in: probe first (at most half a day): line and block comments of the source by position (PSI or lighter AST in the bridge), attached to the next generated statement of the same function through its `//line` origin; deterministic; no change of the `//line` mapping; comments of inlined stdlib bodies do not appear; `--prod` as for the KDoc
- in: a comment without a statement of its own (at the end of a block, in code that is folded away) may be dropped, documented
- if the probe shows that it costs readability or build time: report and stop, owner decides

## Acceptance criteria
- [x] Goldens for the evidence and for the cases that must stay as they are
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Probe: the comments are read from the lighter AST that the bridge already has (`frontend-bridge/BodyComments.kt`), by position, and the printer writes them above the next statement of the same function. Build time did not change measurably and the Go is easier to read, so the ticket was implemented.
- Dropped, documented in `docs/dialect.md`: a comment inside an expression, behind an `if` without braces, at the end of a block, in code that is folded away. A trailing comment stands above its statement. Comments of inlined stdlib bodies do not appear. The `//line` mapping of the code is unchanged.
- Deviations: none.
- Findings: Q1243 closed.
- Goldens: new `body_comments`. The four tickets of this batch (P-543, P-546, P-542, P-547) change the Go of 405 existing golden files, read in full; no existing `.out` changed. `inline_pair_escape.escape` has another column (same line, same allocation).
- Verification (all four tickets together, 2026-12-25): the 413 affected golden cases pass, 411 of them also with `--prod` (2 export cases are skipped there); the probes for JVM Kotlin are equal, dev and `--prod`; `:compiler:goast:test`, `:compiler:backend:test`, `:compiler:frontend-bridge:test`, `:stdlib:checkStdlib`, `launcherSync`, `launcherCheck` green; `:compiler:driver:test`: 3 of 326 failed on expectations that treated `fun x() = 1` as a call with an effect; corrected, their two classes are green. The full `goldenTest` and `e2eTest` are the sentinel's.
