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
