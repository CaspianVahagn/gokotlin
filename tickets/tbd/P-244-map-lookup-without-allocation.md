# P-244 · `m[k] ?: d`, `m[k] != null`, `m[k]?.let { }` as Go's `v, ok := m[k]` instead of a heap-allocated `rt.Lookup` box

| Field | Value |
|---|---|
| Stage / WP | Readable Go output (owner request 2026-12-12, measured over 399 goldens / 74k lines and genki gen/ 259 files / 100k lines) |
| Depends on | P-243 |
| Route | major |
| Spec | `rt.Lookup` (rt/null.go), elvis / safe-call / null-check lowering |

## Goal
Reading a map with a default allocates nothing and is the idiomatic Go comma-ok form.

## Scope
- in: the consumers elvis, `== null` / `!= null`, `?.let`/`?.` and smart cast after `if (m[k] != null)` of a `Map<K, V>` lookup; `getOrDefault` / `getOrElse` if they also go through `rt.Lookup`. Keep `rt.Lookup` where a real `V?` value escapes (stored, returned, passed).
- out: nullable primitives in general (escape analysis): record a Q row with an estimate instead.

## Acceptance criteria
- [ ] `inventory[sku] ?: 0` is `v, ok := inventory[sku]; if !ok { v = 0 }` (or an equivalent without `&`), a stored zero value is still not `null` (golden)
- [ ] rt.Lookup count in genki (65) and goldens (35) reported before/after; a Go benchmark in rt or a note with `go build -gcflags=-m` showing no escape for the new form
- [ ] Definition of Done (CLAUDE.md) satisfied, in particular item 3 (readable output) and 4 (`//line` mappings stay correct)

## Notes
Measured: `rt.Lookup` returns `&v`, one allocation per lookup.

Golden `.go` files change wholesale: regenerate with `-PupdateGolden`, but every `.out` (program output) must stay byte-identical, which is the behaviour check. `gokt/` (generated launcher) is regenerated with `./gradlew launcherSync`; `launcherCheck` must pass. Report before/after counts of the targeted patterns and total generated lines.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result (incl. before/after counts of the patterns below over tests/golden and genki's gen/)
