package rt

import (
	"cmp"
	"strings"
	"unicode/utf8"
)

// CompareUTF16 orders two Strings as Kotlin/JVM does, by their UTF-16 code units, and returns -1, 0 or 1. The dialect's own order (`<`, `compareTo`, `sorted()`)
// is Go's: UTF-8 bytes, which is the order of the code points (P-417). The two differ only between a character above U+FFFF (two units, the first below U+E000) and one
// in U+E000..U+FFFF. Bytes are compared up to the first difference; when neither differing character is U+E000 or above, that byte is the answer, otherwise the
// characters are compared as UTF-16 units. An invalid byte is U+FFFD there, as in a `[]rune` conversion ([compareStringsUTF16]); two strings that only differ in invalid
// bytes are ordered by their bytes.
func CompareUTF16(a, b string) int {
	n := min(len(a), len(b))
	i := 0
	for i < n && a[i] == b[i] {
		i++
	}
	if i == n {
		short := a
		if len(b) < len(a) {
			short = b
		}
		// the shorter one ends on a character boundary: what the longer one adds is a suffix, which is the answer in both orders
		if utf8.ValidString(short) {
			return cmp.Compare(len(a), len(b))
		}
		return compareUTF16Runes(a, b)
	}
	// the first byte of the character that holds the difference: the shared prefix has the same bytes in both strings
	start := i
	for start > 0 && i-start < 3 && !utf8.RuneStart(a[start]) {
		start--
	}
	ra, _ := utf8.DecodeRuneInString(a[start:])
	rb, _ := utf8.DecodeRuneInString(b[start:])
	if ra < 0xE000 && rb < 0xE000 {
		return cmp.Compare(a[i], b[i])
	}
	return compareUTF16Runes(a, b)
}

func compareUTF16Runes(a, b string) int {
	if c := compareStringsUTF16(a, b); c != 0 {
		return cmp.Compare(c, 0)
	}
	return strings.Compare(a, b)
}
