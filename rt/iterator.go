package rt

// Iterator is Kotlin's kotlin.collections.Iterator<T> (S3-19): the Go interface of the methods `HasNext()` and `Next()` that a class of the
// user's code implements (`next()` and `hasNext()` of the Kotlin class). A `for` loop over an iterator calls them.
type Iterator[T any] interface {
	HasNext() bool
	Next() T
}
