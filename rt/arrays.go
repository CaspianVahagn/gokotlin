package rt

import (
	"cmp"
	"maps"
	"math"
	"reflect"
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
	if !sortedFloats(a) {
		slices.SortStableFunc(a, Compare[T])
	}
}

// sortedFloats sorts a in Kotlin's order when it holds Doubles or Floats (P-664), without a call of Compare for each pair; it reports whether it did.
func sortedFloats[T any](a []T) bool {
	switch s := any(a).(type) {
	case []float64:
		sortFloats(s)
	case []float32:
		sortFloats(s)
	default:
		return false
	}
	return true
}

// sortFloats sorts a in the order of Kotlin's Double.compareTo. slices.Sort has the NaNs first and takes 0.0 and -0.0 as equal: the NaNs go to the end
// and the zeros are written in order.
func sortFloats[F float32 | float64](a []F) {
	slices.Sort(a)
	nans := 0
	for nans < len(a) && a[nans] != a[nans] {
		nans++
	}
	if nans > 0 {
		head := slices.Clone(a[:nans])
		copy(a, a[nans:])
		copy(a[len(a)-nans:], head)
	}
	numbers := a[:len(a)-nans]
	first, end := 0, len(numbers)
	for first < end { // the first number that is not negative
		if m := (first + end) / 2; numbers[m] < 0 {
			first = m + 1
		} else {
			end = m
		}
	}
	negative := 0
	for ; end < len(numbers) && numbers[end] == 0; end++ {
		if math.Signbit(float64(numbers[end])) {
			negative++
		}
	}
	if negative == 0 || negative == end-first {
		return
	}
	for i := first; i < end; i++ {
		numbers[i] = 0
		if i < first+negative {
			numbers[i] = F(math.Copysign(0, -1))
		}
	}
}

// MinFloats is `a.min()` of an array or a list of Doubles or Floats with at least one element (P-664): NaN if an element is NaN, -0.0 is less than 0.0, as Go's min.
// Four minima at once: each min waits for the one before it.
func MinFloats[F float32 | float64](a []F) F {
	least := a[0]
	if len(a) >= 16 {
		b, c, d := least, least, least
		for len(a) >= 4 {
			least = min(least, a[0])
			b = min(b, a[1])
			c = min(c, a[2])
			d = min(d, a[3])
			a = a[4:]
		}
		least = min(least, b, c, d)
	}
	for _, x := range a {
		least = min(least, x)
	}
	return least
}

// MaxFloats is `a.max()` of an array or a list of Doubles or Floats with at least one element: NaN if an element is NaN (see MinFloats).
func MaxFloats[F float32 | float64](a []F) F {
	greatest := a[0]
	if len(a) >= 16 {
		b, c, d := greatest, greatest, greatest
		for len(a) >= 4 {
			greatest = max(greatest, a[0])
			b = max(b, a[1])
			c = max(c, a[2])
			d = max(d, a[3])
			a = a[4:]
		}
		greatest = max(greatest, b, c, d)
	}
	for _, x := range a {
		greatest = max(greatest, x)
	}
	return greatest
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
	SortDescendingFunc(out)
	return out
}

// SortDescendingOrdered is `a.sortDescending()` of an array of a Go ordered type.
func SortDescendingOrdered[T cmp.Ordered](a []T) {
	slices.Sort(a)
	slices.Reverse(a)
}

// SortDescendingFunc is `a.sortDescending()` of an array of Doubles, Floats or a type whose order is Compare: stable, NaN first.
func SortDescendingFunc[T any](a []T) {
	if sortedFloats(a) {
		slices.Reverse(a)
		return
	}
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

// ArraysDeepEqual is `a.contentDeepEquals(b)` in a program with equalsForNull (P-712): a and b are arrays nested depth deep. Unlike every other comparison Kotlin's does not ask an element
// whose counterpart is null; what is inside an element (a list) compares as anywhere else.
func ArraysDeepEqual(a, b any, depth int) bool {
	if an, bn := isNullAt(a, NullsAll), isNullAt(b, NullsAll); an || bn {
		return an && bn
	}
	if depth <= 0 {
		return EqualsNulls(a, b, NullsAll, NullsAll)
	}
	va, vb := reflect.ValueOf(a), reflect.ValueOf(b)
	if va.Len() != vb.Len() {
		return false
	}
	for i := range va.Len() {
		if !ArraysDeepEqual(va.Index(i).Interface(), vb.Index(i).Interface(), depth-1) {
			return false
		}
	}
	return true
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
