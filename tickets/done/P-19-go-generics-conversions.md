# P-19 · Go generics and wider conversions in interop (from P-11)

| Field | Value |
|---|---|
| Stage / WP | S5 (plan), post-POC; split from P-11 on 2026-12-02 |
| Depends on | R-01, P-11 |
| Route | research → scout |
| Spec | docs/open-questions.md Q156 Q157 Q158 Q159 Q160 Q162 Q164; docs/adr/0009 |

## Goal
Generic Go functions and types are callable, conversions cover multiple results and nested shapes, and the binding model handles transitive packages and nilability.

## Scope
- in: Q159 generic Go functions / types (`f[T](...)`, `atomic.Pointer[T]`), Q157 generic interfaces and constraints, `fResult` twins on interfaces; Q160 multi-result and nested conversions; Q156 transitive packages (depth 1); Q158 nilability annotations; Q162 stable `GoError` wrapper per value; Q164 open classes / objects implementing Go interfaces

## Owner decisions (2026-12-03)
- Q156: **bind transitive packages one level deep by default**: the packages named in the exported signatures of the imported packages get full stubs; their own dependencies stay opaque. The rule depends on the imported packages' public API, not on which members the program uses (stable cache). Later `gokt.yaml` knobs (P-03): `bind.transitive: 0` to switch off, `bind.extra: [...]` for deeper packages; P-19 does not wait for P-03.
- Q158: **pointer parameters of Go functions and methods that Kotlin calls are nullable (`T?`)**; this reverses the ADR-0009 §4 rejection "nullable pointer parameters everywhere" for called functions (a non-null argument needs no check; `f(g())` with a `T?` result no longer needs `!!`; a nil Go dereference is a run-time panic converted to a Kotlin exception, P-11). Parameters of interface methods and callbacks that Kotlin implements stay non-null; results and fields unchanged. Overrides that tighten a parameter are optional (P-03), nothing depends on them.

## Acceptance criteria
- [x] ADR for the generics instantiation and the transitive-binding rule (ADR-0025, ADR-0009 amendment)
- [x] interop cases per Q: goldens `go_generics` (`sync.OnceValue`, `cmp.Or`, `atomic.Pointer[string]`), `go_multi_results`, `go_error_identity`, `go_iface_object`, `go_transitive`, `go_nullable_param`, `go_unsupported` (class type argument); `atomic.Pointer[Config]`, `slices.SortFunc` and an open class as a Go interface are P-26
- [x] the Q rows dispositioned (Q156, Q158 resolved; Q157, Q159, Q160, Q162, Q164 in part, the rest P-26); Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-03
- Summary: **Q156** `GoBindings` binds the packages that the exported API of the imported ones names, one level deep (`BindPackage.referencedPackages`; standard packages and packages of `go.mod` modules; a failed extra bind is skipped with a log line; `GOKT_BIND_TRANSITIVE=0` switches it off; `BindingCache.DATA_REVISION` 3). **Q158** `Pos.PARAM` pointer parameters are `T?`, new `Pos.ELEMENT` keeps the nested ones non-null (ADR-0009 amendment). **Q159** generic Go functions are called with explicit Go type arguments, generic types get a zero value and members (`GoCalls.goTypeArguments`, `substitution`); a class as type argument is reported. **Q160** several results with conversions are a called function literal that builds the tuple (`GoCalls.convertedTuple`), `[][]byte` is `rt.BytesList` / `rt.Int8sList` (token `bytes2`). **Q162** `GoErrorBase.Equals` / `HashCode`. **Q164** an `object` implements a Go interface. Goldens `go_generics`, `go_multi_results`, `go_error_identity`, `go_iface_object`, `go_transitive`, `go_nullable_param`; `go_unsupported` now shows the class type argument. Unit tests: `StubGeneratorTest` (nullable parameters, `referencedPackages`, `bytes2`), `rt` (`TestBytesList`, `TestGoErrorEquals`).
- Deviations from ticket/spec (+ ADR link): Q157 (type-set constraints, generic interfaces, `fResult` on interface methods), struct type arguments (`atomic.Pointer[Config]`, `slices.SortFunc`), open classes and Kotlin interfaces implementing Go interfaces, arrays / function values with `error` / `*int32` conversions and `===` of errors are not done: new ticket P-26. [ADR-0025](../../docs/adr/0025-go-generics-transitive-binding.md), [ADR-0009](../../docs/adr/0009-go-binding-stubs.md) amendment.
- Findings / open questions added to docs/open-questions.md: Q220 (stub set size and frontend time of the transitive binding). Build time of `tests/e2e/gin_sqlite` (`gokt build`, two runs each, `GOKT_BIND_TRANSITIVE=0` against the default): cold cache 8.2 s / 8.4 s without, 11.1 s / 11.6 s with (+3 s, about +35 %); cached 6.2 s / 6.3 s without, 8.3 s / 8.5 s with (+2.1 s, about +35 %); 31 stub files with the transitive packages.
- Verification: `./gradlew check :cli:test e2eTest` green (230 golden cases, 5 e2e apps, JVM unit tests); `(cd rt && gofmt -l . && go vet ./... && go test ./...)` clean; `bind/` untouched (`go vet` clean). Existing goldens changed: `go_unsupported` (`.kt` and `.err`: its generics and conversion lines now compile and moved to `go_generics` / `go_multi_results`); no other golden output changed.
