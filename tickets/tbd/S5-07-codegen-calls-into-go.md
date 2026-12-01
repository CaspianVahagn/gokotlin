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
- [ ] Goldens above pass, including `.panic` trace pointing at the Kotlin call line for an unwrapped error
- [ ] Try/catch of `GoError` works and `errors.Is`/`As` reachable through `unwrap()`
- [ ] Import registry test: two packages named `rand` get distinct aliases; no unused import
- [ ] `cd rt && go test ./...` passes
- [ ] `./gradlew goldenTest` passes
- [ ] Definition of Done (CLAUDE.md) satisfied: goldens green, `gofmt -l` empty, `go vet` ok, readable Go, `//line` mappings, `docs/dialect.md` updated if user-visible

## Notes
- Pitfalls: multiple results with variadic args; method value vs call; pointer vs value receivers decide whether `x.M()` needs `&x` (addressable only); struct copy on assignment vs Go value semantics; nil-able results (Q7); generic Go funcs need type args inference or explicit `[T]`; evaluation order of temporaries.
- Keep generated names readable: Kotlin locals preserved, temporaries `_t`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
