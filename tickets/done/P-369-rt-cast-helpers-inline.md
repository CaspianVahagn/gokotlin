# P-369 · `rt.As` / `rt.Is` / `rt.AsOrNil` are not inlinable and take the uncached assertion path (goktmark profile)

| Field | Value |
|---|---|
| Stage / WP | post-POC (performance, from P-368) |
| Depends on | P-368 |
| Route | drone |
| Spec | `docs/research/2026-12-goktmark-cpu-profile.md` (cause 1) |

## Goal
`x as T`, `x is T` and `x as? T` on an interface or class value cost what Go's own `x.(T)` costs: an inlined, per-site cached type assertion.

## Scope
- in: `rt/cast.go` (`As`), `rt/iface.go` (`Is`, `AsOrNil`), `rt/bytes.go` (`assert`); the emitter for `as` / `is` / `as?` where the source type is an interface or class and the target is not a type parameter or `ByteArray`.
- out: smart casts after `is` (P-370); the `[]byte` / `[]int8` fallback for a type-parameter target (stays, off the fast path).

## Current Go
```go
func AsCast(n Node) *Text { return rt.As[*Text](n, "Text") }     // cost 306: "cannot inline rt.As[go.shape.*uint8]"
func AsOpt(n any) Node   { return rt.AsOrNil[Node](n) }          // cost 81 > 80
if rt.Is[*Text](last) && ... { }                                  // cost 81 > 80
```
`rt.As` / `Is` / `AsOrNil` are generic functions that call `assert[T](x)` (`x.(T)` with a `[]byte` fallback when it fails). They are never inlined (`-gcflags=-m=2`: `cost 306`, `81`, `81`), and a type assertion inside a generic body goes through the dictionary: `runtime.assertE2I2` -> `getitab` -> `itabTableType.find` (a hash lookup per call) instead of the per-site cache of `runtime.typeAssert`. A failed `is` also runs the extra `x.([]byte)` assertion.

## Wished Go
```go
func AsCast(n Node) *Text { t, ok := n.(*Text); if !ok { rt.CastFail(n, "Text") }; return t }   // or a one-line inlinable helper
func AsOpt(n any) Node   { v, _ := n.(Node); return v }
if _, ok := last.(*Text); ok && ... { }
```
Emit the comma-ok assertion at the site when the target is a concrete class or interface (the failure path is a call to a non-inlined `rt.CastFail(x, name)`), keep the generic helpers for type-parameter targets.

## Minimal Kotlin repro
```kotlin
interface Node { val next: Node? }
class Text(var v: Int) : Node { override val next: Node? = null }
fun asCast(n: Node): Text = n as Text
fun asOpt(n: Any): Node? = n as? Node
fun isText(n: Node?): Boolean = n is Text
```

## Expected gain
goktmark (`rt.As|Is|AsOrNil|assert` cum): 4.5 % of CPU on `_data.md`, 5.0 % on README `-gfm`; `runtime.getitab` + `typeAssert` another 2.5 % / 4.3 % of which most is these helpers (65 `rt.As`, 37 `rt.Is`, 18 `rt.AsOrNil` sites in goktmark). Upstream's own assertions keep about 1 %: expect 3 to 4 % of CPU.

## Acceptance criteria
- [ ] goldens: `as`, `as?`, `is` on interface, class, `Any`; the exception text of a failed `as` (ClassCastException) and of `null as T` unchanged.
- [ ] `go build -gcflags=-m=2`: no `cannot inline rt.As|Is|AsOrNil` for the emitted forms; goktmark `build/prof` `-bench` allocs unchanged, no `assertE2I2` in a `-cpuprofile`.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Experiment (scratch copy of goktmark's `gen/`, `rt.As[T](x, name)` replaced by `x.(T)` at its 54 non-test sites, together with P-370 / P-371 / P-373-style edits): `_data.md` mean -11 %, README -13 % (noisy machine, see the note). Measure this change alone on an idle machine.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-17
- Summary: `rt.As` / `Is` / `AsOrNil` are the plain Go assertion (cost 80 / 15 / 15) and inlined at their call sites (`-m=2` in golden `cast_inline`: `inlining call to rt.As[go.shape.*uint8]` x5, `Is`, `AsOrNil` x4 each). Type-parameter and `ByteArray` targets emit `AsView` / `IsView` / `AsOrNilView` (the P-235 `[]byte` fallback stays off the fast path). `val t = x as? T` of an `Any` or interface operand is `t, _ := x.(T)`. CCE / NPE texts unchanged (`casts_cce`). Deviation: the helper form is kept at expression sites instead of an emitted `x.(T)`, which Go cannot write as an expression; class targets are then a direct type-word compare, but an interface target still calls `runtime.assertE2I2` through the shape dictionary (Q880).
- Deviations from ticket/spec (+ ADR link): see Summary (Q880)
- Findings / open questions added to docs/open-questions.md: Q880
- Verification: `./gradlew goldenTest` 617 passed; `:compiler:backend:test`; `(cd rt && go vet ./... && go test -race ./...)` green. goktmark CPU / allocs measurements need an idle machine: open.
- Measurement (sentinel, 2026-12-17, idle machine, load 1.3-2.2, P-369..P-373 together; goktmark `scripts/bench.sh` defaults, order v0.11.0-alpha / tree / tree / v0.11.0-alpha, raw numbers in goktmark `results/p369/`): gokotlin ns/op `_data.md` 6935163 -> 6104195 (-12.0 %), README `-gfm` 4137621 -> 3596863 (-13.1 %); throughput vs goldmark 0.76 -> 0.87 and 0.75 -> 0.83; allocs/op unchanged (10828, 5903). gokt-realword (`scripts/bench.sh`, same order): articles 0.96 -> 0.95, article 1.03 -> 1.04, login 1.27 -> 1.32 rps vs Go, within noise. goktmark parity 2134/0 with the tree compiler. Not checked: absence of `assertE2I2` / `reflect` in a `-cpuprofile` (interface targets still call `assertE2I2`, Q880).
