package strutil

import (
	"strconv"
	"unicode/utf16"

	"github.com/CaspianVahagn/gokotlin/rt"
)

// UTF-16 by name (ADR-0061 section 7): positions exchanged with LSP, JavaScript and the JVM. A character above U+FFFF has two UTF-16 units, every
// other one, and every byte that is not valid UTF-8, has one (as in rt.CompareUTF16). An index is a byte index.

// UTF16Length is the number of UTF-16 units of s, Kotlin/JVM's length of it.
func UTF16Length(s string) int {
	n := 0
	for _, r := range s {
		n += utf16.RuneLen(r)
	}
	return n
}

// UTF16OffsetOf is the UTF-16 offset of the byte index: that of the character that holds the byte, the length for the end of s. An index outside
// 0 .. len(s) panics with an IndexOutOfBoundsException.
func UTF16OffsetOf(s string, index int) int {
	if index < 0 || index > len(s) {
		panic(outOfRange("Index", index, len(s)))
	}
	offset, last := 0, 0
	for i, r := range s {
		if i > index {
			return offset - last
		}
		last = utf16.RuneLen(r)
		offset += last
	}
	if index < len(s) {
		return offset - last
	}
	return offset
}

// IndexOfUTF16Offset is the byte index of the UTF-16 offset: the start of the character that holds the unit, len(s) for the end of s. An offset
// outside 0 .. UTF16Length(s) panics with an IndexOutOfBoundsException.
func IndexOfUTF16Offset(s string, offset int) int {
	units := 0
	if offset >= 0 {
		for i, r := range s {
			units += utf16.RuneLen(r)
			if offset < units {
				return i
			}
		}
		if offset == units {
			return len(s)
		}
	}
	panic(outOfRange("UTF-16 offset", offset, UTF16Length(s)))
}

func outOfRange(what string, at, length int) rt.Throwable {
	return rt.NewIndexOutOfBoundsException(rt.Ptr(what+" "+strconv.Itoa(at)+" out of bounds for length "+strconv.Itoa(length)), nil)
}
