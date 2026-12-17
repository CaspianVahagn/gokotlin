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
- [ ] golden `go_twin_pair_results` (a Kotlin `io.RuneReader` and an interface that extends it, a Kotlin caller that destructures, one that keeps the
  pair, a Go caller through the Go method) with an `.escape` pin `!Pair[int32,int]`; output unchanged.
- [ ] CHANGELOG (breaking: the exported twin's signature changes), `docs/dialect.md` "Kotlin twin", ADR-0055 follow-up line, Q868 closed.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Decision and reasons in Q868 (P-366): the twin is Kotlin's own method whose form only the stub decides, the same in every compilation, as P-349's rule
asks; the allocation per rune is the hot path of a Kotlin `io.RuneReader` (goktmark's text reader).
