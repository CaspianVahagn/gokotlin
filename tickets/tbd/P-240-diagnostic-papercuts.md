# P-240 · Diagnostic papercuts: embedded-field hint, same-named private classes, local-class cascade, `toString()` of a Go `Stringer`, `onTimeout`, the `_2` hint (GK-060, GK-061, GK-062, GK-069, GK-071, GK-091)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave 2 (genki `docs/gokotlin-findings.md`, verified on master after 0.6.1-alpha, 2026-12-11) |
| Depends on | — |
| Route | major |
| Spec | frontend-bridge diagnostics, `GoNames` clash warning, call mapping of Go types |

## Goal
Each listed diagnostic names the real cause and the fix; one is replaced by working code.

## Scope
- in: GK-091 (feature): `x.toString()` on a Go type that has `String() string` is `x.String()` (pointer and value receivers); without `String()`, the diagnostic names `fmt.sprint(x)`. GK-061: `Unresolved reference 'FileHeader'` on a bound Go type gets `(the embedded Go field FileHeader is 'fileHeader')`. GK-062: two `private class Dup` in two files of one package give `Cannot access 'class Dup': it is private in file`: either rename the second like file-private functions (`_2` + warning) or a diagnostic naming the clash (`Go packages share one namespace: private class Dup is also declared in P1.kt`); pick the cheaper correct one. GK-069: after `unsupported: local class Denied`, drop the follow-up errors for its uses (`call to main.gk069.Denied.<get-v> has no Go mapping`). GK-071: `Unresolved reference 'onTimeout'` inside `select` names `onAfter`. GK-060: the `_2` clash warning for a **public** function adds `or make it private` (a private function keeps its lowercase name and cannot clash; verified).
- out: `is List<*>` from `Any?` (GK-068, documented limitation, P-241).

## Acceptance criteria
- [ ] a diagnostic test per item (frontend-bridge or CLI test), golden for GK-091 (`Buffer.toString()` and a value-receiver `time.Duration.toString()`)
- [ ] no other diagnostic text changes
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
All six reproduced on master (`/tmp/gkv/a`, `/tmp/gkv/c`).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
