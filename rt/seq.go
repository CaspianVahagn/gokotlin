package rt

import (
	"fmt"
	"iter"
	"slices"
)

// The lazy operators of Kotlin's Sequence<T> (P-06, ADR-0023). A Sequence<T> is Go's iter.Seq[T]: a function that is handed `yield` and calls it
// for each element until it returns false. Each operator below returns such a function and runs nothing; the elements are pulled through the
// whole chain one at a time by whoever ranges over the result, so side effects of the lambdas interleave as they do in Kotlin and `Take` stops the
// source after the element it needs (it never asks for one more). Operators whose result depends on what an element is (`distinct`, `mapNotNull`) are
// not here: the stdlib writes them in Kotlin (stdlib/src/kotlin/sequences/Sequences.kt).

// SeqEmpty is `emptySequence<T>()`.
func SeqEmpty[T any]() iter.Seq[T] { return func(yield func(T) bool) {} }

// SeqOfBlock is `sequence(block)` where the block is a value and not a lambda written at the call (P-505). The Go function of such a block is the one of a helper
// of `SequenceScope`: it returns false when the consumer has stopped, which nobody needs to know here.
func SeqOfBlock[T any](block func(yield func(T) bool) bool) iter.Seq[T] {
	return func(yield func(T) bool) { block(yield) }
}

// SeqOfIterable is `Iterable<T>.asSequence()` of an Iterable value (a class of the program that implements iterator()).
func SeqOfIterable[T any](xs Iterable[T]) iter.Seq[T] {
	return func(yield func(T) bool) {
		for it := xs.Iterator(); it.HasNext(); {
			if !yield(it.Next()) {
				return
			}
		}
	}
}

// SeqOfMap is `Map<K, V>.asSequence()`: the entries, in Go's map order. A walk gives at most as many as the map had when it began, so that one that
// adds to its own map ends (Kotlin throws ConcurrentModificationException there).
func SeqOfMap[K comparable, V any](m map[K]V) iter.Seq[Entry[K, V]] {
	return func(yield func(Entry[K, V]) bool) {
		left := len(m)
		for k, v := range m {
			if left == 0 || !yield(Entry[K, V]{Key: k, Value: v}) {
				return
			}
			left--
		}
	}
}

// SeqOfSet is `Set<T>.asSequence()`: the elements, in Go's map order, at most as many as the set had when the walk began (as SeqOfMap).
func SeqOfSet[T comparable](m map[T]struct{}) iter.Seq[T] {
	return func(yield func(T) bool) {
		left := len(m)
		for k := range m {
			if left == 0 || !yield(k) {
				return
			}
			left--
		}
	}
}

// SeqRange is `(from..to).asSequence()` and SeqRangeUntil `(from until to).asSequence()`.
func SeqRange[T ~int | ~int64](from, to T) iter.Seq[T] {
	return func(yield func(T) bool) {
		for i := from; i <= to; i++ {
			if !yield(i) {
				return
			}
			if i == to { // no wrap past the largest value
				return
			}
		}
	}
}

// SeqRangeUntil is `(from until to).asSequence()`.
func SeqRangeUntil[T ~int | ~int64](from, to T) iter.Seq[T] {
	return func(yield func(T) bool) {
		for i := from; i < to; i++ {
			if !yield(i) {
				return
			}
		}
	}
}

// SeqMap is `map`.
func SeqMap[T, R any](s iter.Seq[T], f func(T) R) iter.Seq[R] {
	return func(yield func(R) bool) {
		for x := range s {
			if !yield(f(x)) {
				return
			}
		}
	}
}

// SeqMapIndexed is `mapIndexed`.
func SeqMapIndexed[T, R any](s iter.Seq[T], f func(int, T) R) iter.Seq[R] {
	return func(yield func(R) bool) {
		i := 0
		for x := range s {
			if !yield(f(i, x)) {
				return
			}
			i++
		}
	}
}

// SeqFilter is `filter`.
func SeqFilter[T any](s iter.Seq[T], pred func(T) bool) iter.Seq[T] {
	return func(yield func(T) bool) {
		for x := range s {
			if pred(x) && !yield(x) {
				return
			}
		}
	}
}

// SeqFilterNot is `filterNot`.
func SeqFilterNot[T any](s iter.Seq[T], pred func(T) bool) iter.Seq[T] {
	return func(yield func(T) bool) {
		for x := range s {
			if !pred(x) && !yield(x) {
				return
			}
		}
	}
}

// SeqOnEach is `onEach`: the action runs for each element as it passes, before the element goes on.
func SeqOnEach[T any](s iter.Seq[T], action func(T)) iter.Seq[T] {
	return func(yield func(T) bool) {
		for x := range s {
			action(x)
			if !yield(x) {
				return
			}
		}
	}
}

func requireCount(n int) {
	if n < 0 {
		msg := fmt.Sprintf("Requested element count %d is less than zero.", n)
		panic(NewIllegalArgumentException(&msg, nil))
	}
}

// SeqTake is `take(n)`: after the n-th element the source is not asked again. A negative n throws IllegalArgumentException, now and not on iteration.
func SeqTake[T any](s iter.Seq[T], n int) iter.Seq[T] {
	requireCount(n)
	return func(yield func(T) bool) {
		if n == 0 {
			return
		}
		count := 0
		for x := range s {
			if !yield(x) {
				return
			}
			count++
			if count == n {
				return
			}
		}
	}
}

// SeqDrop is `drop(n)`.
func SeqDrop[T any](s iter.Seq[T], n int) iter.Seq[T] {
	requireCount(n)
	return func(yield func(T) bool) {
		count := 0
		for x := range s {
			if count < n {
				count++
				continue
			}
			if !yield(x) {
				return
			}
		}
	}
}

// SeqTakeWhile is `takeWhile`: the first element that fails the predicate ends the sequence (and is not passed on).
func SeqTakeWhile[T any](s iter.Seq[T], pred func(T) bool) iter.Seq[T] {
	return func(yield func(T) bool) {
		for x := range s {
			if !pred(x) || !yield(x) {
				return
			}
		}
	}
}

// SeqDropWhile is `dropWhile`.
func SeqDropWhile[T any](s iter.Seq[T], pred func(T) bool) iter.Seq[T] {
	return func(yield func(T) bool) {
		dropping := true
		for x := range s {
			if dropping && pred(x) {
				continue
			}
			dropping = false
			if !yield(x) {
				return
			}
		}
	}
}

// SeqFlatMap is `flatMap` with a Sequence result.
func SeqFlatMap[T, R any](s iter.Seq[T], f func(T) iter.Seq[R]) iter.Seq[R] {
	return func(yield func(R) bool) {
		for x := range s {
			for y := range f(x) {
				if !yield(y) {
					return
				}
			}
		}
	}
}

// SeqFlatten is `flatten` of a Sequence of Sequences.
func SeqFlatten[T any](s iter.Seq[iter.Seq[T]]) iter.Seq[T] {
	return func(yield func(T) bool) {
		for inner := range s {
			for y := range inner {
				if !yield(y) {
					return
				}
			}
		}
	}
}

// SeqZip is `zip`: pairs until either sequence ends. The first is asked for its element before the second, as Kotlin does.
func SeqZip[T, R any](a iter.Seq[T], b iter.Seq[R]) iter.Seq[*Pair[T, R]] {
	return SeqZipWith(a, b, func(x T, y R) *Pair[T, R] { return &Pair[T, R]{First: x, Second: y} })
}

// SeqZipWith is `zip(other) { a, b -> ... }`.
func SeqZipWith[T, R, V any](a iter.Seq[T], b iter.Seq[R], f func(T, R) V) iter.Seq[V] {
	return func(yield func(V) bool) {
		next, stop := iter.Pull(b)
		defer stop()
		for x := range a {
			y, ok := next()
			if !ok || !yield(f(x, y)) {
				return
			}
		}
	}
}

// SeqChunked is `chunked(size)`: lists of `size` elements, the last one possibly shorter. A size below 1 throws IllegalArgumentException, now.
func SeqChunked[T any](s iter.Seq[T], size int) iter.Seq[[]T] {
	if size < 1 {
		msg := fmt.Sprintf("size %d must be greater than zero.", size)
		panic(NewIllegalArgumentException(&msg, nil))
	}
	return func(yield func([]T) bool) {
		chunk := make([]T, 0, size)
		for x := range s {
			chunk = append(chunk, x)
			if len(chunk) == size {
				if !yield(chunk) {
					return
				}
				chunk = make([]T, 0, size)
			}
		}
		if len(chunk) > 0 {
			yield(chunk)
		}
	}
}

// SeqWithIndex is `withIndex()`: each element with its index as a Kotlin IndexedValue. Every iteration counts from 0 again.
func SeqWithIndex[T any](s iter.Seq[T]) iter.Seq[IndexedValue[T]] {
	return func(yield func(IndexedValue[T]) bool) {
		i := 0
		for x := range s {
			if !yield(IndexedValue[T]{Index: i, Value: x}) {
				return
			}
			i++
		}
	}
}

// SeqIndexed is `withIndex()` as a Go iter.Seq2 of index and element: only a `for ((i, x) in seq.withIndex())` loop ranges over it.
func SeqIndexed[T any](s iter.Seq[T]) iter.Seq2[int, T] {
	return func(yield func(int, T) bool) {
		i := 0
		for x := range s {
			if !yield(i, x) {
				return
			}
			i++
		}
	}
}

// SeqToList is `toList()`: a new list (never nil, so an empty sequence is an empty list and not a null one, ADR-0019).
func SeqToList[T any](s iter.Seq[T]) []T {
	out := []T{}
	for x := range s {
		out = append(out, x)
	}
	return out
}

// SeqSortedBy is `sortedBy(selector)`: the source is collected and sorted (stable) when the sorted sequence is iterated, as Kotlin does. The order of
// the keys is Kotlin's (Compare); the selector is called for each comparison.
func SeqSortedBy[T, K any](s iter.Seq[T], selector func(T) K) iter.Seq[T] {
	return func(yield func(T) bool) {
		out := SeqToList(s)
		slices.SortStableFunc(out, func(a, b T) int { return Compare(selector(a), selector(b)) })
		for _, x := range out {
			if !yield(x) {
				return
			}
		}
	}
}

// Seq2ToPairs is a Go `iter.Seq2[K, V]` (`slices.All`, `maps.All`) as the Kotlin `Sequence<Pair<K, V>>` (P-80). Nothing runs until the result is ranged over; the early end
// (`yield` returns false) and a panic of the Go iterator pass through unchanged, no goroutine is involved (unlike iter.Pull). A nil iterator stays nil.
func Seq2ToPairs[K, V any](seq iter.Seq2[K, V]) iter.Seq[*Pair[K, V]] {
	if seq == nil {
		return nil
	}
	return func(yield func(*Pair[K, V]) bool) {
		seq(func(k K, v V) bool { return yield(&Pair[K, V]{First: k, Second: v}) })
	}
}

// PairsToSeq2 is a Kotlin `Sequence<Pair<K, V>>` as the Go `iter.Seq2[K, V]` that a Go function takes (`maps.Collect`, `slices.Collect` of a Seq2 user), the inverse of Seq2ToPairs (P-80).
func PairsToSeq2[K, V any](seq iter.Seq[*Pair[K, V]]) iter.Seq2[K, V] {
	if seq == nil {
		return nil
	}
	return func(yield func(K, V) bool) {
		seq(func(p *Pair[K, V]) bool { return yield(p.First, p.Second) })
	}
}

// SeqPtrs is a Go `iter.Seq[T]` of structs by value (`maps.Keys` of a struct key, a method that yields `time.Time`) as the Kotlin `Sequence<T>`, which holds a struct as a pointer
// (`iter.Seq[*T]`, P-131). Nothing runs until the result is ranged over; a nil iterator stays nil.
func SeqPtrs[T any](seq iter.Seq[T]) iter.Seq[*T] {
	if seq == nil {
		return nil
	}
	return func(yield func(*T) bool) {
		seq(func(v T) bool { return yield(&v) })
	}
}

// SeqDerefs is a Kotlin `Sequence<T>` of struct pointers as the Go `iter.Seq[T]` of values that a Go function takes, the inverse of SeqPtrs (P-131). A nil element is the zero value.
func SeqDerefs[T any](seq iter.Seq[*T]) iter.Seq[T] {
	if seq == nil {
		return nil
	}
	return func(yield func(T) bool) {
		seq(func(p *T) bool {
			var v T
			if p != nil {
				v = *p
			}
			return yield(v)
		})
	}
}

// SeqInt8s is a Go `iter.Seq[[]byte]` as the Kotlin `Sequence<List<Byte>>` (`iter.Seq[[]int8]`), a copy of each element (P-131).
func SeqInt8s(seq iter.Seq[[]byte]) iter.Seq[[]int8] {
	if seq == nil {
		return nil
	}
	return func(yield func([]int8) bool) {
		seq(func(b []byte) bool { return yield(Int8s(b)) })
	}
}

// SeqBytes is the Kotlin `Sequence<List<Byte>>` as the Go `iter.Seq[[]byte]` that a Go function takes, the inverse of SeqInt8s (P-131).
func SeqBytes(seq iter.Seq[[]int8]) iter.Seq[[]byte] {
	if seq == nil {
		return nil
	}
	return func(yield func([]byte) bool) {
		seq(func(b []int8) bool { return yield(Bytes(b)) })
	}
}

// SeqPlus is `seq + element`.
func SeqPlus[T any](s iter.Seq[T], x T) iter.Seq[T] {
	return func(yield func(T) bool) {
		for y := range s {
			if !yield(y) {
				return
			}
		}
		yield(x)
	}
}

// SeqNever is s, a sequence of Kotlin's Nothing, as one of T: it walks s, which never gives an element (P-885).
func SeqNever[T, N any](s iter.Seq[N]) iter.Seq[T] {
	return func(func(T) bool) {
		for range s {
		}
	}
}

// SeqConcat is `seq + elements`: the elements of s, then those of t.
func SeqConcat[T any](s, t iter.Seq[T]) iter.Seq[T] {
	return func(yield func(T) bool) {
		for x := range s {
			if !yield(x) {
				return
			}
		}
		for x := range t {
			if !yield(x) {
				return
			}
		}
	}
}

// SeqFlatMapSlice is `flatMap` with a lambda that gives a list.
func SeqFlatMapSlice[T, R any](s iter.Seq[T], f func(T) []R) iter.Seq[R] {
	return func(yield func(R) bool) {
		for x := range s {
			for _, y := range f(x) {
				if !yield(y) {
					return
				}
			}
		}
	}
}

// SeqFlatMapSet is `flatMap` with a lambda that gives a set.
func SeqFlatMapSet[T any, R comparable](s iter.Seq[T], f func(T) map[R]struct{}) iter.Seq[R] {
	return func(yield func(R) bool) {
		for x := range s {
			for y := range f(x) {
				if !yield(y) {
					return
				}
			}
		}
	}
}

// SeqFlatMapIterable is `flatMap` with a lambda that gives an Iterable.
func SeqFlatMapIterable[T, R any](s iter.Seq[T], f func(T) Iterable[R]) iter.Seq[R] {
	return func(yield func(R) bool) {
		for x := range s {
			for it := f(x).Iterator(); it.HasNext(); {
				if !yield(it.Next()) {
					return
				}
			}
		}
	}
}

// SeqWindowed is `windowed(size, step, partialWindows)`: each window is a new list, and a step past the size skips the elements in between.
func SeqWindowed[T any](s iter.Seq[T], size, step int, partial bool) iter.Seq[[]T] {
	CheckWindowSizeStep(size, step)
	return func(yield func([]T) bool) {
		window := []T{}
		skip := 0
		for x := range s {
			if skip > 0 {
				skip--
				continue
			}
			window = append(window, x)
			if len(window) < size {
				continue
			}
			if !yield(slices.Clone(window)) {
				return
			}
			if step >= size {
				skip = step - size
				window = window[:0]
			} else {
				window = append(window[:0], window[step:]...)
			}
		}
		for partial && len(window) > 0 {
			if !yield(slices.Clone(window)) {
				return
			}
			window = window[min(step, len(window)):]
		}
	}
}

// SeqZipWithNext is `zipWithNext { a, b -> }`: f of each two neighbours.
func SeqZipWithNext[T, R any](s iter.Seq[T], f func(T, T) R) iter.Seq[R] {
	return func(yield func(R) bool) {
		var previous T
		first := true
		for x := range s {
			if !first && !yield(f(previous, x)) {
				return
			}
			previous, first = x, false
		}
	}
}

// SeqRunningFold is `runningFold` and `scan`: initial, then each accumulator.
func SeqRunningFold[T, R any](s iter.Seq[T], initial R, f func(R, T) R) iter.Seq[R] {
	return func(yield func(R) bool) {
		acc := initial
		if !yield(acc) {
			return
		}
		for x := range s {
			acc = f(acc, x)
			if !yield(acc) {
				return
			}
		}
	}
}

// SeqRunningReduce is `runningReduce`: the first element, then each accumulator.
func SeqRunningReduce[T any](s iter.Seq[T], f func(T, T) T) iter.Seq[T] {
	return func(yield func(T) bool) {
		var acc T
		first := true
		for x := range s {
			if first {
				acc, first = x, false
			} else {
				acc = f(acc, x)
			}
			if !yield(acc) {
				return
			}
		}
	}
}
