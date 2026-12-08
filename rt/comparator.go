package rt

// Comparator is Kotlin's kotlin.Comparator<T> (P-129): the Go interface of the method Compare(a, b T) int that a class or companion object of the user's
// code implements (its compare()). Negative: a comes first, zero: equal, positive: b comes first. A Go func is one through ComparatorFunc.
type Comparator[T any] interface {
	Compare(a, b T) int
}

// ComparatorFunc is the func value behind `Comparator<T> { a, b -> ... }` and a lambda given where a Comparator is expected (a SAM conversion).
type ComparatorFunc[T any] func(a, b T) int

// Compare calls the func.
func (f ComparatorFunc[T]) Compare(a, b T) int { return f(a, b) }
