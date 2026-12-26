package rt

import (
	"cmp"
	"maps"
	"slices"
	"unsafe"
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

// SortedDescendingOrdered is `xs.sortedDescending()` of a list of a Go ordered type: a new slice, the greatest first, never nil.
func SortedDescendingOrdered[T cmp.Ordered](xs []T) []T {
	out := SortedOrdered(xs)
	slices.Reverse(out)
	return out
}

// SortedDescending is `xs.sortedDescending()` of Doubles, Floats or a type whose order is Compare: a new, stably sorted slice, never nil (NaN first).
func SortedDescending[T any](xs []T) []T {
	out := slices.Clone(xs)
	if out == nil {
		out = []T{}
	}
	slices.SortStableFunc(out, func(a, b T) int { return Compare(b, a) })
	return out
}

// SortDescendingOrdered is `a.sortDescending()` of an array of a Go ordered type.
func SortDescendingOrdered[T cmp.Ordered](a []T) {
	slices.Sort(a)
	slices.Reverse(a)
}

// SortDescendingFunc is `a.sortDescending()` of an array of Doubles, Floats or a type whose order is Compare: stable, NaN first.
func SortDescendingFunc[T any](a []T) {
	slices.SortStableFunc(a, func(x, y T) int { return Compare(y, x) })
}

// SliceRange is `a.slice(from..last)` of an array: a new slice of the elements from `from` to `last` (both inclusive). An empty range
// (`from > last`) gives an empty slice whatever the bounds; a bound outside the array is a Go slice-bounds panic (Kotlin: an exception).
func SliceRange[T any](a []T, from, last int) []T {
	return SliceRangeUntil(a, from, last+1)
}

// SliceRangeUntil is `a.slice(from until to)` (`from..<to`): the elements from `from` (inclusive) to `to` (exclusive), see [SliceRange].
func SliceRangeUntil[T any](a []T, from, to int) []T {
	if from >= to {
		return []T{}
	}
	return slices.Clone(a[from:to:len(a)])
}

// EqualArrayLists is `xs == ys` of two lists of arrays that may be null (`List<IntArray>?`, nil is null): the elements are compared by identity (P-481).
func EqualArrayLists[T any](xs, ys [][]T) bool {
	return (xs == nil) == (ys == nil) && slices.EqualFunc(xs, ys, SameArray[T])
}

// EqualArrayMaps is EqualArrayLists for two maps whose values are arrays.
func EqualArrayMaps[K comparable, T any](a, b map[K][]T) bool {
	return (a == nil) == (b == nil) && maps.EqualFunc(a, b, SameArray[T])
}

// SameArray is `a === b` of two arrays (P-335, MK-09): the identity of the backing memory, the same first element and the same length. A view
// (`bytes.view(0, 2)`) of an array is not `===` to it unless it has the same length; two nil arrays (`null`) are the same. Two empty arrays made
// apart may compare equal, as Go gives them one address.
func SameArray[T any](a, b []T) bool {
	return len(a) == len(b) && unsafe.SliceData(a) == unsafe.SliceData(b)
}

// ReversedArray is Kotlin's `array.reversedArray()`: a new array, never nil, with the elements of `a` in the reverse order.
func ReversedArray[S ~[]E, E any](a S) S {
	out := append(S{}, a...)
	slices.Reverse(out)
	return out
}
