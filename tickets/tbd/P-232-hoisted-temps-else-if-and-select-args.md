# P-232 · An elvis in an `else if` condition loses its temp (Go does not compile); an `if` expression in a `select` case argument is rejected (GK-090, GK-088)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave 2 (genki `docs/gokotlin-findings.md`, verified on master after 0.6.1-alpha, 2026-12-11) |
| Depends on | — |
| Route | major |
| Spec | `compiler/backend` statement hoisting of conditions (the lowering that turns `else if` into `else { if }`), `select` lowering (S5-06, P-99) |

## Goal
Expressions that need setup statements work in an `else if` condition and in the argument of a `select` case function, as they already do in a plain `if` or a `val`.

## Scope
- in: GK-090: `if (t == "a") {...} else if (t == "b" && (cfg["k"] ?: "true") != "false") {...}` generates `if t == "b" && _t != "false"` with **no** declaration of `_t` at all (`go vet`: `undefined: _t`; `gokt build` reports nothing). The setup statements of the second condition must land in the `else { }` block before its `if`, and with `&&`/`||` respect short-circuit (the elvis runs only when `t == "b"`). GK-088: `onAfter((if (left < 1L) 1L else left).milliseconds) { }` inside `select { }` is `unsupported: When (origin IF) in a select block`; case arguments are evaluated before the Go `select`, so hoist them (in source order) before it.
- out: other statement positions with the same bug: if found, add them when the fix is the same code, else a Q row.

## Acceptance criteria
- [ ] golden: elvis, safe call and `when` expression in an `else if` condition, also as the right side of `&&` and `||`; side effects run only when Kotlin evaluates them (print-based golden)
- [ ] golden: `if` / `when` / elvis expressions as arguments of `onAfter`, `onSend`, `onReceive` channel expression; evaluation order = Kotlin's
- [ ] the case-body restriction of S5-06 stays (only the arguments are freed); the diagnostic, where still given, names the argument instead of the select block
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
GK-090 is silently broken Go (`gokt build` green, `go build` red). Verified on master with `/tmp/gkv/b` repro.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
