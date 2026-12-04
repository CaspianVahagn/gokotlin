# P-84 · `//line` for the temporaries of effectful default arguments

| Field | Value |
|---|---|
| Stage / WP | S0-07 (line mapping), post-POC |
| Depends on | P-38, P-81 |
| Route | drone |
| Spec | CLAUDE.md Definition of Done #4; docs/spec (line mapping, S0-07) |

## Goal
The temporary that `DefaultArgsLowering` spills for an effectful default argument (`_t1 := Trace(...)`) carries a `//line` directive of the call site (Q419).

## Scope
- in: the spilled temporaries of `DefaultArgsLowering` (calls, delegating constructor calls of P-81, `@GoOverloads` variants of P-38)
- out: other lowerings (file a Q row if one is found without `//line`)

## Acceptance criteria
- [x] (dropped, see Completion note) `export_defaults`, `export_defaults_constructors` and the other default-argument goldens show a `//line` before every spilled temporary; a debug case or golden proves the mapping is the call's line
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in the P-81 review (Q419).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-04
- Summary: closed without a code change. The mapping was already correct: the spilled temporary carries the call-site offsets (`Config("a")`, export_defaults_constructors.kt:29:13; the variant's temporary 11:27), and the printer emits a `//line` only when the line differs from the implied position (spec 02 flowchart, Q34: the last directive advanced by one per printed newline). In `main` the directive `:28:1` plus one newline is line 29, so `_t1 := Trace("port", 80)` maps to the call's line without a directive of its own.
- Deviations from ticket/spec (+ ADR link): the criterion "a `//line` before every spilled temporary" contradicts the line-only emission rule of spec 02 / Q34 and was dropped; emitting on column changes would churn every golden for no debugger gain.
- Findings / open questions added to docs/open-questions.md: Q419 corrected (no missing mapping; resolved P-84 by design).
- Verification: the drone traced the offsets in `DefaultArgsLowering.spillOf` and the printer's `LineDirectivePolicy` (debug prints removed again, no diff); the sentinel checked the golden: tests/golden/export_defaults_constructors/export_defaults_constructors.go lines 123-125 against the .kt line 29.
