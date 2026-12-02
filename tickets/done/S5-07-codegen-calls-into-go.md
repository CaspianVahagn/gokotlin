# S5-07 · Codegen for calls into Go (errors, tuples, deref, imports)

| Field | Value |
|---|---|
| Stage / WP | S5.5 (plan) |
| Depends on | S5-04 |
| Route | scout |
| Spec | docs/spec/06-go-interop.md#sequence-call-into-go-returning-error, #stub-mapping |

## Goal
Generate correct Go for calls to stubbed Go functions, methods and fields.

## Scope
- in: error -> panic: `_t1, _t2 := os.ReadFile(p); if _t2 != nil { panic(rt.NewGoError(_t2)) }`; `GoError.unwrap()` keeps the original error; error-only results likewise; `fResult` variants build `rt.Result` without panicking
- in: tuple packing: `Tuple2/Tuple3` for multi-result, destructuring `val (a, b) = f()` emits direct `a, b := f()`
- in: auto deref/addr for struct-by-value vs pointer params and receivers (`&x` / `*p`, copy semantics via `copy()`)
- in: `[]byte` <-> `String` conversion helpers (`rt` or inline `[]byte(s)`/`string(b)`)
- in: import registry: Go import path from stub annotation, alias on collision, unused imports never emitted
- out: Kotlin implementing Go interfaces (S5-08); tags (S5-09)

## Deliverables
- codegen in the Go backend (new files), `rt/goerror.go` (`GoError`, `NewGoError`, `Unwrap`), `rt/tuple.go`, `rt/result.go` (new, with Go tests)
- `tests/golden/go_errors.kt`, `go_tuples.kt`, `go_deref.kt`, `go_bytes_string.kt` (+ `.out`, `.go`)

## Acceptance criteria
- [x] Goldens above pass, including `.panic` trace pointing at the Kotlin call line for an unwrapped error
- [x] Try/catch of `GoError` works and `errors.Is`/`As` reachable through `unwrap()`
- [x] Import registry test: two packages named `rand` get distinct aliases; no unused import
- [x] `cd rt && go test ./...` passes
- [x] `./gradlew goldenTest` passes
- [x] Definition of Done (CLAUDE.md) satisfied: goldens green, `gofmt -l` empty, `go vet` ok, readable Go, `//line` mappings, `docs/dialect.md` updated if user-visible

## Notes
- Pitfalls: multiple results with variadic args; method value vs call; pointer vs value receivers decide whether `x.M()` needs `&x` (addressable only); struct copy on assignment vs Go value semantics; nil-able results (Q7); generic Go funcs need type args inference or explicit `[T]`; evaluation order of temporaries.
- Keep generated names readable: Kotlin locals preserved, temporaries `_t`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-02
- Summary: Calls of the Go binding stubs generate Go. Backend: `codegen/GoStubs.kt` (`GoStub`: the `@GoName` of a declaration read from the IR), `codegen/GoCalls.kt` (function `pkg.F(args)`, method `x.M(args)` with promotion through `via`, field / variable read and write, `T()` as `&pkg.T{}`, `copy()`, the call of a named function type; the `error` as `rt.Check` / `rt.Must` / `rt.Must2` / `rt.Must3`, the `fResult` twin as `rt.ResultErr` / `rt.ResultOf*`, several results as `rt.MakePair` / `rt.MakeTriple`; the conversions of the stub), `lower/GoMultiResultLowering.kt` (`val (a, b) = f()` is `a, b := f()`, with an `error` `a, b, _t1 := f(); rt.Check(_t1)`), `TypeMapper.goClassType` (stub classes are `*pkg.T`, Go interfaces the interface, named non-struct types the value), `Qualifiers` + `ImportRegistry.toImports(used)` in goast (a package that nothing names is not imported; `rand` / `rand2` aliases). The stub generator now says which conversion a parameter, result or field needs (`GoName.params` / `returns`: `val`, `bytes`, `error`, the Go integer type, `!`) and marks the class of a named non-struct type (`recv = "value"`), and writes the minimum integer constants as `-2147483647 - 1` (`math.MinInt32` did not compile). rt: `rt/gocall.go` (`Check`, `Must*`, `ResultErr`, `ResultOf*`, `MakePair`, `MakeTriple`, `WrapError`, `ErrorOf`, `Int8s`, `Bytes`, `EncodeToByteArray`, `DecodeToString`) with `gocall_test.go`; `GoError` / `NewGoError` / `Unwrap` / `Result` / `Pair` / `Triple` already existed (S4-03, S4-05, S2-08) and were reused. stdlib: `String.encodeToByteArray`, `ByteArray.decodeToString` / `asList`, `List<Byte>.toByteArray`. Golden harness: `driver/GoBindings.kt` binds the standard packages that a case imports with the real `gokt-bind` through `BindingCache` (offline, cached under `build/golden/*/_bindings`), generates the stubs and passes them to `Driver.compile(stubs = ...)`; `LineCoverageTest` and `GoCallsTest` use it too. Goldens: `go_errors` (+ `.panic` with the Kotlin line of the uncaught call), `go_tuples`, `go_deref`, `go_bytes_string`, `go_unsupported` (`.err`). Docs: `docs/dialect.md` "Calling Go", spec 06 sequence.
- Deviations from ticket/spec (+ ADR link): the ticket's `rt/goerror.go`, `rt/tuple.go`, `rt/result.go` are `rt/throwable.go` + `rt/convert.go`, `rt/tuples.go` and `rt/result.go` from earlier tickets; the new helpers are in `rt/gocall.go`. The generated form of the error check is `rt.Must(f())` (one expression wherever the Kotlin call stood) instead of `_t1, _t2 := f(); if _t2 != nil { panic(rt.NewGoError(_t2)) }` (statements, which an expression position cannot have); the Go stack of the exception and its `.panic` line are the same. `GoName` got two members (`params`, `returns`) that ADR-0009 §11 did not list; no ADR (an addition to the stub annotation, documented in `GoName.kt` and `docs/dialect.md`).
- Findings / open questions added to docs/open-questions.md: Q159 (generics), Q160 (conversions that are not handled), Q161 (qualifier vs locals), Q162 (error values are wrappers), Q163 (pointer-receiver methods of value types); Q155 got the S5-07 note.
- Verification: `./gradlew check :stdlib:checkStdlib` (unit tests + 142 goldens incl. go_errors, go_tuples, go_deref, go_bytes_string, go_unsupported), `./gradlew :compiler:driver:test` (`GoCallsTest`, `StubGeneratorTest` conversions, `LineCoverageTest` over the new goldens), `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)`, `(cd bind && go vet ./... && go test ./...)`: green.
