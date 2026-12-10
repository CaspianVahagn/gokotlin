# P-160 · Non-null Go interface results: `(T, error)` and a `bind.nonNull` list (GK-025)

| Field | Value |
|---|---|
| Stage / WP | binder stubs, genki findings 2026-12-10 |
| Depends on | P-154 (same `TypeMapper` code) |
| Route | scout |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-025"; `docs/dialect.md` "Nullability of a Go result (P-124, Q481)"; ADR-0009; owner decision 2026-12-10 |

## Goal
Fewer `!!` at Go calls: (1) the `T` of a Go `(T, error)` result (throwing form) is non-null, as the error is already thrown; (2) a `gokt.yaml` `bind.nonNull:` list of Go symbols (`context.Background`, `charm.land/lipgloss/v2.Color`, `encoding/base64.StdEncoding`) makes those results / variables non-null.

## Scope
- in: stub generation for both rules; the `Result` twin and function values keep their current nullability; a nil that Go returns anyway in a non-null position is checked at the call (a Kotlin NPE-equivalent, not a later nil dereference) — decide and document where the check goes.
- in: config parsing + validation of `bind.nonNull` (unknown symbol: warning), included in the bind cache key; `gokt init` template mentions it commented out.
- in: write an ADR (or ADR-0009 amendment) for the rule; `docs/dialect.md` rule 1; docs site `interop/` + `reference/agents.md`.
- in: consider shipping a small built-in default list for the Go stdlib (`context.Background`, `context.TODO`) — decide in the ADR.
- in: P-154 made defined func types nilable in results, which added `!!` at functional-option constructors (`withWidth(30)!!`, `lightDark(dk)!!` in `launcher/src/main/kotlin/tui/Tui.kt`, `Theme.kt`) and at `context.WithCancel`'s `CancelFunc` (`cancel!!()` in `tests/golden/go_err_discarded`, e2e `go_binder_gaps`). The rule chosen here must remove those `!!` too: e.g. the built-in default list covers `context.WithCancel` / `WithTimeout` / `WithDeadline` results, and the ADR decides whether a defined func type returned by a function of its own package (the functional-option shape) counts as non-null. Remove the then-redundant `!!` in repo sources.
- out: binder heuristics from Go source.

## Acceptance criteria
- [ ] StubGeneratorTest / binding golden pins: `(T, error)` result -> `T`; nonNull-listed function result and package var -> non-null
- [ ] e2e projects and launcher still build (`!!` that became redundant only warns; remove it in repo sources)
- [ ] `./gradlew goldenTest e2eTest launcherCheck` green; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
