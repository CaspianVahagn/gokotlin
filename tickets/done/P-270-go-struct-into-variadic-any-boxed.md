# P-270 · A Go struct value (`slog.Attr`) given to a Go `...any` is passed as a pointer: silently wrong output (DSL spec X2)

| Field | Value |
|---|---|
| Stage / WP | found by the stdlib DSL planning probes (2026-12-13), `docs/spec/08-stdlib-dsls.md` X2 |
| Depends on | — |
| Route | major |
| Spec | ADR-0009 (Go structs as Kotlin classes, `rt.Ptr`), P-221 / P-235 (values given to Go `...any` / `any`); docs/dialect.md (Go interop) |

> Verified 2026-12-13 on v0.7.0-alpha (sentinel repro): **silently wrong**, no diagnostic.

## Goal
A Go struct value (a bound Go struct type such as `slog.Attr`) passed to a Go `...any` or `any` parameter reaches Go as the struct value, as a Go programmer would write it.

## Repro
```kotlin
import go.log.slog.info
import go.log.slog.string
fun main() {
    info("hello", string("k", "v"))
    val a = string("k2", "v2")
    info("again", a)
}
```
Generated: `slog.Info("hello", rt.Ptr(slog.String("k", "v")))`, `a := rt.Ptr(slog.String("k2", "v2"))`. Output: `INFO hello !BADKEY="k=v"` (slog sees a `*slog.Attr`, not an `Attr`); `go vet` (printf/slog check) fails under `gokt test`.

## Scope
- in: why a Go struct result is boxed with `rt.Ptr` (a struct held as a Kotlin class reference?) and where it must be dereferenced or not boxed: a struct value given to `...any` / `any` / an `interface` parameter, held in a `val`, in a `List<Any>`; the same for other bound struct types (`time.Time`, `netip.Addr`) as a cross-check. Keep pointer semantics where Kotlin code relies on reference identity / mutation.
- out: the slog DSL itself (spec 08).

## Acceptance criteria
- [ ] golden `go_struct_value_to_any`: the repro (direct and via `val`), `fmt.Println(time.Unix(0,0).UTC())`-style struct into `...any`, a struct in a `List<Any>` passed on; `.out` shows the Go-native rendering (`k=v`, no `!BADKEY`), `go vet` clean
- [ ] no existing golden `.out` changes; `.go` changes listed in the completion note
- [ ] ADR-0009 amendment if the representation rule changes; docs/dialect.md
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-13
- Summary: The P-119 struct-value rule is extended to every Go `any`. A stub struct class whose methods all take the value (`sendsStructValue`: no `recv = "pointer"` member) is the struct value wherever its static type meets a Go `any` (`Any`, `Any?` or a named empty interface; not a type parameter). The places:
  - an element of a Go `...any` (the repro: `slog.Info("hello", slog.String("k", "v"))`, `slog.Info("again", *a)`)
  - a Kotlin `Any` parameter
  - `x as Any` / `as? Any` / the implicit cast
  - a `val` / assignment of type `Any`
  - an element stored in a collection of `Any` (`[]any{slog.String(..)}`, `xs.add`, `m[k] = `)
  - a `List<Attr>` as `List<Any>` and a spread `Array<Attr>` into `...any` (`rt.WidenStructList`)
  - a function adapter `() -> Attr` as `() -> Any`

  The forms are `*p` (written `f()` for `rt.Ptr(f())`) and `rt.StructValue[any](p)` for a nullable struct. The code is in `compiler/backend/.../IrToGo.kt`. The `exprAs` branch was the P-119 named-interface branch and now uses `structIntoAny`. The other changes:
  - `structToAnyGo`, used in `convertGo`
  - the P-203 type-parameter branch of the argument conversion
  - the `as Any` branch in `typeOperator`
  - `structElements`, which now takes any Go `any`
  - `derefStruct`, which writes `*rt.Ptr(v)` as `v`

  `rt.Equals` compares a struct value that Go cannot compare with `==` (`slog.Attr`) by `reflect.DeepEqual`. It answered `false` before, which would have made `attrs.contains(attrs[0] as Attr)` false now that the list holds values (`rt/equals.go`, cases in `rt/equals_test.go`).
- Deviations from ticket/spec (+ ADR link):
  - [ADR-0009](../../docs/adr/0009-go-binding-stubs.md) has a P-270 amendment. It drops the P-119 limit "a struct stored as `Any` first stays the pointer". `docs/dialect.md` has a new bullet after the P-119 one, and that bullet loses its "static type" sentence.
  - Structs with a pointer-receiver method stay pointers, unchanged from P-119. So `fmt.Println(time.Unix(0,0).UTC())` passes `rt.Ptr(...)`, which prints the Go text, because `String()` is in `*Time`'s method set (Q668).
  - No golden `.go` or `.out` changed: 141 cases were checked in one runner pass.
  - E2E `go_value_structs` `expected.out` will change in two lines: `other &{9}` becomes `Tick 9` (`val any: Any = nine`), and `[other key k1, other t]` becomes `[Key k1, other t]` (`listOf<Any>(key, "t")` into a `[]Msg`). That is the intended effect, but it was not run or edited here; it is for the sentinel.
- Findings / open questions added to docs/open-questions.md:
  - Q668: `time.Time` stays a pointer in an `any` because of its decode methods. slog's text handler writes `MarshalText` instead of `KindTime`.
  - Q669: a struct value in an `any` has contents equality, and `rt.HashCode` panics on it.
- Verification:
  - `goldenTest -Pcase=go_struct_value_to_any` (new) passes.
  - `goldenTest -Pcase=` passes for `bytearray_any_boundary`, `go_struct_embedding`, `go_generics_struct`, `go_implemented_by_struct`, `vararg_any_box` and `go_value_chain`.
  - One runner pass over a copy of 141 goldens passes with no `.go` diff: every golden that names a Go package, plus every golden whose Go uses `rt.Equals` / `ListContains` / `ListIndexOf` / `EqualsRef` / `HashMap` / `HashSet` / `rt.Entry` / `IndexedValue`.
  - `(cd rt && go vet ./... && go test ./...)` passes.
  - `scripts/launcher-sync.sh --out /tmp/...` matches the committed `gokt/` (no diff).
  - Not run (brief): e2eTest (`go_value_structs` expected to change as above, plus `go_callback_structs`, `go_generic_structs`, `go_time_channels`, `bubbletea_showcase`, `gin_sqlite`, `http_dsl`, `json`, `third_party` to check), full goldenTest, docs site.
