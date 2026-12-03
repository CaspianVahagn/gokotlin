package rt

// Iterator is Kotlin's kotlin.collections.Iterator<T> (S3-19): the Go interface of the methods `HasNext()` and `Next()` that a class of the
// user's code implements (`next()` and `hasNext()` of the Kotlin class). A `for` loop over an iterator calls them.
type Iterator[T any] interface {
	HasNext() bool
	Next() T
}

// Iterable is Kotlin's kotlin.collections.Iterable<T> as a value (Q124, ADR-0021): the Go interface of the method `Iterator()`. A class of the user's
// code that implements Iterable<T> has the method; a list that is passed where an Iterable<T> is expected is wrapped in a SliceIterable. A `for` loop
// over an Iterable value calls Iterator(), HasNext() and Next().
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
