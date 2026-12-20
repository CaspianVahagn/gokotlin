# P-430 · Companion objects of interfaces and enum classes (EV-003, EV-007)

| Field | Value |
|---|---|
| Stage / WP | post-0.15, findings of the eva-ui-task-manager demo (gogpu/ui) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; eva-ui-task-manager `docs/gokotlin-findings.md` |

## Goal
`interface Mod { companion object : Mod }` and `enum class Preset { ...; companion object { fun byId(id: String): Preset? } }` compile: the companion is a package-level singleton as for a class.

## Scope
- in: the construct below, its neighbours named in the acceptance criteria
- out: other findings of the same app (their own tickets P-425..P-434)

## Repro / context
Today: `unsupported: companion object of interface Mod (S3-03 follow-up)` and `unsupported: companion object of enum class Preset (S3-03 follow-up)`. The enum case is the usual home of a parse function; the interface case is the `Modifier` idiom.

Source: eva-ui-task-manager `docs/gokotlin-findings.md` (full text, diagnostic, workaround site `// EV-NNN`). Q rows: Q1086, Q1087.

## Acceptance criteria
- [ ] goldens `companion_of_interface` (members, the companion as a value of the interface, `@GoName`) and `companion_of_enum` (`byId` over `entries`, a constant, `@JvmStatic` no-op)
- [ ] Go names follow the class companion rule (`ModCompanion` or as documented); dialect.md S3-03 row updated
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
