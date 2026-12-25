# 0023 · Sequences: `Sequence<T>` is Go's `iter.Seq[T]`

## Status

Accepted

## Date

2026-12-03

## Context

Sequences (S2.8, T17) were out of the 0.1.0 POC. P-06 brings them in. Kotlin's `Sequence<T>` is a lazy pipeline: each operator wraps its source, nothing runs until a terminal operation (or a `for` loop) pulls, and the elements travel through the whole chain one at a time, so side effects interleave (`onEach { println(it) }`) and an infinite source (`generateSequence`) ends with `take`. Go 1.23 added exactly this shape to the language: `iter.Seq[T]` is `func(yield func(T) bool)`, and `for x := range seq` calls it with a `yield` that is the loop body.

## Decision

1. **Representation.** `kotlin.sequences.Sequence<T>` is `iter.Seq[T]` (`TypeMapper.sequenceType`; the file imports `iter`). `nil` is a null sequence (`Sequence<T>?`). A sequence is a function value: cheap to copy, and a Go function that takes or returns an `iter.Seq` is called without conversion.
2. **`for (x in seq)` is `for x := range seq`**, `for ((i, x) in seq.withIndex())` is `for i, x := range rt.SeqIndexed(seq)` (an `iter.Seq2`; there is no `IndexedValue` object, as for a list). A `break` ends the Go iteration, which makes `yield` return false and stops the source.
3. **Where the operators live: two forms, chosen by what an operator must know about an element.**
   - *Generic functions of `rt/seq.go`* when the element is opaque to the operator: `map`, `mapIndexed`, `filter`, `filterNot`, `onEach`, `take`, `drop`, `takeWhile`, `dropWhile`, `flatMap`, `flatten`, `zip`, `chunked`, `sortedBy`, `toList`, the sources `asSequence` of a set, map, `Iterable` and range, `emptySequence`. The generated Go is a call that reads like the Kotlin: `rt.SeqTake(rt.SeqMap(numbers, func(it int) int { ... }), 3)`. They are tested in Go (`rt/seq_test.go`, including the interleaving and that `Take` does not pull one element too many).
   - *Inline Kotlin over one primitive, `seq { yield -> ... }`* (`gokotlin.internal.seq`, an identity intrinsic whose lambda is the Go function literal of the sequence) when Kotlin semantics of the element matter: `distinct` (equality, a `mutableSetOf` with its key rules, Q11), `mapNotNull` / `filterNotNull` and `generateSequence` (`T?` is a `*int` for `Int` and the pointer itself for a class, which a generic Go helper cannot tell apart), `sorted` / `sortedDescending`, `asSequence` of a `MutableList` (a pointer to the slice, the sequence must read the list when it is iterated, not when it is made). The result is a Go function literal with a plain loop inside, like the collection operators of S2-04.
   - *Terminal operations* are inline Kotlin loops (`for (element in this)` over the sequence), like those of `List` (S2-05): the nullable forms (`firstOrNull`, `find`, `elementAtOrNull`) and early exits (`first`, `any`, `all`, `none`, `contains`, `elementAt`) are the same loops with `return`, so the source is not read further than needed.
4. **Laziness is Kotlin's.** Building a chain runs nothing; each terminal operation iterates the chain again (a side effect in `map` runs again); `take(n)` returns after the n-th element without asking the source for another (`take(0)` never touches it); `zip` asks the first sequence before the second; `sorted()` collects its source when the sorted sequence is iterated; `generateSequence { }` is consumed once (`IllegalStateException` on the second iteration, as Kotlin's `constrainOnce`). Golden cases `sequences_lazy`, `sequences_basic`, `sequences_terminal`.
5. **Sources.** `sequenceOf` (`slices.Values([]T{...})`), `emptySequence`, `generateSequence` (three forms), `asSequence()` of `List`, `MutableList`, `Array`, `Set`, `Map` (its `Map.Entry` values, usable in a lambda), `Iterable` (a class of the program) and `(a..b).asSequence()` / `(a until b).asSequence()` of `Int` and `Long` (the backend reads the range expression: a range is no value, `rt.SeqRange(a, b)`). The order of a set or a map is Go's map order (D14).
6. **Not provided (a diagnostic, never wrong Go).** The builders `sequence { yield(x) }` and `iterator { }` need suspend lambdas; their frontend declarations are `@Deprecated(level = ERROR)` with the reason, so the program fails at the call with `.kt:line:col` (Q214; they come with coroutines, P-02). A `Sequence` cannot be implemented by a class of the program (`object : Sequence<T>` is a frontend error: the type has a private constructor), `seq.iterator()` called by hand has no Go form, and `Sequence<Int>` is not a `Sequence<Any>` (a function type does not widen; list widening copies, a function cannot).

## Consequences

- `IMPORT_QUALIFIERS` gains `iter` (a local variable of that name is renamed). `ForLoopsLowering` has a branch for a `Sequence` source and one for `withIndex()` of a sequence. `IrToGo` reads `asSequence()` of a range.
- Docs: `docs/dialect.md` ("Sequences"); `docs/spec/00-decisions.md` T17 is "in scope since P-06".
- Known limits (Q214): `max()` / `min()` / `last()` / `reduce` read the whole sequence into a list; `max()` of an empty sequence says "Collection is empty."; no `windowed`, `plus`, `groupBy`, `associate`, `ifEmpty`, `asIterable`, `flatMap` with an `Iterable` result, `Sequence.iterator()`, `withIndex()` as a value; `distinct()` of class-typed elements needs the Q11 key rules.

## Alternatives rejected

- **A class `Sequence<T>` with `Iterator` objects (the Kotlin way).** One allocation and two interface calls per element per stage, and the generated Go would not read like Go. `iter.Seq` is the language's own protocol.
- **Everything in `rt`.** `distinct`, `mapNotNull` and `generateSequence` would need Go helpers that know how `T?` and equality are represented for each `T`.
- **Everything inline.** Each `map` or `filter` would become a func literal with a loop at every use; the one-line `rt.SeqMap` is clearer and has one tested implementation.
- **`iter.Pull` for `iterator()`.** It needs a `stop` call to release its coroutine, which a Kotlin `Iterator` has no place for.

## Amendments (owner decision 2026-12-25)

Research: `docs/research/2026-12-stdlib-audit/adr-sequences.md` A1, A3-A6. The text above is the decision of 2026-12-03; where it differs, this section holds.

- **`sequence { }` (point 6; P-505).** The reason "needs suspend lambdas" is out of date. `sequence { }` is the Go function literal of the sequence: `yield(v)` is `if !yield(v) { return }`, `yieldAll(xs)` a range loop with the same exit. No goroutine and no `ctx` are involved. A `catch` in the block never sees an exception of the consumer. A `yield` in a `finally` is a diagnostic. Helper functions on `SequenceScope`: ADR-0029, amendments.
- **`finally` on an early stop (point 4; P-505).** When the consumer stops early or throws, the `finally` blocks around the `yield` run, the rest of the block does not. This is Go's rule and that of our `Flow`; the JVM skips them, and Kotlin promises neither. A documented difference.
- **Implementation notes (P-505).** `SequenceScopeLowering` runs right after the full inliner, so a `yield` is in the function that it ends whatever inline function it was written in. A `catch` around a `yield` is served by one pair per block, `away` and `emit`, and a test at the start of the handler; the `catch` of the stdlib's `use` only passes its exception on and needs none. The panic with which `take` / `first` of a `Flow` stop their upstream keeps its identity through a `catch` that throws it on (`rt/flow.go`), which `use` in a sequence or a flow needs.
- **`iterator { }`, `seq.iterator()` and `asIterable()` stay refused**: they need `iter.Pull`, and nobody would call `stop`. The message names a way out (`for`, `zip`, `toList()`, a class with `hasNext` / `next`).
- **Widening (point 6; P-511).** A `Sequence` of narrower elements is adapted where it is given to a `Sequence` of a wider type: a new lazy sequence that converts each element as it passes. Elements that cannot be converted are reported, as for a `List`.
- **`withIndex()` as a value (point 2; P-496).** `for ((i, x) in seq.withIndex())` stays the `iter.Seq2` of `rt.SeqIndexed`. Everywhere else `withIndex()` is an `iter.Seq[rt.IndexedValue[T]]`; the `IndexedValue` object exists since P-129.
