# P-44 · Export 8: distributing generated Go, the pure-Go consumer

| Field | Value |
|---|---|
| Stage / WP | S6.7, S6.9 (plan) |
| Depends on | P-37, P-43, ADR-0030 decisions #10 #11 #12 (owner) |
| Route | scout |
| Spec | docs/adr/0030-export-to-go.md (section 6), plan S6.9, ADR-0022 (versions), ADR-0028 (publishing), docs/open-questions.md (Q288 Q289 Q290 Q294) |

## Goal
A Go developer without JDK or Kotlin `go get`s a gokotlin library from a tagged repository and builds against it; `gokt export` produces that tree.

## Open decisions
| # | Question | Options | Assumed (recommendation) |
|---|---|---|---|
| 10 | Layout and import path | A keep `gen/` committed; B `gokt export --out <dir>` self-contained tree without `gen/`; C configurable output dir (`gokt.yaml`, P-03) | B |
| 11 | `//line` in distributed Go | A keep; B `--no-line`; C rewrite paths | A default, `--no-line` flag |
| 12 | `rt` types, minimum versions | A accept + record in `go.mod` / `api.txt`; B wrap; C forbid | A |

## Scope
- in: `gokt export --out <dir> [--no-line]`: the packages of the project (not `cmd/`) at `<module>/<kotlin package path>`, a `go.mod` with `require github.com/CaspianVahagn/gokotlin/rt <lockstep version>` and the `go` directive, `api.txt` (P-43), a generated `README` stub naming the compiler version; `gokt export --check` (output equals the committed tree, for a "generated Go is up to date" gate); import path rewritten consistently inside the tree; `tests/interop/consumer/`: **a pure Go module** (its own `go.mod`, `replace` to the local `rt` and to the exported library tree) that is built and tested by a runner step with **no JDK on `PATH`** (the step runs the Go commands with `JAVA_HOME` unset and `java` removed from `PATH`, and the exported library tree is committed under the case so the test needs only Go); the determinism test of S6.7 (export twice, `diff -r`) and the header check (every file starts with the generated-file comment).
- out: publishing to a Go proxy, tagging automation (`S8-10` handles `rt` / `bind` tags; a library repo tags itself), `gokt.yaml` schema (P-03).

## Deliverables
- `cli/.../Export.kt` (new) + unit tests; `compiler/driver` writer option for the line directives and the import root.
- `tests/interop/consumer/` (library tree, consumer module, `go test ./...`), runner support in `tests/runner` (JDK-less step).
- `docs/export.md` (new: how to publish a gokotlin library for Go users; versions, `rt`, the Go proxy), `docs/dialect.md` chapter finished, Q288 Q289 Q290 Q294 resolved.

## Acceptance criteria
- [ ] The consumer test passes with `java` not on `PATH` (the step fails if it is: the check is real).
- [ ] `gokt export` twice is byte-identical; `--check` fails when a Kotlin source changed and the tree was not regenerated.
- [ ] Without `--no-line` a panic escaping the library prints Kotlin `.kt:line` frames; with it, Go lines only.
- [ ] Import paths contain no `gen/`; `go vet ./...` and `gofmt -l` of the exported tree are clean.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Spike: `gen/shapes` import path is `example.com/lib/gen/shapes`; a consumer module with `replace example.com/lib => ../lib` and `rt` built and tested without any Kotlin. Overlaps with P-03 (CLI, `gokt.yaml`) and S8-10 (publishing): keep `export` a thin command.

<!-- On completion: append the Completion note (see TEMPLATE), git mv to tickets/done/, tick it in tickets/README.md -->

## Completion note
- Date: 2026-12-04
- Summary: **`gokt export --out <dir> [--no-line] [--check]`** (`cli/.../Export.kt`, `ProjectLayout.exportTarget`, `Driver.compile` option `LinePaths.NONE`): compiles in export mode into `build/gokt/export` with the import root `<module>/<Kotlin package path>` (no `gen/`; the package of `fun main` is not exported), writes `go.mod` (generated-code comment, module, the project's `go` directive, `require` of `rt` at the version of this `gokt` plus the project's other requirements, no `replace`), `go.sum`, `api.txt` (through `gokt-api`; `rt` resolves through the project's `replace` while it is written), `.gokt-marks` and a `README.md` naming the compiler version; only files that an export generates are replaced or removed in `--out` (generated `.go`, generated `go.mod` / `README.md`, `api.txt`, `.gokt-marks`; a foreign `go.mod` stops the export, so `--out .` cannot clobber the project); `--check` writes nothing and lists `missing` / `changed` / `stale`. `docs/export.md` (new) and `docs/dialect.md` ("Export to Go: distribution"). **Runner** (`tests/runner`): a project with `export.out` gets the export step (tree up to date, two exports byte-identical, every `.go` starts with the generated comment, no `gen/` import, `--no-line` has no `//line`, gofmt + vet of the tree with `rt` replaced by the checkout); a project without `src/` is a pure Go module run with `JAVA_HOME` unset and no JDK directory on `PATH` (`JdkFree`: a directory that mixes `java` with other tools becomes a directory of links; the step **fails when a JDK tool is still reachable**; `JdkFreeTest`). **Cases**: `tests/interop/consumer_lib` (Kotlin library, `export.out` -> `../consumer/lib`) and `tests/interop/consumer` (pure Go module, committed exported tree `lib/`, `replace` to the tree and to the local `rt`; tests the API, `@Throws` as `error` + `errors.As` to `rt.Throwable`, and that an escaping panic prints `Shapes.kt:` frames). `ExportTest`: byte-identical exports, tree contents, `--check` stale/ok, only generated files removed, README/LICENSE/hand-written Go kept, refusal to overwrite a foreign `go.mod`, program package left out, and with / without `--no-line` a real `go run` panic shows `Shapes.kt:N` / `Shapes.go:N` (no `.kt:`). The native launcher's table and `gokt/` were regenerated (`launcherSync`).
- Deviations from ticket/spec: decisions #10 B, #11 A + `--no-line`, #12 A as recommended. The README stub is `README.md` but a README that the export did not write is kept (and then no README is written). The pure-Go step lives in the existing interop runner (a project without `src/`), not a separate task. The Gradle tasks for export are not part of this ticket: P-82 (Q412).
- Findings / open questions added to docs/open-questions.md: Q410, Q414; Q288, Q289, Q290, Q294 resolved (Q285 by P-43). The umbrella P-01 stays open for the other S6 tickets.
- Verification (2026-12-04): `./gradlew build check e2eTest` BUILD SUCCESSFUL (unit tests incl. `ApiDumpTest`, `ExportTest`, `JdkFreeTest`, `LauncherTableTest`; goldenTest; interopTest incl. `export_api`, `consumer_lib`, `consumer`; launcherCheck; e2eTest 8 passed); `(cd bind && gofmt -l . && go vet ./... && go test ./...)` clean; `(cd rt && gofmt -l . && go vet ./...)` clean. The Gradle plugin was not touched (`-p gradle-plugin check` not run).
