package strutil

import (
	"strconv"
	"unicode/utf8"

	"github.com/CaspianVahagn/gokotlin/rt"
)

// The functions of kotlin.text.unicode (P-518, ADR-0061): indexes count bytes, a broken byte is one code point.

// CodePointBefore is the code point that ends before byte index.
func CodePointBefore(s string, index int) rune {
	if index <= 0 || index > len(s) {
		outOfBounds("index: " + strconv.Itoa(index) + ", length: " + strconv.Itoa(len(s)))
	}
	r, _ := utf8.DecodeLastRuneInString(s[:index])
	return r
}

// CodePointCount is the number of code points from byte start to byte end.
func CodePointCount(s string, start, end int) int {
	if start < 0 || end > len(s) || start > end {
		outOfBounds("startIndex: " + strconv.Itoa(start) + ", endIndex: " + strconv.Itoa(end) + ", length: " + strconv.Itoa(len(s)))
	}
	return utf8.RuneCountInString(s[start:end])
}

// OffsetByCodePoints is the byte index that is offset code points after index, before it for a negative offset.
func OffsetByCodePoints(s string, index, offset int) int {
	bad := func() {
		outOfBounds("index: " + strconv.Itoa(index) + ", codePointOffset: " + strconv.Itoa(offset) + ", length: " + strconv.Itoa(len(s)))
	}
	if index < 0 || index > len(s) {
		bad()
	}
	i := index
	for n := offset; n > 0; n-- {
		if i >= len(s) {
			bad()
		}
		_, width := utf8.DecodeRuneInString(s[i:])
		i += width
	}
	for n := offset; n < 0; n++ {
		if i <= 0 {
			bad()
		}
		_, width := utf8.DecodeLastRuneInString(s[:i])
		i -= width
	}
	return i
}

func outOfBounds(message string) {
	panic(rt.NewIndexOutOfBoundsException(&message, nil))
}
