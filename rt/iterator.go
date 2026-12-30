package rt

// Iterator is Kotlin's kotlin.collections.Iterator<T> (S3-19): the Go interface of the methods `HasNext()` and `Next()` that a class of the
// user's code implements (`next()` and `hasNext()` of the Kotlin class). A `for` loop over an iterator calls them.
type Iterator[T any] interface {
	HasNext() bool
	Next() T
}

// Iterable is Kotlin's kotlin.collections.Iterable<T> as a value (Q124, ADR-0021): the Go interface of the method `Iterator()`. A class of the user's
// code that implements Iterable<T> has the method; a list that is passed where an Iterable<T> is expected is wrapped in a SliceIterable, a MutableList
// in a PtrIterable (P-215). A `for` loop over an Iterable value calls Iterator(), HasNext() and Next().
type Iterable[T any] interface {
	Iterator() Iterator[T]
}

// SliceIterable is a list (or any slice view) as an Iterable value: the slice itself with the method Iterator(), so no copy and `println` of it prints
// the list.
type SliceIterable[T any] []T

// Iterator walks the elements in order; the slice is read when the element is asked for, so it is a view, not a snapshot.
func (s SliceIterable[T]) Iterator() Iterator[T] { return &sliceIterator[T]{xs: s} }

type sliceIterator[T any] struct {
	xs []T
	i  int
}

func (it *sliceIterator[T]) HasNext() bool { return it.i < len(it.xs) }

func (it *sliceIterator[T]) Next() T {
	if it.i >= len(it.xs) {
		panic(NewNoSuchElementException(nil, nil))
	}
	it.i++
	return it.xs[it.i-1]
}

// IterableOrNil is SliceIterable for a nullable list: nil stays null (an interface holding a nil slice would not be nil).
func IterableOrNil[T any](xs []T) Iterable[T] {
	if xs == nil {
		return nil
	}
	return SliceIterable[T](xs)
}

// PtrIterable is a MutableList (the box `*[]T` of its slice, ADR-0004) as an Iterable value (P-215): a view of the list, as Kotlin's Iterable is the
// list object itself. The slice is read through the box when it is asked for, so an element added to the list after the conversion is seen by an
// iterator made later; SliceIterable of `*p` would keep the slice header of that moment and miss an append. An iterator ends at the length the list
// had when it was made, so that a loop that appends to what it walks ends (Kotlin throws ConcurrentModificationException there). equals, hashCode
// and toString are those of the list (unOpt). A nil p (a null `MutableList?`) is nil.
func PtrIterable[T any](p *[]T) Iterable[T] {
	if p == nil {
		return nil
	}
	return &ptrIterable[T]{p: p}
}

type ptrIterable[T any] struct {
	p *[]T
}

func (v *ptrIterable[T]) Iterator() Iterator[T] { return &ptrIterator[T]{p: v.p, end: len(*v.p)} }

// String is the toString of the list, also for fmt.
func (v *ptrIterable[T]) String() string { return ToString(v.p) }

func (v *ptrIterable[T]) viewSource() any { return v.p }

type ptrIterator[T any] struct {
	p      *[]T
	i, end int
}

func (it *ptrIterator[T]) HasNext() bool { return it.i < it.end && it.i < len(*it.p) }

func (it *ptrIterator[T]) Next() T {
	if !it.HasNext() {
		panic(NewNoSuchElementException(nil, nil))
	}
	it.i++
	return (*it.p)[it.i-1]
}

// SetIterable is a Set, a Go map, as an Iterable value (P-497, ADR-0021): a view of the set, whose equals, hashCode and toString are those of the set
// (unOpt). Every Iterator() copies the elements once, as a Go map can only be walked by a range loop; their order is that of a Go map, another one each
// time. A nil s (a null `Set?`) is nil.
func SetIterable[T comparable](s map[T]struct{}) Iterable[T] {
	if s == nil {
		return nil
	}
	return &setIterable[T, T]{s: s, value: func(k T) T { return k }}
}

// SetIterableBy is SetIterable for a set whose elements are stored in another form than Kotlin's, the key struct of a data class (ADR-0024): value makes
// the Kotlin value of one (`PointKey.AsValue`).
func SetIterableBy[K comparable, T any](s map[K]struct{}, value func(K) T) Iterable[T] {
	if s == nil {
		return nil
	}
	return &setIterable[K, T]{s: s, value: value}
}

type setIterable[K comparable, T any] struct {
	s     map[K]struct{}
	value func(K) T
}

func (v *setIterable[K, T]) Iterator() Iterator[T] {
	xs := make([]T, 0, len(v.s))
	for k := range v.s {
		xs = append(xs, v.value(k))
	}
	return &sliceIterator[T]{xs: xs}
}

// String is the toString of the set, also for fmt.
func (v *setIterable[K, T]) String() string { return ToString(v.s) }

func (v *setIterable[K, T]) viewSource() any { return v.s }

// IndexedIterable is `xs.withIndex()` as a value: a view whose iterator counts the elements of an iterator of xs.
func IndexedIterable[T any](xs Iterable[T]) Iterable[IndexedValue[T]] {
	return &indexedIterable[T]{src: xs}
}

type indexedIterable[T any] struct {
	src Iterable[T]
}

// Iterator counts beside the iterator of the source; a list has one that does both (P-815).
func (v *indexedIterable[T]) Iterator() Iterator[IndexedValue[T]] {
	switch src := v.src.(type) {
	case SliceIterable[T]:
		return &indexedSliceIterator[T]{xs: src}
	case *ptrIterable[T]:
		return &indexedPtrIterator[T]{ptrIterator[T]{p: src.p, end: len(*src.p)}}
	}
	return &indexedIterator[T]{src: v.src.Iterator()}
}

type indexedSliceIterator[T any] struct {
	xs []T
	i  int
}

func (it *indexedSliceIterator[T]) HasNext() bool { return it.i < len(it.xs) }

func (it *indexedSliceIterator[T]) Next() IndexedValue[T] {
	i := it.i
	if i >= len(it.xs) {
		panic(NewNoSuchElementException(nil, nil))
	}
	it.i = i + 1
	return IndexedValue[T]{Index: i, Value: it.xs[i]}
}

type indexedPtrIterator[T any] struct {
	src ptrIterator[T]
}

func (it *indexedPtrIterator[T]) HasNext() bool { return it.src.HasNext() }

func (it *indexedPtrIterator[T]) Next() IndexedValue[T] {
	i := it.src.i
	return IndexedValue[T]{Index: i, Value: it.src.Next()}
}

type indexedIterator[T any] struct {
	src Iterator[T]
	i   int
}

func (it *indexedIterator[T]) HasNext() bool { return it.src.HasNext() }

func (it *indexedIterator[T]) Next() IndexedValue[T] {
	x := it.src.Next()
	it.i++
	return IndexedValue[T]{Index: it.i - 1, Value: x}
}

// IteratorWithIndex is `it.withIndex()` of an iterator (P-675): what it has not handed out yet, counted from 0 and read as the result is.
func IteratorWithIndex[T any](it Iterator[T]) Iterator[IndexedValue[T]] {
	return &indexedIterator[T]{src: it}
}

// RangeIterator is the iterator of a range or progression from first to last by step (negative: downwards), `(1..5).iterator()`: the other side of a
// `zip` (P-497). last need not be an element. The distance to last is taken in 64 bit unsigned arithmetic, so no step passes the limit of T.
func RangeIterator[T ~int | ~int64 | ~int32 | ~uint | ~uint64](first, last T, step int) Iterator[T] {
	return &rangeIterator[T]{next: first, last: last, step: step, more: step > 0 && first <= last || step < 0 && first >= last}
}

// UntilIterator is RangeIterator of `first until end`, which has no element at end (and no end - 1 when end is the least T); for step < 0 of
// `(first until end).reversed()`, from end - 1 down to first (P-649).
func UntilIterator[T ~int | ~int64 | ~int32 | ~uint | ~uint64](first, end T, step int) Iterator[T] {
	if first >= end {
		return &rangeIterator[T]{}
	}
	if step < 0 {
		return RangeIterator(end-1, first, step)
	}
	return RangeIterator(first, end-1, step)
}

type rangeIterator[T ~int | ~int64 | ~int32 | ~uint | ~uint64] struct {
	next, last T
	step       int
	more       bool
}

func (it *rangeIterator[T]) HasNext() bool { return it.more }

func (it *rangeIterator[T]) Next() T {
	if !it.more {
		panic(NewNoSuchElementException(nil, nil))
	}
	x := it.next
	if it.step > 0 {
		it.more = uint64(it.last)-uint64(x) >= uint64(it.step)
	} else {
		it.more = uint64(x)-uint64(it.last) >= uint64(-it.step)
	}
	it.next = x + T(it.step)
	return x
}

// WidenIterable is the Iterable xs as an Iterable of the element type S, a supertype of T (P-208, ADR-0021): a class of the program that implements
// Iterable<Sq> used as an Iterable<Shape>, whose method `Iterator() Iterator[*Sq]` is no `Iterator() Iterator[Shape]` for Go. It is a view, not a copy:
// every Iterator() asks xs for a new iterator, and each element is converted (Widen) when it is read, so a later change of xs is seen. equals, hashCode
// and toString are those of xs (unOpt). A nil xs, also a typed nil pointer, is nil.
func WidenIterable[S, T any](xs Iterable[T]) Iterable[S] {
	if isNilValue(xs) {
		return nil
	}
	return &widenedIterable[S, T]{src: xs}
}

// viewOf is a value that stands for another one (WidenIterable, WidenIterator, PtrIterable): Equals, HashCode and ToString see the other one.
type viewOf interface {
	viewSource() any
}

// Unview is the object that the view v stands for (WidenIterable, WidenIterator), any other v as it is: the operand of a type test or cast of an Iterable to a class or
// interface of the program (P-208), so that `shapes is Bag` and the smart cast after `v = bag` see the class.
// A view of a view (a WidenIterable of a PtrIterable, P-215) is seen through to the end.
func Unview(v any) any {
	for {
		w, ok := v.(viewOf)
		if !ok {
			return v
		}
		v = w.viewSource()
	}
}

// Unwiden is the I behind the view v, v itself when it is one (P-722): the iterator of an `iterator()` whose result is narrower than the Go method of
// its Iterable, which returns it as a WidenIterator. Unlike Unview it stops at the first I, so an iterator that is a view of its own stays one.
func Unwiden[I any](v any) I {
	for {
		if i, ok := v.(I); ok {
			return i
		}
		w, ok := v.(viewOf)
		if !ok {
			return v.(I)
		}
		v = w.viewSource()
	}
}

type widenedIterable[S, T any] struct {
	src Iterable[T]
}

func (w *widenedIterable[S, T]) Iterator() Iterator[S] {
	return &widenedIterator[S, T]{src: w.src.Iterator()}
}

// String is the toString of the iterable itself, also for fmt.
func (w *widenedIterable[S, T]) String() string { return ToString(w.src) }

func (w *widenedIterable[S, T]) viewSource() any { return w.src }

// WidenIterator is the Iterator it as an Iterator of the element type S, a supertype of T (P-213, ADR-0021): a class of the program that implements
// Iterator<Sq> used as an Iterator<Shape>, whose method `Next() *Sq` is no `Next() Shape` for Go. It is a view, not a copy: HasNext and Next are those
// of it, so the iteration state is shared with it, and each element is converted (Widen) when it is read. equals, hashCode and toString are those of
// it (unOpt). A nil it, also a typed nil pointer, is nil.
func WidenIterator[S, T any](it Iterator[T]) Iterator[S] {
	if isNilValue(it) {
		return nil
	}
	return &widenedIterator[S, T]{src: it}
}

type widenedIterator[S, T any] struct {
	src Iterator[T]
}

func (it *widenedIterator[S, T]) HasNext() bool { return it.src.HasNext() }

func (it *widenedIterator[S, T]) Next() S { return Widen[S](it.src.Next()) }

// String is the toString of the iterator itself, also for fmt.
func (it *widenedIterator[S, T]) String() string { return ToString(it.src) }

func (it *widenedIterator[S, T]) viewSource() any { return it.src }
