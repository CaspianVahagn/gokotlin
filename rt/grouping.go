package rt

// Grouping is Kotlin's Grouping<T, K>, what `groupingBy` returns (P-498): the elements and the key of one. `eachCount`, `fold`, `reduce` and
// `aggregate` of the stdlib are loops over the elements.
type Grouping[T, K any] struct {
	Elements []T
	KeyOf    func(T) K
}

// NewGrouping is `xs.groupingBy(keyOf)`.
func NewGrouping[T, K any](elements []T, keyOf func(T) K) Grouping[T, K] {
	return Grouping[T, K]{Elements: elements, KeyOf: keyOf}
}
