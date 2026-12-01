# S5-02 · gokt-bind: interface satisfaction

| Field | Value |
|---|---|
| Stage / WP | S5.1 (plan) |
| Depends on | S5-01 |
| Route | drone |
| Spec | docs/spec/06-go-interop.md#sequence-bind, #bind-json-schema-v1 (IMPLEMENTS) |

## Goal
Extend gokt-bind to emit, for every named type, which in-scope interfaces it satisfies as `T` or as `*T`.

## Scope
- in: for every named non-interface type x every interface in scope (bound packages + transitive), call `types.Implements(T, I)` and `types.Implements(*T, I)`
- in: `IMPLEMENTS {iface: "pkg.Name", viaPointer: bool}`; if T implements, viaPointer=false only (pointer is implied); if only *T, viaPointer=true
- in: skip empty interface and interfaces with unexported methods from other packages; skip constraint-only interfaces (type sets)
- in: sorted deterministic output; update the S5-01 goldens
- out: using the data in stubs (S5-04); `@GoImplements` escape hatch (post-POC)

## Deliverables
- `bind/internal/implements.go` (new) – satisfaction computation
- `bind/internal/implements_test.go` (new) – unit tests on a synthetic package in `bind/testdata/`
- updated `bind/testdata/golden/*.json`

## Acceptance criteria
- [ ] Synthetic test: value-receiver type -> viaPointer=false; pointer-receiver-only type -> viaPointer=true; unrelated type -> none
- [ ] Golden shows e.g. `strings.Builder` (*Builder) implements `io.Writer`, `strings.Reader` implements `io.Reader`
- [ ] Output remains byte-identical across runs; runtime on the S5-01 package set under a few seconds
- [ ] `cd bind && go test ./...` passes
- [ ] Definition of Done (CLAUDE.md) satisfied: goldens green, `gofmt -l` empty, `go vet` ok, readable Go, `//line` mappings, `docs/dialect.md` updated if user-visible

## Notes
- Pitfalls: pointer receivers decide the method set (T lacks them); interfaces embedded from other packages; generic types need instantiation or are skipped (document); n x m cost, restrict to interfaces in scope and exported names.
- Go interfaces are structural, Kotlin nominal: this data is what lets stubs declare supertypes.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: internal/walk/implements.go: IMPLEMENTS per exported non-generic struct/named type vs. exported non-generic interfaces of the package and its direct non-internal imports (rules in doc comment); viaPointer only when T lacks the methods. Synthetic fixture bind/testdata/gomod/synthetic; tests in internal/walk/walk_test.go; goldens regenerated (single -update run). Whole golden run about 2s.
- Deviations from ticket/spec (+ ADR link): File is bind/internal/walk/implements.go and tests in internal/walk/walk_test.go instead of bind/internal/implements*.go (package layout). Generic types and generic interfaces skipped (documented). Scope uses direct imports, not the transitive closure, so output is independent of the other requested packages.
- Findings / open questions added to docs/open-questions.md: Q16
- Verification: `cd bind && gofmt -l . && go vet ./... && go test ./...` pass; `go test ./... -update` rewrites goldens; CLI run twice on `fmt net/http` (GOWORK=off, -dir testdata/gomod) into two temp dirs, `diff -r` empty.
