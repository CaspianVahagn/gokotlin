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

## Completion note
- Date: 2026-12-04
- Summary: **`gokt-api`** (new Go command `bind/cmd/gokt-api`, package `bind/internal/api`): `dump -dir D [-marks F] [-out api.txt]` and `check -dir D -api F [-strict]` over the generated Go with `go/packages` + `go/types` (the `load` of `gokt-bind`); no Kotlin needed. Format v1 (documented in `docs/dialect.md`, "Export to Go: stability"): one line per exported const / var / func / type (kind, type parameters) / field / method (receiver kind) / interface method, sorted by package, name, kind, parameter *types* only (names are not API, ADR-0030 section 3), packages relative to the dumped directory (so `gen/` and an exported tree have the same lines), `# rt <module> <version>` and `# uses` header lines (comments are ignored by the check), `// internal` / `// protected` suffixes. **Marks** reach the Go tool through a sidecar `.gokt-marks` (`<mark> <package dir> <Owner.Name>`) that the compiler writes next to the generated packages (`GoNaming.apiMarks`, `IrToGo.apiMarks`, `Driver.compile(marksDir)`, only when there is a mark); `gokt export` copies it into the tree, so the check works without Kotlin. **CLI**: `gokt api-dump [--out] [--dir]`, `gokt api-check [--api] [--dir] [--strict]` (`cli/.../ApiDump.kt`; without `--dir` the project is built with `--export-check` first, so `gokt export` / `api-dump` get the P-41 self guard; with `--dir` nothing is built); exit 1 on a removal or change (`-` / `+` lines on stderr), additions only with `--strict`. The tool is found as `GOKT_API`, as the sibling `gokt-api` of `GOKT_BIND`, or built from `GOKT_BIND_DIR`; the native launcher installs it next to `gokt-bind` (`ensureBind`, `launcherSync` run), `gokt clean` keeps it. **Tests**: `bind/internal/api` table-driven tests (lines, determinism, package paths, marks, foreign packages, diff, `Run` check incl. addition passes / `-strict` fails / field to method fails); `cli/.../ApiDumpTest` (dump twice byte-identical, addition, removal, field to method, a directory without Kotlin sources equals the project's dump); `tests/interop/export_api` (committed `api.txt`, checked with `--strict` by the runner after every build; `api-negative/{field-to-method,removed-method,added-function}` variants whose `api-check` output must equal `expected.diff` exactly).
- Deviations from ticket/spec: the ticket says "`gokt api-check` prints `-` / `+` lines"; the check compares the lines (header comments ignored), so a changed `rt` version alone is not a failure. A mark change (`// internal` added) is a removal plus an addition. Not recorded in v1: promoted methods of embedded structs, struct tags, constant values (Q411). P-41 finding fixed on the way: `GoNaming.protectedExports` did not list `SetXSelf` (Q413). The Gradle plugin does not build `gokt-api` yet: P-82 (Q412).
- Findings / open questions added to docs/open-questions.md: Q411, Q412, Q413; Q285 resolved.
- Verification (2026-12-04): `./gradlew build check e2eTest` BUILD SUCCESSFUL (unit tests incl. `ApiDumpTest`, `ExportTest`, `JdkFreeTest`, `LauncherTableTest`; goldenTest; interopTest incl. `export_api`, `consumer_lib`, `consumer`; launcherCheck; e2eTest 8 passed); `(cd bind && gofmt -l . && go vet ./... && go test ./...)` clean; `(cd rt && gofmt -l . && go vet ./...)` clean. The Gradle plugin was not touched (`-p gradle-plugin check` not run).
