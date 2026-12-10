# P-163 · On a type/function name clash in Go, the function yields (GK-031, GK-005)

| Field | Value |
|---|---|
| Stage / WP | naming (plan §3.2), genki findings 2026-12-10 |
| Depends on | — |
| Route | scout |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-031"; plan §3.2 naming; owner decision 2026-12-10 |

## Goal
`class Pipeline` + `fun pipeline(...)` keeps the Go type `Pipeline`; the function gets the suffix (`Pipeline_2` or the existing suffix scheme), since Go code names types far more often and `fun foo` + `class Foo` is the standard Kotlin DSL shape.

## Scope
- in: the clash resolver prefers types over functions (and properties?) — decide for property vs type and property vs function; keep output deterministic; `@GoName` still wins.
- in: the warning names the renamed function and suggests `@GoName`.
- in: ADR (naming rule change), `docs/dialect.md` naming table, docs site; export-to-Go naming (`api.txt`) if affected.

## Acceptance criteria
- [x] golden `name_clash_type_function` pins `type Pipeline struct` + renamed function
- [x] all goldens regenerated only where the rule changes, diffs reviewed; `./gradlew goldenTest e2eTest launcherCheck` green
- [x] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10
- Summary: `compiler/backend/.../codegen/GoNames.kt` `resolve`: the clashing names are handed out in a stable sort by `clashRank`: a Go type (class, interface, enum, object type, the generated `PKey` / `ShapeBase` / SAM func type / companion type) first, then a value (property, field, object / companion value, enum entry, enum tables), then a function (function, method, accessor, `NewX`, generated functions); declaration order within a rank. The same rule applies to the members of a class (field before method, GK-005). `@GoName` names are fixed before the ranks. The rename warning (`IrToGo.reportRenames`) names the renamed declaration, the holder and the fix: ``function `pipeline` is `Pipeline_2` in Go: `Pipeline` is taken by class `Pipeline` (on a clash a type keeps its name, then a property, then a function); choose its Go name with @GoName("...")``. Export check (ADR-0030 #3) unchanged: a numbered exported name is still an error, now on the lower-ranked declaration. Golden `name_clash_type_function` (`type Pipeline struct` + `func Pipeline_2`, field `Settings` + method `Settings_2`, `var Version` + `func Version_2`, `type Counter` + `var Counter_2`); `DriverTest` "on a name clash the type keeps its name and the warning names the function, who holds the name and GoName (P-163)". No existing golden changed (all 390 PASS without regeneration; `export_name_clash`, `export_defaults_clash` .err unchanged; `tests/interop/export_naming` resolves all clashes with `@GoName`). ADR-0047, `docs/dialect.md` (naming table, rename paragraph, top-level properties, class members table, export mode), docs site `decisions/names-and-visibility.md`.
- Deviations from ticket/spec (+ ADR link): property vs type: the type wins; property vs function: the property wins ([ADR-0047](../../docs/adr/0047-name-clash-type-keeps-name.md)); the yielding function keeps the `_2` scheme (no `Fn` suffix).
- Findings / open questions added to docs/open-questions.md: none
- Verification (2026-12-10, one run after all three tickets): `./gradlew build` PASS (goldenTest 390 passed 0 failed, debug 9/9, launcherCheck OK, `:compiler:backend:test`, `:compiler:driver:test`, `:cli:test`); `./gradlew e2eTest` PASS (23 passed, 0 failed); docs site `pnpm run publish` OK. `gradle-plugin check` and `rt` not run (not touched).
