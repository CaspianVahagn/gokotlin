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
- Date: 2026-12-21
- Summary: in `IrToGo.kt` (`templateParts`) a value of a Go stub class whose `GoCalls.stringMethod` finds a `String() string` method is a template part: `GoCalls.stringOf(e, m)` (new in `codegen/GoCalls.kt`) builds the same call `GoCalls.stringCall` makes for `x.toString()` (`x.String()`, the receiver read as `GoCalls.call` reads it). The branch sits before the nullable/unsupported diagnostic, so a nullable Go value is still reported.
- Deviations from ticket/spec (+ ADR link): none. The nullable Go value keeps the diagnostic (`nullable value ... in a string template`, S3-12), as the ticket allowed.
- Findings / open questions added to docs/open-questions.md: none new. Q598 and Q1090 moved to docs/close_questions.md (resolved).
- Docs: docs/dialect.md (the Stringer sentence in the template paragraph). The docs-site note in `../gokotlinDocs/src/content/docs/interop/calling-go.mdx` (section "`toString()` of a Go value": "A Go value in a string template is not supported yet ... write `\"${buf.toString()}\"`") is outside this tree and still says so: the sentinel updates it in gokotlinDocs, then `pnpm run publish`.
- EV workaround: none left in the app (EV-012 says the app already uses `k.toString()` and no site remains).
- Verification: `mise exec -- ./gradlew goldenTest -Pcase=go_stringer_template` -> PASS (golden `tests/golden/go_stringer_template/`: `"buf=" + b.String()`, `"dur=" + d.String()`, `"at " + t.String()` where `t` is `rt.Ptr(time.Unix(0, 0).UTC())`).
