package strutil

import (
	"strconv"
	"strings"

	"github.com/CaspianVahagn/gokotlin/rt"
)

// The functions of a byte range of a String (P-500): from is inclusive, to is exclusive.

// Substring is s[from:to], for the range forms of substring.
func Substring(s string, from, to int) string { return s[from:to] }

// SliceRange is Kotlin's s.slice(range): as Substring, "" for an empty range.
func SliceRange(s string, from, to int) string {
	if from >= to {
		return ""
	}
	return s[from:to]
}

// SliceIndices is Kotlin's s.slice(indices): the characters that start at the byte indexes (ADR-0020).
func SliceIndices(s string, indices []int) string {
	var b strings.Builder
	for _, i := range indices {
		b.WriteRune(CharAt(s, i))
	}
	return b.String()
}

func checkRemoved(from, to int) {
	if to < from {
		panic(rt.NewIndexOutOfBoundsException(rt.Ptr("End index ("+strconv.Itoa(to)+") is less than start index ("+strconv.Itoa(from)+")."), nil))
	}
}

// RemoveRange is Kotlin's s.removeRange(from, to).
func RemoveRange(s string, from, to int) string {
	checkRemoved(from, to)
	if from == to {
		return s
	}
	return s[:from] + s[to:]
}

// ReplaceRange is Kotlin's s.replaceRange(from, to, replacement).
func ReplaceRange(s string, from, to int, replacement string) string {
	checkRemoved(from, to)
	return s[:from] + replacement + s[to:]
}

// EqualsOrNil is Kotlin's a.equals(b) with a b that may be null.
func EqualsOrNil(a string, b *string) bool { return b != nil && a == *b }
