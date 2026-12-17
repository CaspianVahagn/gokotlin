# P-375 · The Kotlin twin of a Go method with several values returns `*rt.Pair` (Q868)

| Field | Value |
|---|---|
| Stage / WP | post-POC (P-349 / P-345 follow-up, decided in P-366) |
| Depends on | P-349, P-345 |
| Route | major (backend: `PairResults.of` for stub roots, `GoInterfaces.wrapper`, twin declarations) |
| Spec | ADR-0055 §2 (phase 3, follow-ups), ADR-0030; `docs/open-questions.md` Q868 |

## Goal
`override fun readRune(): Pair<Char, Int>` of `io.RuneReader` has the twin `ReadRune_() (rune, int)`, the Go method `ReadRune() (rune, int, error)` returns
`rt.TryImpl2(r.ReadRune_)`, and a Kotlin call `val (c, n) = r.readRune()` is `c, n := r.ReadRune_()`: no `&rt.Pair` per call.

## Scope
- in: the twin of a member that implements a Go method with two or three values and an optional `error` (P-345); the twin declarations of a Kotlin
  interface that extends such a Go interface; `PairResults.of` for a root that is a Go stub with a twin; Kotlin calls of the twin (destructuring,
  `return`, as a value through `rt.MakePair`); `::readRune` adapters.
- out: Go methods without a twin (P-113, unchanged); `@Throws` (P-363 done).

## Current Go
```kotlin
class Runes(private val s: String) : RuneReader {
    private var i = 0
    override fun readRune(): Pair<Char, Int> { if (i >= s.length) throw IllegalStateException("eof"); return s[i++] to 1 }
}
fun main() { val (c, n) = Runes("ab").readRune(); println("$c $n") }
```
```go
func (r *Runes) ReadRune_() *rt.Pair[rune, int] {
	...
	return &rt.Pair[rune, int]{First: strutil.CharAt(_t1, _t2), Second: 1}
}

func (r *Runes) ReadRune() (rune, int, error) {
	return rt.TryImpl2(func() (rune, int) {
		_t1 := r.ReadRune_()
		return _t1.First, _t1.Second
	})
}

	_t1 := r.ReadRune_() // main
	c := _t1.First
	n := _t1.Second
```
(probed 2026-12-17 on the P-366 tree.) Wanted: `ReadRune_() (rune, int)`, `return rt.TryImpl2(r.ReadRune_)`, `c, n := r.ReadRune_()`.

## Acceptance criteria
- [x] golden `go_twin_pair_results` (a Kotlin `io.RuneReader` and an interface that extends it, a Kotlin caller that destructures, one that keeps the
  pair, a Go caller through the Go method) with an `.escape` pin `!Pair[int32,int]`; output unchanged.
- [x] CHANGELOG (breaking: the exported twin's signature changes), `docs/dialect.md` "Kotlin twin", ADR-0055 follow-up line, Q868 closed.
- [x] Definition of Done (CLAUDE.md) satisfied (docs site pages: listed for the sentinel, not edited here).

## Notes
Decision and reasons in Q868 (P-366): the twin is Kotlin's own method whose form only the stub decides, the same in every compilation, as P-349's rule
asks; the allocation per rune is the hot path of a Kotlin `io.RuneReader` (goktmark's text reader).

## Completion note (2026-12-17)

- Summary: `PairResults.rootShape` accepts a root that is a method of a Go interface with two or three values (`twinShape`: the stub's `results`, a
  non-null `Pair` / `Triple`, an optional `error`), so the Kotlin twin of every member that implements it has the Go results of the components
  (`ReadRune_() (rune, int)`), also in the Go interface of a Kotlin interface that extends the Go one (a fake override that declares the twin, or a
  re-declared abstract member). `PairResults.of` / `conflict` return nothing for the stub function itself (Go's call stays GoCalls') and for a P-113
  `directMulti` member (it is the Go method). `GoInterfaces.wrapper` passes the twin's results on: under P-373's `defer rt.CatchGo(&err)`,
  `_t1, _t2 := r.ReadRune_(); return _t1, _t2, nil` (each value through its conversion), without an `error` and a conversion `return m.self.Width_()`.
  Kotlin call sites reuse P-349 / P-366 unchanged (`c, n := r.ReadRune_()`, `return r.ReadRune_()`, `rt.MakePair(r.ReadRune_())`, the `::readRune`
  adapter); a value of P-345's twin call on a type parameter (`t.readRune()` with `T : Source`) is made into the pair (`IrToGo.call`).
- Deviations: (1) the ticket's Go method `return rt.TryImpl2(r.ReadRune_)` predates P-373; the form is P-373's named results plus `defer rt.CatchGo(&err)`
  with `_t1, _t2 := r.ReadRune_(); return _t1, _t2, nil` (ADR-0055 §2 follow-up). (2) The golden is split in two: a program that keeps a `Pair<Char, Int>`
  instantiates `rt.Pair[int32,int]`, so the `.escape` pin `!Pair[int32,int]` cannot hold in a golden that also keeps one. `go_twin_pair_results` (pinned,
  also `!Pair[int,bool]`) has the Kotlin `io.RuneReader`, a Kotlin interface that extends it (fake override and a re-declared member), an open class through
  `self` with a final override that calls `super`, destructuring callers, `return r.readRune()`, the twin as a statement, Go callers
  (`regexp.MatchReader`), the Go call through the Go interface, fmt.State's `Width() (int, bool)` without an `error` on an open class;
  `go_twin_pair_results_kept` has the uses that keep the pair (a kept `val`, a component read on the call, a nullable pair, a value on a type parameter,
  `r::readRune`, `s::readRune` through the interface, a twin whose `return` is inside a `try`). Both `.out` files were derived from Kotlin semantics by
  hand and checked against the run line by line (the program needs Go stubs, so it does not run on the JVM).
- Findings: Q884 (`val (_, _) = g.readRune()` through the Go interface leaves an unused `_t3 := rt.Must2(...)`, path not touched here), Q885 (the
  destructuring on a `T : Source` is the Go call, not the twin; performance only). Q868 closed (row moved to `docs/close_questions.md`).
- Changed goldens: `go_bridge_catch` (its `Digits.ReadRune_` and `ReadRune`, as intended). New: `go_twin_pair_results`, `go_twin_pair_results_kept`.
- Verification: `goldenTest -Pcase=go_twin_pair_results` / `go_twin_pair_results_kept` pass; every golden named `pair*`, `go_*`, `value_class*`,
  `*implement*`, `*iface*`, `inline_pair*` and the rest of the P-374 sweep (158 cases, one run) pass; `:compiler:backend:test` pass; `interopTest` 9/9 pass;
  goktmark (a /tmp copy, built with this tree's `gokt-jvm` and rt) builds, vets and passes its `gokt test` suite with `ReadRune_() (rune, int)`. Full gate by
  the sentinel.
