# P-43 · Export 7: `gokt api-dump`, `api.txt`, API check

| Field | Value |
|---|---|
| Stage / WP | S6.8 (plan) |
| Depends on | P-37, ADR-0030 decision #13 (owner); best after P-39 to P-41 so the marks they define exist |
| Route | scout |
| Spec | docs/adr/0030-export-to-go.md (section 5), plan S6.8, ADR-0016 (bind module), docs/open-questions.md (Q285) |

## Goal
`gokt api-dump` writes the exported Go surface to `api.txt`; `gokt api-check` fails when the surface differs from the committed file.

## Open decisions
| # | Question | Options | Assumed (recommendation) |
|---|---|---|---|
| 13 | Source of `api.txt` | A Go tool over the generated Go with `go/types`; B from Kotlin IR; C `apidiff` | A |

## Scope
- in: a Go command in the `bind` module (`gokt-api`, `go/packages`, no third-party dependency beyond `golang.org/x/tools`): per package, sorted, deterministic lines for exported funcs, types (kind, type parameters), methods (receiver kind), struct fields, consts, vars, interface methods; marks `// internal` (P-37), `// protected` (P-41); the `rt` types that appear (decision #12); header with the `rt` version; `gokt api-dump [--out api.txt] [--dir gen]` and `gokt api-check [--api api.txt]` in `cli/` (exit 1 on a difference, prints `-` / `+` lines; additions only fail with `--strict`); a Gradle task or the e2e runner step that runs the check for `tests/interop` cases.
- out: where the generated Go lives (P-44), `apidiff` compatibility classes.

## Deliverables
- `bind/cmd/gokt-api/` (new) + table-driven Go tests (`bind` rules: gofmt, vet), `cli/.../ApiDump.kt` (new) and its unit test, `tests/interop/export_api/` (a library, committed `api.txt`, a negative test: remove a method / turn a field into a method, check fails with the expected diff).
- `docs/dialect.md` ("Export to Go": stability), `docs/cli.md` or the dialect CLI section (new commands).

## Acceptance criteria
- [ ] `api-dump` twice gives byte-identical files; ordering independent of map iteration.
- [ ] The negative case from the spike (`val x = 1` -> `val x get() = 1`: field `X` becomes method `X()`) fails the check.
- [ ] Adding a function passes without `--strict`, fails with it.
- [ ] Works on a directory without any Kotlin sources (the distributed module of P-44).
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Keep the line format stable from the first release: it is itself an API. Coordinate the CLI shape with P-03 (`gokt.yaml` / subcommands).

<!-- On completion: append the Completion note (see TEMPLATE), git mv to tickets/done/, tick it in tickets/README.md -->
