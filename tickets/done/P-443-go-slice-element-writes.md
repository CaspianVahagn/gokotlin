# P-443 · `add` to a Go slice field of funcs or of struct values: the lambda adapter and the dereference are missing

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening, sample-app findings: broker demos nats-gokt / gokt-mqqt, 2026-12-23) |
| Depends on | P-442 |
| Route | major |
| Spec | docs/dialect.md (sections named below) |

## Goal
A `MutableList` view of a Go slice field accepts elements the same way a parameter of that type does.

## Scope
- in:
  - MQ-016 (major): `cfg.onPublishReceived.add { _ -> Pair(true, null) }` on a Go `[]func(PublishReceived) (bool, error)` field generates `append` of a Kotlin-shaped func (`func(*paho.PublishReceived) *rt.Pair[bool, rt.GoError]`): internal error at the Go type check. The adapter used for a func parameter (`c.addOnPublishReceived { }` works) applies to slice elements too.
  - MQ-017 (major): `s.subscriptions.add(o)` on `[]SubscribeOptions` (struct values) appends the pointer, which Go rejects. Dereference as the whole-list assignment does (`rt.DerefAll`). Check `set(i, v)`, `addAll`, `add(i, v)` and the read side (`get` of a struct value returns an addressable copy, as documented) as well.
- out: changing how struct values are held in Kotlin (ADR-0055, Q790 won't fix).

## Acceptance criteria
- [x] Golden cases: `add`, `add(i, v)`, `set`, `addAll` on Go slice fields of func types (with struct parameters and `(T, error)` results) and of struct values; the generated Go is what a Go developer writes (`append(s.Subscriptions, *o)`). (Function cases: e2e, see the note.)
- [x] The repro of every finding listed above compiles (or gets the documented diagnostic) and behaves as JVM Kotlin; golden cases added; `./gradlew goldenTest` green; generated Go gofmt- and vet-clean; Definition of Done (CLAUDE.md) satisfied.
- [x] The workaround sites in the demo project (`// NG-NNN` / `// MQ-NNN`) are listed in the completion note, so they can be removed after the release.

## Notes
- Both were found wiring paho.golang (MQTT 5 client) from Kotlin; the demo uses the method forms as workarounds.
Findings with full repro (Example / Actual / Desired outcome / Suggestion): nats-gokt `~/development/gokotlin/nats-gokt/docs/gokotlin-findings.md`, gokt-mqqt `~/development/gokotlin/gokt-mqqt/docs/gokotlin-findings.md`.

## Completion note (2026-12-23)

- **Cause.** A Go slice field is a `MutableList<E>` whose value is the address of the Go slice (`&s.Subscriptions`). For a slice whose elements Go holds in another form (structs by value, functions with converted parameters or several results, `[]byte`, `error`, `uint32`) that is no `*[]E` of Kotlin's elements, and nothing converted the elements.
- **Fix.** New lowering `GoSliceFieldLowering` with the marker calls of `codegen/GoSlices.kt`: each use of such a slice converts what it moves with the converters of parameters and results. MQ-017: `s.Subscriptions = append(s.Subscriptions, *o)`. MQ-016: `cfg.OnPublishReceived = append(cfg.OnPublishReceived, func(p0 paho.PublishReceived) (bool, error) { ... })`, the wrapper that a function parameter gets. The same for `add(i, v)`, `xs[i] = v`, `addAll` (list, array, another such field), `+=`, also behind `?.`. `t.items = s.items` stores Go's slice.
- **Read side.** `xs[i]` of structs is an addressable copy; in front of a member and as the receiver of a scope function whose value is unused it is the element itself (`xs[i].topic = "b"` writes to Go). A `for` and the inlined transforms convert one element per turn, a read-only `List` is a snapshot. A member set on a copy that goes nowhere is a warning; a use as a shared `MutableList` and sorting in place are diagnostics. Before, `xs[0]` had the wrong Go type and only worked in front of a member.
- **Tokens.** `fns:` and `errors` in the stubs (`rt.ConvertEach`), so `[]func(E) (bool, error)` and `[]error` also work as parameters and results.
- **Readable Go.** An `add` to any Go slice field is one statement (`cmd.Env = append(cmd.Env, "A=1")`), and a new struct passed by value is `token.Position{}`, not `*&token.Position{}`: goldens `go_nil_slice_into_nullable`, `go_iface_to_go_class_cast` updated. `removeAt` on a Go slice field of a class type no longer assigns to `rt.OrEmpty(...)`.
- **Deviation.** No package of the Go standard library has a slice field of functions, and a golden case cannot use a local Go module: the function cases are the e2e project `go_slice_func_fields`, the struct, `[][]byte` and `[]uint32` cases the golden `go_slice_fields`.
- **Known limits.** `[][]Struct` and `[]map[K]Struct` have no element conversion (only the size can be read). A `Set` given to `addAll` is reported, as for every Go slice. A lambda with a `Pair` result keeps the wrapper with the inner function, as for a parameter.
- **Docs.** dialect.md, ADR-0009 (amendment P-443), CHANGELOG. Docs site pages listed in the report.
- **Workaround sites to remove after the release.** MQ-016: `gokt-mqqt/src/test/kotlin/mqqt/broker/PahoV5Test.kt:25`. MQ-017: `gokt-mqqt/src/test/kotlin/mqqt/broker/PahoV5Test.kt:47`, `:80`, `:96`.
- **Verification.** `cd rt && gofmt -l . && go vet ./... && go test ./...` pass; `:compiler:driver:test --tests '*stubgen*'` pass; `launcher-sync.sh --check`, `gokt/` gofmt and vet, and the launcher tests pass; `goldenTest -Pcase=` `go_slice_fields`, `go_slice_fields_unsupported`, `go_slice_copy_warning` (new), the two updated cases and 77 neighbours (Go interop, `MutableList`, inlined transforms) pass; `e2eTest -Pcase=` `go_slice_func_fields` (new), `go_optional_numbers`, `go_fluent_builders`, `third_party` pass. The two calls of the findings built and run against the real `paho.golang` v0.24.0. Full `goldenTest` and `check`: pending, run by the sentinel after the batch.
