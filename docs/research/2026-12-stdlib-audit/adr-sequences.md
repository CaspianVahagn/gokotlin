# ADR research: sequences (P-505, sequence parts of P-496 and P-498)

2026-12-25, read-only research on the tree after 0.19.0-alpha. Nothing was compiled or run. Go sketches are text. "By reading" marks a conclusion from source that no run confirms.

## 1. Summary

- `sequence { yield(x) }` can be built **without a coroutine**, as a Go push function. The recorded reason ("needs suspend lambdas") is out of date since P-27, and the push form does not need them.
- It needs two amendments: ADR-0023 point 6 (the builder is refused) and ADR-0029 section 1 (every suspend function has a `ctx`; a `SequenceScope` one must not, and must return a `bool`).
- One behaviour needs an owner decision: does `finally` run when the consumer stops early? Go: yes. Kotlin: "may be left unexecuted".
- One trap must be closed whatever is decided: an exception of the **consumer** passes through the block in Go, so a `catch` around `yield` would catch it. Kotlin never does that.
- `iterator { }`, `seq.iterator()` and `asIterable()` need `iter.Pull` and nobody calls `stop`. The recorded reason still holds. Keep them refused, in a ticket of their own.
- `Sequence<Int>` as `Sequence<Any>`: the recorded reason ("a function cannot") does not hold. ADR-0021 already converts function values this way. Small amendment.
- A class of the program as a `Sequence`: keep refused. `Sequence { iterator }` covers the need and fits today's ADRs.
- The missing operators need no decision. `withIndex()` as a value needs one outdated sentence of ADR-0023 corrected.

## 2. Why it is missing today

| Gap | Recorded reason | Source | Still true? |
|---|---|---|---|
| `sequence { yield }` | needs suspend lambdas, comes with P-02 | ADR-0023 point 6; Q214 (1); `Sequences.kt:541-554` | **No, technically blocked then, not now.** P-06 was committed on 2026-12-03 10:14 (13addd4f), before coroutines landed the same day (P-27, P-02). Q214 was not taken up again: "post-POC (no ticket yet)" |
| `iterator { }` | the same | same | The recorded reason: no. The real obstacle is the next row |
| `seq.iterator()` by hand | `iter.Pull` needs a `stop` call "which a Kotlin `Iterator` has no place for" | ADR-0023 point 6 and "Alternatives rejected" | **Yes, blocked still.** The `iter` documentation: a client that does not read to the end must call `stop` |
| `asIterable()` | listed as not provided, no reason | ADR-0023 "Known limits"; Q214 (3) | No recorded reason. By reading it is the row above: `rt.Iterable` needs `Iterator()` (`rt/iterator.go`) |
| Class implementing `Sequence` | the type has a private constructor; only a Go `iter.Seq` stands behind it | ADR-0023 point 6; `Sequences.kt:18` | **Yes**, follows from the representation (decided on purpose) |
| `Sequence<Int>` as `Sequence<Any>` | "a function type does not widen; list widening copies, a function cannot" | ADR-0023 point 6; Q214 (2) | **No.** ADR-0021 (Q47) widens function values by an adapter closure; `WidenIterable` (P-208) and `SeqPtrs` (P-131) are lazy views of the same kind |
| `withIndex()` as a value | "there is no `IndexedValue` object, as for a list" | ADR-0023 point 2; `ForLoopsLowering.kt:353` | **No.** `rt.IndexedValue[T]` exists since P-129 (`rt/tuples.go:276`), fused chains use it (ADR-0044, G1) |
| `windowed`, `plus`, `groupBy`, `associate*`, `ifEmpty`, `flatMap` to an `Iterable`, `single`, `indexOf`, `maxBy` ... | only listed | Q214 (3) | No recorded reason: never got to it |
| `scan`, `zipWithNext`, `partition` | not listed by name | none | No recorded reason: never got to it |

**How suspend lambdas are represented (ADR-0029 section 1).** `suspend (A) -> R` is `func(ctx context.Context, a A) R`. There is no continuation: the goroutine blocks. So a suspend lambda alone cannot pause at a `yield` and hand control back. That takes a second goroutine or `iter.Pull`, or the push form, where `yield` **is** the call into the consumer. The project already does the latter for `flow { emit(x) }` (ADR-0029 section 9, P-33).

**The diagnostic is wrong today.** It says "suspend functions, which the dialect does not have yet (P-02, Q214)". The dialect has them. Correcting the text needs no decision.

## 3. What the ADRs demand of an implementation

| Rule | Source |
|---|---|
| `Sequence<T>` is `iter.Seq[T]`, no wrapper object; it crosses to Go libraries without conversion | ADR-0023 point 1; ADR-0025 (P-80) |
| Opaque element: generic function in `rt/seq.go`. Element semantics matter (`T?`, equality): inline Kotlin over `seq { yield -> }`. Terminal: inline loop | ADR-0023 point 3 |
| Building runs nothing; every terminal operation runs the chain again; no element more than needed | ADR-0023 point 4 |
| Where Go has a rule, Go wins and `dialect.md` names it; else Kotlin's contract. A deviation is a decision, never silent | ADR-0059 points 1 to 3 |
| `ctx` is the first parameter of every suspend function, method and function value | ADR-0029 section 1 |
| `try` is a func literal with `defer`; jumps leave it by a flag; a `return` out of `finally` is reported | ADR-0008 points 1, 2 and Consequences |
| Convert at the boundary, types stay concrete | ADR-0021 |
| The effect gate decides about fused loops; a call it does not know is a barrier | ADR-0044 points 2, 4 |

For ADR-0044 this means: lower `yield` after the full `InlinePhase` (`Phases.kt:97`). Fusion then sees `yield` as a call, so `xs.filter { }.forEach { yield(it) }` keeps Kotlin's order.

### The push form against Kotlin's contract

| Case | Kotlin | Push form | Result |
|---|---|---|---|
| Code behind a `yield` | runs when the next element is asked for, after the consumer's loop body | `yield` returns after the loop body, then the code runs | same |
| `take(n)`, `first()`, `break` | the rest never runs | `yield` returns false, the block returns at once. `SeqTake` ends after the n-th element | same, if **every** `yield` is followed by the exit |
| `finally`, early stop | "may be left unexecuted" (`sequence` documentation) | `defer` runs it | **differs**, A3 |
| Block throws | thrown out of the consumer's `hasNext()` / `next()` | the panic leaves the range loop | same for `for` and terminal operations |
| Consumer throws in its loop body | the block does not notice | the panic passes through the block: `finally` runs, a `catch` around `yield` **catches it**; if it swallows it, Go panics with "range function recovered a loop body panic and did not resume panicking" | **wrong unless handled**, A1 |
| `yield` in `forEach`, `repeat`, `let` | allowed (inline) | after the inliner it is an ordinary loop; the stdlib's own `return@seq` has this shape already | same |
| `yield` in a non-inline lambda | frontend error (suspend call outside a coroutine body) | never reaches the backend | same |
| `suspend fun SequenceScope<T>.x()` | allowed | must tell its caller to stop | needs A2 |
| Tree walk with `yieldAll(walk(child))` | one nested iterator per level | one nested range loop per level | same result; cost grows with depth in both |
| `yieldAll` of an infinite sequence | later code never runs | the inner range ends when `yield` is false, then the block returns | same |
| Iterate twice | the block runs again | the function is called again | same |
| Captured `var` | outside the block: shared by all iterations; inside: new each time | the Go closure does the same | same |
| `yield` inside `finally` | allowed | after a stop it calls `yield` again: Go panics | diagnostic, as for `return` in `finally` (ADR-0008) |
| `zip` | asks both by iterator | `SeqZipWith` pulls the second one with `defer stop()` | same, no leak |
| `iterator()` by hand | works | needs `iter.Pull` | A4 |

**Restricted suspension.** Kotlin marks `SequenceScope` with `@RestrictsSuspension`: a suspend function with that receiver may only call suspend members and extensions of the same receiver. So `delay()`, `goContext()` and channel operations are compile errors in the block. This is what makes the push form complete: the block never needs a `ctx`, and `yield` is its only suspension point. **Our stub lacks the annotation** (`Sequences.kt:544`; no `RestrictsSuspension` in `stdlib/src`), so `delay(1)` in a block would pass the frontend. The pinned compiler has the check (`FirSuspendCallChecker`, `ILLEGAL_RESTRICTED_SUSPENDING_FUNCTION_CALL`). The stdlib must declare the annotation and set it. A **consumer** in a suspend function may still call `delay` in its own loop body.

## 4. Fits today's ADRs (no owner decision)

| Part | Ticket | Form |
|---|---|---|
| `plus` (element, list, sequence), `zipWithNext`, `scan` / `runningFold`, `windowed(size, step, partial)`, `ifEmpty` | P-498 | generic functions in `rt/seq.go` |
| `flatMap { listOf(it) }` | P-498 | `rt.SeqFlatMapList(s, func(T) []R)`; a second overload chosen by the lambda's result type (Kotlin's own way) |
| `groupBy`, `associate*`, `partition`, `single`, `indexOf`, `maxBy`, sums of other number types | P-498 | inline terminal loops, map order as D14 |
| `minus`, `distinctBy` | P-498 | inline Kotlin over `seq { yield -> }` (equality) |
| `last`, `reduce`, `max`, `min` without a list in between | P-498, optional | inline loops, same results |
| `Sequence { iterator }` (a sequence from a function that makes an iterator) | new, small | inline over `seq { yield -> }`, as `SeqOfIterable`. ADR-0023 refuses the class, not this function |
| Correct diagnostic text of the two builders | any | text only |

Generated Go: `scan` is `rt.SeqScan(xs, 0, func(a int, x int) int { return a + x })`; `groupBy { it % 2 }` is `for it := range xs { key := it % 2; result[key] = append(result[key], it) }`.

## 5. ADR amendments to discuss

### A1 · `sequence { }` as a push function (ADR-0023 point 6)

- **Now:** "The builders `sequence { yield(x) }` and `iterator { }` need suspend lambdas; their frontend declarations are `@Deprecated(level = ERROR)`". Reason: no coroutines on that day.
- **Proposed:** "`sequence { }` is the Go function literal of the sequence. `yield(v)` is `if !yield(v) { return }`; `yieldAll(xs)` is a range loop with the same exit. No goroutine and no `ctx` are involved. A `catch` in the block never sees an exception of the consumer. A `yield` in a `finally` is a diagnostic."

```go
// sequence { yield(1); yieldAll(listOf(2, 3)) }
func(yield func(int) bool) {
	if !yield(1) {
		return
	}
	for _, x := range []int{2, 3} {
		if !yield(x) {
			return
		}
	}
}
```

- **Consumer exceptions.** Only where a `catch` encloses a `yield` or a helper call, the block wraps `yield` once and its handler passes on a panic that arrives while control is with the consumer:

```go
away := false
emit := func(v int) bool { away = true; ok := yield(v); away = !ok; return ok }
// handler: if r := recover(); r != nil { if away { panic(r) }; switch ... }
```

- A diagnostic for `catch` around `yield` instead would be simpler, but it also hits `use { }` (it has a `catch`, `stdlib/src/kotlin/Closeable.kt`) and `runCatching`.

| Alternative | Cost |
|---|---|
| Each block runs in `iter.Pull` | exact Kotlin semantics, but a coroutine switch per element where a call is enough, a `stop` problem, less readable Go |
| Goroutine and channel | as above and slower; leaks on early stop |
| Keep refusing | no work; people write `generateSequence` with state in `var`s |

- **Compatibility:** purely additive. The result is an ordinary `iter.Seq` for Go code.
- **Recommendation:** accept.
- **Owner's question:** May `sequence { }` be compiled as a plain Go push iterator, without a coroutine?

### A2 · Suspend functions on `SequenceScope` (ADR-0029 section 1)

- **Now:** "A `ctx` is the first parameter of every suspend function, method and function value."
- **Proposed addition:** "Exception: a suspend function or function type whose receiver is `SequenceScope<T>` has no `ctx`. `SequenceScope<T>` is Go's `yield`, `func(T) bool`. The function returns a `bool`, false when the consumer has stopped; the caller returns then. If it has a result of its own, that comes first: `(R, bool)`."
- The block's own lambda needs the exemption from `ctx` in any case: A1 implies at least that half.

```go
// suspend fun SequenceScope<Int>.walk(n: Node?) { if (n == null) return; walk(n.left); yield(n.value); walk(n.right) }
func SequenceScope_walk(yield func(int) bool, n *Node) bool {
	if n == nil {
		return true
	}
	if !SequenceScope_walk(yield, n.Left) || !yield(n.Value) { // may also be two ifs
		return false
	}
	return SequenceScope_walk(yield, n.Right)
}
```

This is the shape of `push` in the Go blog post on range functions (binary tree).

| Alternative | Cost |
|---|---|
| Helpers are refused unless `inline` | smallest change; no recursion with one `yield`. `yieldAll(walk(child))` with a function that returns a `Sequence` still works |
| Stop by an internal panic, as `take` of `Flow` (P-33) | signatures stay plain, but a `catch (e: Exception)` can swallow the stop (documented for `Flow`), and a panic for every early stop |

- **Recommendation:** accept with the `bool` result. If P-505 should stay small: `inline` helpers first, the `bool` form as a follow-up.
- **Owner's question:** Should helper functions on `SequenceScope` return a `bool` in Go, or should the first version allow only `inline` helpers?

### A3 · `finally` when the consumer stops early (ADR-0023 point 4, new sentence)

- **Now:** not decided; no block with a `finally` exists.
- **Kotlin:** the rest of the block does not run and "`finally` blocks may be left unexecuted". **Go:** `yield` returns false so that the iterator can clean up (package `iter`; range functions blog post).
- **Proposed:** "When the consumer stops early or throws, the `finally` blocks around the `yield` run (Go's rule). The rest of the block does not."

| Option | For | Against |
|---|---|---|
| **(a) Go's rule** | `File.use { yield(line) }` closes on `first()`; the same as our `Flow` (`dialect.md:2303`) and as Go iterators used through `Sequence`; plain `defer` | prints or side effects in `finally` differ from the JVM |
| (b) Kotlin's behaviour | same output as the JVM | resources leak; `if !away { ... }` in every deferred `finally`, code that surprises a Go reader |

- ADR-0059 point 1 supports (a): Go has a rule. Kotlin's text promises neither.
- **Recommendation:** (a), named in `dialect.md` as a difference.
- **Owner's question:** Should `finally` in a sequence block run when the consumer stops early, as in Go, although the JVM skips it?

### A4 · `iterator { }`, `seq.iterator()`, `asIterable()` (ADR-0023, "Alternatives rejected")

- **Now:** `iter.Pull` for `iterator()` is rejected because of `stop`. The reason holds: an iterator that is dropped half way keeps its coroutine and everything it references.
- **Who could call `stop`:** reading to the end releases it. A `for` over an iterator that the compiler sees could stop on `break`. A `next()` by hand has no place for it.

| Option | Cost |
|---|---|
| **(a) Keep refused** with a message that names a way out (`for`, `zip`, `toList()`, a class with `hasNext` / `next`, Go's `iter.pull` with `stop()`) | no hand-written merge of two sequences |
| (b) `rt.SeqIterator` over `iter.Pull`, `stop` by `runtime.AddCleanup` when the iterator is collected | Go does not promise when or whether a cleanup runs; it runs in another goroutine, and with A3 (a) so does the block's `finally`, where a panic ends the program |
| (c) As (b) without a cleanup, leak documented | a leak per abandoned iterator, for example `for (x in obj) { break }` over a class whose `iterator()` is `iterator { }` |
| (d) Collect into a list first | not lazy, never ends for an infinite sequence: silently wrong |

- Cost of pulling: Russ Cox's design post (2023, prototype, 2019 laptop) gives about 20 ns per switch and 40 ns per value. No number exists for our code (E3).
- **Recommendation:** (a) now, decide again with E3. Move `iterator { }` out of P-505.
- **Owner's question:** May P-505 ship without `iterator { }`, `seq.iterator()` and `asIterable()`?

### A5 · `Sequence<Int>` as `Sequence<Any>` (ADR-0023 point 6)

- **Now:** "a function type does not widen; list widening copies, a function cannot".
- **Proposed:** "A `Sequence` of narrower elements is adapted at the boundary (ADR-0021): a new lazy sequence that converts each element as it passes. Elements that cannot be converted are reported, as for a `List`."

```go
func(yield func(any) bool) {
	s(func(x int) bool { return yield(x) })
}
```

- With the conversion known at compile time (`convertGo`, as in `funcAdapter`, `IrToGo.kt`) no `rt.Widen` is needed, which uses reflection inside `rt`. The source must be evaluated once: P-508 is that bug for function values.
- **Cost:** one closure per conversion, one extra call per element; nothing for programs that do not widen.
- **Alternative:** keep the frontend-valid program a diagnostic; `.map { it as Any }` is the way out.
- **Recommendation:** accept, own small ticket, after P-508.
- **Owner's question:** May a `Sequence` be widened by a lazy adapter, like function values?

### A6 · `withIndex()` as a value (ADR-0023 point 2, correction)

- **Now:** "(an `iter.Seq2`; there is no `IndexedValue` object, as for a list)".
- **Proposed:** "`for ((i, x) in seq.withIndex())` stays the `iter.Seq2` of `rt.SeqIndexed`. Everywhere else `withIndex()` is an `iter.Seq[rt.IndexedValue[T]]`."
- By reading: the type says `iter.Seq[...]` but `rt.SeqIndexed` returns a `Seq2`, hence the Go that does not compile (P-496). `val s = seq.withIndex(); for ((i, x) in s)` should fail the same way; add it as a probe.
- **Alternative:** a diagnostic outside `for`. It avoids the change, but lists already have the value.
- **Recommendation:** accept; it follows P-129 and the owner's readable-Go rule keeps the `for` form.
- **Owner's question:** Is it fine to correct this sentence within P-496?

### No amendment proposed: a class as a `Sequence`

It would need a conversion at every use and would lose the object (`is`, `as`, `===`). Keep refused; the message should name `Sequence { iterator }` and an `Iterable` class with `asSequence()`.

## 6. Experiments for later

Sizes are given instead of hours; the running time of builds and tests is not known to me.

| # | What | What the result means | Size |
|---|---|---|---|
| E1 | Hand-written Go of the push form: `finally` and `catch` around `yield`, consumer break and panic, helper in a `try`, `yield` in a `catch`, each through `range`, `rt.SeqTake`, `rt.SeqZip` and `iter.Pull`; the same programs on the JVM | Equal apart from A3: A1 stands. Otherwise `catch` around `yield` becomes a diagnostic | one Go test file, about 200 lines, one Kotlin file |
| E2 | Tree of depth 20 and a degenerate list of 10,000 nodes: `yieldAll(walk(child))` against the `bool` helper of A2 | Large gap: do the `bool` form in the first version. Small gap: `inline` only is enough to start | one Go benchmark, about 60 lines |
| E3 | `iter.Pull` iterator with `AddCleanup`, 100,000 iterators dropped half way: time per value, goroutine count, memory, with and without a `finally` in the block, `-race` | Goroutines go back to the base: option (b) of A4 can be discussed. Otherwise (a) for good | one Go test file, about 100 lines |
| E4 | Add `@RestrictsSuspension` to the stub: does `delay(1)` in the block give the Kotlin error, does `Sequence { }` resolve beside the class with a private constructor | No: a backend diagnostic is needed; another name or shape for the function | two stdlib edits, two golden cases |

One detail for E1: by my knowledge of the JVM builder, an exception of a sequence passed to `yieldAll` goes to the consumer, not through the block's `catch`, once its first element was delivered. The push form always passes it through the `catch`. Confirm it, then document it or cover it with the `away` flag.

## 7. Docs pages

**`guide/sequences.mdx`**

| Section | Change |
|---|---|
| Intro, "An infinite source", "Laziness", "Terminal operations" | stay correct |
| New section "Writing a sequence with yield", after "An infinite source" | examples: Fibonacci with `yield` and `take`; a paged read with `yieldAll(page)`; a tree walk (form depends on A2); `use { }` with an early `first()` (A3) |
| "What is available" | add `sequence { }`, `Sequence { }`, the new operators; it also omits existing ones (`toMutableList`, `lastOrNull`, `elementAt`, `maxOrNull` ...) |
| "Differs": line on the builders | wrong after P-505. Replace: `finally` runs on an early stop; a `yield` in `finally` is an error; only `iterator { }` is not provided |
| "Differs": own class, `seq.iterator()` | stays; name the ways out |
| "Differs": `Sequence<Int>` to `Sequence<Any>` | remove with A5 |
| "Differs": `windowed`, `plus`, `groupBy`, `associate`, `asIterable` | after P-498 only `asIterable` is left |

**`decisions/sequences.mdx`**: "What it costs you" lines 1 to 3 (builders; class, iterator and widening; operators only on `List`) become wrong in the same steps. "Why" gets a paragraph on push against `iter.Pull`. The rejected alternative `iter.Pull` stays. Sources: Q214 closed or narrowed.

**Other places**

- `reference/not-supported.md:59`: remove `sequence { yield() }`, keep `iterator { }` and own classes.
- `reference/agents.mdx:334`: the row that sends `sequence { yield(x) }` to `generateSequence` / `flow`; line 187: add `sequence { }`.
- `docs/dialect.md:563-577`, above all 577 "Not provided"; the coroutine chapter needs the exception of A2, and so does `decisions/coroutines.mdx:40` ("one representation rule that covers functions, lambdas, methods").
- `docs/open-questions.md` Q214, ADR-0023, ADR-0029; golden `sequences_unsupported` (its first half becomes valid).

## 8. Corrections to the tickets

| Ticket | Correction |
|---|---|
| P-505 | Drop `iterator { }` and its probe (A4), as a separate ticket after E3 |
| P-505 | "a `yield` ... inside a non-inline lambda is a diagnostic": Kotlin's frontend already reports it. The diagnostic we must write is `yield` in `finally` |
| P-505 | Add to scope: `@RestrictsSuspension` in the stdlib; `catch` around `yield`; helpers on `SequenceScope` (A2); the missing `yieldAll(Iterator)` overload; a block passed as a value |
| P-505 | The dependency on P-497 is not needed for the core. `yieldAll` can have overloads for `List` and `Sequence`. Only sets, map views and ranges wait for P-497 |
| P-496 | Not marked as waiting for the owner, but its `withIndex()` part contradicts a sentence of ADR-0023 (A6). Ask first or split that part off |
| P-498 | `asIterable()` of a sequence depends on A4: take the probe out. The other sequence operators do not depend on P-497, except `plus` and `flatMap` with a general `Iterable`; they can be a separate, earlier ticket |
| P-498 | Not in the probes but in Q214 (3): `minus`, `ifEmpty`, `single`, `indexOf`, `maxBy` / `minBy`, `Float` sums |
| New | A5 (widening), after P-508. `Sequence { iterator }` with better messages for own classes |

Suggested order: P-496, sequence operators, E1 and E4, P-505, then A5. E3 whenever memory allows.
