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
- [x] goldens `companion_of_interface` (members, the companion as a value of the interface, `@GoName`) and `companion_of_enum` (`byId` over `entries`, a constant, `@JvmStatic` no-op)
- [x] Go names follow the class companion rule (`ModCompanion` or as documented); dialect.md S3-03 row updated
- [x] the eva workaround can be removed (say which `// EV-NNN` site; the sentinel updates the app)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-21
- Summary: `ClassCodegen.supported` no longer rejects a companion of an interface or an enum class; `declareInterface` and `declareEnum` call `declareCompanion` as the class path does (naming already covered every kind: `ModApply`, `PresetById`, `modCompanionType` / `ModCompanion` when the companion implements an interface). The enum companion reads `entries` / `values()` and the constants as the enum's own methods do. Goldens `companion_of_interface` (members, lazy-free state, the companion as a value of the interface, an inherited default member through it, `@GoName`, `@JvmStatic`, an interface companion without supertype) and `companion_of_enum` (`byId` over `entries`, a constant, a `val` that is an entry, a private `var`, `values()`, a companion that implements an interface). `docs/dialect.md` S3-03 table gets the row. The `// EV-003` and `// EV-007` workarounds of the eva app can go.
- Deviations from ticket/spec (+ ADR link): none; `x is Mod` on the companion itself is still the existing unsupported `instanceof` (as for a class), the golden checks it through `Any`.
- Findings / open questions added to docs/open-questions.md: none (Q1086, Q1087 closed)
- Verification: `goldenTest -Pcase=companion_of_interface`, `-Pcase=companion_of_enum`, then `goldenTest goldenProdTest` all passed, no existing `.go` changed.
