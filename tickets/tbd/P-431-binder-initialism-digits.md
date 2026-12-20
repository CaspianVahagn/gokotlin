# P-431 · Binder lowerCamel keeps an initialism with trailing digits as one word: `RGBA8` is `rgba8` (EV-001)

| Field | Value |
|---|---|
| Stage / WP | post-0.15, findings of the eva-ui-task-manager demo (gogpu/ui) |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md; eva-ui-task-manager `docs/gokotlin-findings.md` |

## Goal
Stub names of Go identifiers like `RGBA8`, `RGB8`, `HTTP2`, `SHA256` are `rgba8`, `rgb8`, `http2`, `sha256`, consistent with `RGBA` → `rgba` and the dialect's naming table.

## Scope
- in: the construct below, its neighbours named in the acceptance criteria
- out: other findings of the same app (their own tickets P-425..P-434)

## Repro / context
Today gogpu/ui `widget.RGBA8` binds as `rgbA8`, `RGB8` as `rgB8`. Breaking for code using the old stub names (alpha: no migration phase, Q932); check genki, goktmark, realworld and the launcher for uses.

Source: eva-ui-task-manager `docs/gokotlin-findings.md` (full text, diagnostic, workaround site `// EV-NNN`). Q rows: Q1088.

## Acceptance criteria
- [ ] bind test table with `RGBA8`, `RGB8`, `HTTP2Server`, `SHA256Sum`, `X509KeyPair`, `UTF8Valid`, `Int64`, `IPv4`
- [ ] goldens / sample projects that use the old names updated; CHANGELOG breaking entry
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
