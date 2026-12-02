package rt

import (
	"cmp"
	"slices"
)

// Resize is Kotlin's `copyOf(newSize)` of a primitive array: a new slice of n elements, the first min(len(a), n) copied, the rest the zero value.
func Resize[T any](a []T, n int) []T {
	out := make([]T, n)
	copy(out, a)
	return out
}

// SortedOrdered is `xs.sorted()` of a list or array of a Go ordered type: a new sorted slice, never nil (a nil slice is a `null`, ADR-0019; `slices.Sorted`
// gives nil for no elements).
func SortedOrdered[T cmp.Ordered](xs []T) []T {
	out := slices.Clone(xs)
	if out == nil {
		out = []T{}
	}
	slices.Sort(out)
	return out
}

// SortInPlace is `a.sort()` of an array of Double / Float or of a type whose order is Compare (a class with a CompareTo, NaN last): stable.
func SortInPlace[T any](a []T) {
	slices.SortStableFunc(a, Compare[T])
}

// CopyInto is Kotlin's `source.copyInto(destination, destinationOffset, startIndex, endIndex)`: the elements [startIndex, endIndex) of source are copied to
// destination from destinationOffset (overlapping ranges of one array are fine) and destination is returned. A range outside either array is a Go
// slice-bounds panic (Kotlin: an exception).
func CopyInto[T any](source, destination []T, destinationOffset, startIndex, endIndex int) []T {
	copy(destination[destinationOffset:destinationOffset+(endIndex-startIndex)], source[startIndex:endIndex])
	return destination
}
