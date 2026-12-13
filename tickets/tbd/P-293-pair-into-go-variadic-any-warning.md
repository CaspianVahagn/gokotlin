# P-293 · Warn when a Kotlin `Pair` goes into a Go `...any` (`log.info("m", "k" to v)` prints `!BADKEY`)

| Field | Value |
|---|---|
| Stage / WP | stdlib workflow DSLs (spec 08, owner review 2026-12-13) |
| Depends on | P-283 |
| Route | major |
| Spec | docs/spec/08-stdlib-dsls.md#09-claims-not-probed-checked-by-the-ticket-named |

## Goal
Valid-looking Kotlin that slog prints as `!BADKEY` (and `go vet` flags) gets a compiler warning with `.kt:line:col`.

## Scope
- in: a warning (not an error) for a `kotlin.Pair` element of a Go variadic `...any` parameter; message names Go's key-value form
- out: —

## Acceptance criteria
- [ ] golden with the warning text
- [ ] `docs/dialect.md`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found by the spec 08 merge (U6). Confirm U6 first in P-283.
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.
