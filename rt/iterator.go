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
// list object itself. The slice is read through the box when it is asked for (each HasNext and Next of an iterator), so an element added to the list
// after the conversion, also while an iterator walks it, is seen; SliceIterable of `*p` would keep the slice header of that moment and miss an append.
// equals, hashCode and toString are those of the list (unOpt). A nil p (a null `MutableList?`) is nil.
func PtrIterable[T any](p *[]T) Iterable[T] {
	if p == nil {
		return nil
	}
	return &ptrIterable[T]{p: p}
}

type ptrIterable[T any] struct {
	p *[]T
}

func (v *ptrIterable[T]) Iterator() Iterator[T] { return &ptrIterator[T]{p: v.p} }

// String is the toString of the list, also for fmt.
func (v *ptrIterable[T]) String() string { return ToString(v.p) }

func (v *ptrIterable[T]) viewSource() any { return v.p }

type ptrIterator[T any] struct {
	p *[]T
	i int
}

func (it *ptrIterator[T]) HasNext() bool { return it.i < len(*it.p) }

func (it *ptrIterator[T]) Next() T {
	if it.i >= len(*it.p) {
		panic(NewNoSuchElementException(nil, nil))
	}
	it.i++
	return (*it.p)[it.i-1]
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
