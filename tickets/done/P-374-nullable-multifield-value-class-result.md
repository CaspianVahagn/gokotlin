# P-374 · A nullable multi-field value class result is an `rt.Opt[T]` that is copied twice per use (goktmark profile)

| Field | Value |
|---|---|
| Stage / WP | post-POC (performance, from P-368; P-348 / P-349 follow-up) |
| Depends on | P-368, P-349 |
| Route | major |
| Spec | `docs/research/2026-12-goktmark-cpu-profile.md` (cause 6), ADR-0055 |

## Goal
A function that returns `V?` for a multi-field value class `V` does not cost more than upstream's zero-value `V` result: measure, then choose `(V, bool)` results, or keep `rt.Opt` where it is as cheap.

## Scope
- in: result of a function or interface method of type `V?` (`ParseContext.lastOpenedBlock(): Block?`), the use sites `b.IsNull()` / `b.Value().f` (each `Value()` is a copy of the 32-byte struct); P-349 did the same for `Pair` results.
- out: nullable fields and locals of `V?` (stay `rt.Opt`); `@Throws` results (P-363).

## Current Go
```kotlin
value class Block(val node: Node, val id: Int)
class Ctx { private val blocks = ArrayList<Block>()
    fun last(): Block? { val l = blocks.size; if (l != 0) return blocks[l - 1]; return null } }
fun useLast(r: Reg): Int { val b = r.last(); return if (b != null) b.id + b.node.hashCode() else 0 }
```
```go
func (c *Ctx) Last() rt.Opt[Block] {
	l := len(*c.blocks)
	if l != 0 { return rt.Some((*c.blocks)[l-1]) }
	return rt.None[Block]()
}
func UseLast(r Reg) int {
	b := r.Last()
	if !b.IsNull() { _t1 := b.Value().Id; _t2 := b.Value().Node ... }
```

## Wished Go
```go
func (c *Ctx) Last() (Block, bool) { ... return (*c.blocks)[l-1], true ... return Block{}, false }
b, ok := r.Last(); if ok { b.Id ... }
```

## Expected gain
goktmark: `ParseContext.lastOpenedBlock` flat 2.0 % of the `_data.md` CPU (0.22 s of 11.2 s; upstream's `LastOpenedBlock` does not reach the top 40), 0.9 % on README `-gfm`; its callers (`openBlocks`, `parseBlocks`) add the `IsNull` / `Value()` copies. Expect 1 to 1.5 % on `_data.md`, 0.5 % on README; uncertain: measure `(Block, bool)` by hand in a scratch copy before the change.

## Acceptance criteria
- [x] golden `value_class_nullable_result` (interface method, function, `?:`, `!!`, `?.` on the result), Go as wished.
- [x] goktmark `-bench` allocs/op unchanged, `LastOpenedBlock` below 0.5 % in a profile. (sentinel 2026-12-17: allocs 10828 / 5903 unchanged, `LastOpenedBlock` has no samples in the `_data.md` / README profiles)
- [x] Definition of Done (CLAUDE.md) satisfied (docs site pages: listed for the sentinel, not edited here).

## Notes
If the hand measurement shows no gain, close as won't fix in `CHANGELOG.md`.

## Completion note
- Date: 2026-12-17
- Measurement (first, as the ticket asks; scratch module `/tmp/p374-bench`, deleted afterwards): a copy of `rt.Opt`, goktmark's `Block` (two interfaces,
  32 bytes), `LastOpenedBlock()` behind an interface (not inlined) as `rt.Opt[Block]` and as `(Block, bool)`, and its two caller shapes (a null test plus two
  field reads, `UseOpt` / `UseOk`; `?.node`, `NodeOpt` / `NodeOk`). `go build -gcflags=-S` (real instructions, no PCDATA / FUNCDATA): callee 60 vs 19
  (248 vs 58 bytes, frame 88 vs 0 bytes: the Opt result goes through memory and is copied with 8-byte stores and 16-byte loads), `UseOpt` 53 vs `UseOk`
  40, `NodeOpt` 43 vs `NodeOk` 28. `go test -bench . -count=3`, run three times alternating (busy machine): `UseOpt` 19.6..20.3 ns/op vs `UseOk` 4.5..4.7,
  `NodeOpt` 18.7..19.5 vs `NodeOk` 2.85..2.96; 0 B/op, 0 allocs/op for all four. A clear gain, so implemented.
- Summary: `OptResults.of(f)` (new, next to `PairResults`): `TypeMapper.optReturn(f)` and neither `f` nor any root is an accessor, `operator`, `inline`,
  `suspend`, `@Throws`, external, a stub or an intrinsic. Such a function's Go results are `(X, bool)` (`signature`, `ClassCodegen.overriddenSignature`, the
  erased `BoxAny` interface). `return null` is `return X{}, false`, a non-null value `return v, true`, `return g()` of the same results passes them on, any
  other `X?` (also the result temporary of a `try` closure) `return o.Values()`; `returnInBranches` puts the `return` into the branches of an `if` / `when`.
  The value of a call is the Opt `rt.MakeOpt(f())` (new in rt, with `Opt.Values()`; a null Opt is always the zero Opt), so every existing use and `OptReads`
  rewrite applies; a call as a statement drops it (`f()`). A `val` (also the temporaries of `?.`, `?:`, `?.let`, a `when` subject) initialised by such a call
  joins P-244's comma-ok machinery (`splitLookupsOf`): `b, ok := f()`, a null test reads `ok`, a smart cast or a read the IR typed `X` reads `b`, and any other
  read is `rt.MakeOpt(b, ok)` there (`splitOptRead`), which `OptReads` reduces to `b` / `!ok` / `ok` where only the value or the test is used. Only the smart cast to `X` itself
  reads `b`: a widening of the `X?` (`val a: Any? = s`, `val z: Sized? = s` of an interface the class implements) reads `rt.MakeOpt(s, ok)` (`.Any()`,
  `rt.OptValue[Sized]`), and a read the IR typed as another non-null type keeps the Opt. A local read
  inside an object expression, or captured by one, keeps the Opt; a local with no read in the body keeps it too. A function value (`::f`, `obj::f`,
  `Reg::last`) is the adapter `rt.MakeOpt(f(p0)).Ptr()`.
- Deviations: the flag is `ok` (P-244's `freeName`, `ok_1` when taken) and the value of a temporary keeps its `_t<n>` name (`_t1, ok := r.Last()`); the ticket
  wished `b, ok := r.Last()`, which is what a named local gets. `var` locals stay `rt.Opt` (scope: "locals stay `rt.Opt`"; goktmark's `var lastBlock =
  pc.lastOpenedBlock()` is `lastBlock := rt.MakeOpt(pc.LastOpenedBlock())`, its callee is the new form). ADR-0055 §1 follow-up paragraph (no change of the decision).
- Findings / open questions added to docs/open-questions.md: none for P-374 (Q884, Q885 are P-375's).
- Changed goldens (all reviewed, stdout unchanged): `value_class_multi_field`, `value_class_multi_field_nullable` (`.escape`: the three `inlining call to
  rt.Some` pins of `find` / `ListFinder.find` / `pick` dropped, there is no call left; the `moved to heap` negatives stay), `value_class_multi_field_nullable_members`,
  `escape_pins_rt_helpers` (`.escape`: `rt.Some` / `rt.None` pins replaced by `inlining call to rt.MakeOpt`), `opt_bound_reference_receiver`. New:
  `value_class_nullable_result` (with `.escape`: `inlining call to rt.MakeOpt`, `!moved to heap: b`), `.out` derived from Kotlin semantics by hand and
  checked line by line against the run (multi-field value classes do not run on the JVM).
- goktmark criteria: Sentinel measurement 2026-12-17 (P-374, P-375, P-377, P-378 together, after merge; baloo running, otherwise idle): goktmark built with v0.12.0-alpha (A, 4f4c988c) and with the tree (B), `scripts/bench.sh` defaults, order A B B A, raw numbers in goktmark `results/throughput-p377-*`. Medians gokotlin ns/op `_data.md` 6331396 -> 6205924 (-2.0 %), README `-gfm` 3646730 -> 3685250 (+1.1 %, noise); goldmark/gokotlin ratio 0.82 -> 0.86 and 0.83 -> 0.82; allocs/op unchanged (10828, 5903). Parity 2140/0 with the tree build. `build/prof` cpu profile (1500x, tree rt): `LastOpenedBlock` (was 2.0 % / 0.9 % flat) has no samples left. Agent: correctness only, no timing runs. Correctness only: a /tmp copy of goktmark built with this tree's `gokt-jvm` and rt
  (`go build` / `go vet` with a `replace` of rt: goktmark pins a released rt, and `rt.MakeOpt` / `Opt.Values` are new) passes its `gokt test` suite;
  `LastOpenedBlock() (Block, bool)`, its callers `_t1, ok := pc.LastOpenedBlock()`.
- Verification: `goldenTest -Pcase=value_class_nullable_result` pass; the sweep of 158 cases (`pair*`, `go_*`, `value_class*`, `*opt*`, `nullable*`,
  `generics*`, `*lookup*`, `reified*`, `escape_pins_rt_helpers`, ...) pass; `:compiler:backend:test` pass; `(cd rt && gofmt -l . && go vet ./... && go test
  ./...)` clean (`TestMakeOptValues`); `interopTest` 9/9 pass. Full gate by the sentinel.
