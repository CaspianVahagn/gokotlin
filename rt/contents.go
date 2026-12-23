package rt

import "strconv"

// IterableDiff is the message of kotlin.test's assertContentEquals for two iterables, given as slices, that differ: the first
// element that differs, else the length.
func IterableDiff[E any](expected, actual []E) string {
	i := firstDiff(expected, actual)
	switch {
	case i < len(expected) && i < len(actual):
		return elementsDiffer("Iterable", i, expected[i], actual[i])
	case i < len(expected):
		return "Iterable lengths differ. Expected length is bigger than " + strconv.Itoa(i) + ", actual length is " + strconv.Itoa(i) + "."
	}
	return "Iterable lengths differ. Expected length is " + strconv.Itoa(i) + ", actual length is bigger than " + strconv.Itoa(i) + "."
}

// ArrayDiff is the message of kotlin.test's assertContentEquals for two arrays that differ: the size, else the first element that
// differs, followed by both arrays.
func ArrayDiff[E any](expected, actual []E) string {
	texts := "\nExpected <" + ToString(expected) + ">, actual <" + ToString(actual) + ">."
	if len(expected) != len(actual) {
		return "Array sizes differ. Expected size is " + strconv.Itoa(len(expected)) + ", actual size is " + strconv.Itoa(len(actual)) + "." + texts
	}
	i := firstDiff(expected, actual)
	if i == len(expected) {
		return "Array contents differ." + texts
	}
	return elementsDiffer("Array", i, expected[i], actual[i]) + texts
}

// firstDiff is the first index at which the slices differ by Kotlin's equals, or the length of the shorter one.
func firstDiff[E any](expected, actual []E) int {
	i := 0
	for i < len(expected) && i < len(actual) && Equals(expected[i], actual[i]) {
		i++
	}
	return i
}

func elementsDiffer(kind string, i int, expected, actual any) string {
	return kind + " elements differ at index " + strconv.Itoa(i) + ". Expected element <" + ToString(expected) + ">, actual element <" + ToString(actual) + ">."
}
