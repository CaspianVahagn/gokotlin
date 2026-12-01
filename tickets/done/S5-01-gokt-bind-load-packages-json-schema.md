# S5-01 · gokt-bind: load packages → JSON schema v1

| Field | Value |
|---|---|
| Stage / WP | S5.1 (plan) |
| Depends on | S0-00 |
| Route | scout |
| Spec | docs/spec/06-go-interop.md#sequence-bind, #bind-json-schema-v1, #constraints |

## Goal
A Go tool in `bind/` loads Go packages and emits deterministic JSON (schema v1) describing their exported API.

## Scope
- in: CLI `gokt-bind -dir <module> -out <dir> <pkg>...` (`bind/main.go`); load via `golang.org/x/tools/go/packages` (v0.53.0) with NeedTypes|NeedSyntax|NeedDeps + `go/types`
- in: walk exported scope: types (struct/interface/named/alias, fields incl. embedded + tag, methods with pointerRecv/variadic, type params + constraints), funcs, consts, vars, doc comments
- in: recursive `TypeRef` (basic|named|pointer|slice|array|map|chan|func|interface|struct|typeparam)
- in: package errors -> stderr, exit 1; success -> `<pkg>.json`, exit 0
- in: package metadata: schemaVersion=1, module, moduleVersion, goVersion
- out: IMPLEMENTS data (S5-02); caching (S5-03); Kotlin stubs (S5-04); gokt CLI

## Deliverables
- `bind/main.go`, `bind/internal/...` (new) – loader, walker, JSON model, writer
- `bind/*_test.go` (new) – golden test harness with `-update` flag
- `bind/testdata/golden/<pkg>.json` (new) – goldens for fmt, strings, io, context, net/http, encoding/json, github.com/google/uuid
- `bind/testdata/gomod/` (new) – tiny module requiring uuid at a pinned version (go.sum committed)

## Acceptance criteria
- [ ] `cd bind && go test ./...` passes; goldens exist for the 7 packages above
- [ ] Running the tool twice yields byte-identical output (test builds twice and diffs)
- [ ] Keys and members sorted (types, funcs, methods, fields by name; fields keep declaration order only if documented in schema); no absolute paths or timestamps in JSON
- [ ] Unloadable package -> exit 1 with go/packages errors on stderr (test)
- [ ] Untranslatable constructs (unsafe.Pointer, complex constraints) are still recorded as TypeRef, not dropped; omission is S5-04's job
- [ ] `gofmt -l bind` empty, `go vet ./...` ok
- [ ] Definition of Done (CLAUDE.md) satisfied: goldens green, `gofmt -l` empty, `go vet` ok, readable Go, `//line` mappings, `docs/dialect.md` updated if user-visible

## Notes
- Pitfalls: determinism (map iteration, go/packages load order), generic funcs/types need TypeParam + constraint TypeRef, aliases vs defined types, embedded fields and promoted methods (record embedded flag only, promotion is stub-side), doc comments via go/doc or ast.CommentGroup.Text().
- Variadic: last param type is slice in go/types; keep `variadic: true` and element type decision documented.
- Pin uuid version in testdata go.mod so goldens are stable; goldens depend on the Go version, record goVersion and keep it out of golden diffs or pin toolchain (note in test).
- Spec ER diagram is the schema contract; changes need schemaVersion bump.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: bind/main.go (thin) + internal/app (CLI, JSON writer, file naming), internal/load (go/packages), internal/model (schema v1 structs), internal/walk/walk.go (types to model). Goldens for fmt, strings, io, context, net/http, encoding/json, github.com/google/uuid in bind/testdata/golden; testdata/gomod pins uuid v1.6.0 (go.sum committed). x/tools v0.53.0. Tests: golden (-update flag), determinism + no absolute paths, unloadable package -> exit 1, usage exit 2, TypeRef kinds incl. unsafe.Pointer and constraint unions.
- Deviations from ticket/spec (+ ADR link): Schema additions beyond the ER diagram (typeParams, embeds, unions, sealed, TypeRef detail) and file naming documented as a constraint bullet in docs/spec/06-go-interop.md. goVersion is major.minor. Tests run with GOWORK=off.
- Findings / open questions added to docs/open-questions.md: Q17
- Verification: `cd bind && gofmt -l . && go vet ./... && go test ./...` pass; `go test ./... -update` rewrites goldens; CLI run twice on `fmt net/http` (GOWORK=off, -dir testdata/gomod) into two temp dirs, `diff -r` empty.
