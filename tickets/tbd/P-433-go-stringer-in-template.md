# P-433 · A Go value with `String() string` in a string template calls it (EV-012, Q598)

| Field | Value |
|---|---|
| Stage / WP | post-0.15, findings of the eva-ui-task-manager demo (gogpu/ui) |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md; eva-ui-task-manager `docs/gokotlin-findings.md` |

## Goal
`"key $k"` of a Go named type with a `String()` method (gogpu `event.Key`, `*bytes.Buffer`, `time.Duration`) compiles like `"key ${k.toString()}"`, through `GoCalls.stringMethod` as `goToString` does.

## Scope
- in: the construct below, its neighbours named in the acceptance criteria
- out: other findings of the same app (their own tickets P-425..P-434)

## Repro / context
Q598 (open since P-241) and EV-012 are the same gap. A Go type without `String()` stays the current diagnostic.

Source: eva-ui-task-manager `docs/gokotlin-findings.md` (full text, diagnostic, workaround site `// EV-NNN`). Q rows: Q598, Q1090.

## Acceptance criteria
- [ ] golden `go_stringer_template` (value and pointer receivers, a nullable Go value, a named number type)
- [ ] Q598 closed; interop/calling-go docs note removed
- [ ] the eva workaround can be removed (say which `// EV-NNN` site; the sentinel updates the app)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification:
