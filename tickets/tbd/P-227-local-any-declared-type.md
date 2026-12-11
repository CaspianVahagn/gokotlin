# P-227 · A local `Any` / `Comparable<*>` is declared at the Go type of its initializer (found in P-217)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave (found in P-217, Q576) |
| Depends on | P-217 |
| Route | major |
| Spec | `IrToGo.variable` / `needsDeclaredType`, `backingVariable` (`toGoAny`, P-217) |

## Goal
A local `var localAny: Any = count` is `var localAny any = Count`, so `localAny = "t"` and a smart cast `v.(string)` compile, as for a top-level property since P-217.

## Scope
- in: `var localAny: Any = count; localAny = "t"`; `val v: Any = name; if (v is String) v.length`; the same for `Any?` and `Comparable<*>`.
- out: top-level properties (P-217).

## Deliverables
- `compiler/backend` (`needsDeclaredType`: move P-217's `toGoAny` rule in, used by both locals and top-level properties); golden case (output)

## Acceptance criteria
- [ ] the forms above compile and print Kotlin's result; locals whose Go types agree keep `x := init`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Build failure today (vet error), not silently wrong. May change the `.go` of local goldens: check each change is a needed declaration, not churn.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
