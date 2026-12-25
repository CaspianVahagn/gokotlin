package strutil

import (
	"strconv"
	"strings"
	"unicode/utf8"

	"github.com/CaspianVahagn/gokotlin/rt"
)

// The changes of a kotlin.text.StringBuilder, a *strings.Builder, that are no append (P-501): each writes the new text into the emptied builder, as
// SetLength does, so a text that String() gave before stays as it was. Indexes are byte indexes (ADR-0061).

// rewrite empties b and writes the parts, which may be parts of its old text.
func rewrite(b *strings.Builder, parts ...string) {
	b.Reset()
	for _, p := range parts {
		b.WriteString(p)
	}
}

// Insert is Kotlin's StringBuilder.insert: s before the byte at i, which may be the length. An i outside 0 .. Len() panics with an
// IndexOutOfBoundsException.
func Insert(b *strings.Builder, i int, s string) {
	old := b.String()
	if i < 0 || i > len(old) {
		panic(outOfRange("Index", i, len(old)))
	}
	rewrite(b, old[:i], s, old[i:])
}

// Replace is Kotlin's StringBuilder.replace (setRange): the bytes from start until end, which may be past the length, are replaced by s. A start
// outside 0 .. Len() or after end panics with an IndexOutOfBoundsException.
func Replace(b *strings.Builder, start, end int, s string) {
	old := b.String()
	if start < 0 || start > len(old) || start > end {
		panic(rt.NewIndexOutOfBoundsException(rt.Ptr("start "+strconv.Itoa(start)+", end "+strconv.Itoa(end)+", length "+strconv.Itoa(len(old))), nil))
	}
	rewrite(b, old[:start], s, old[min(end, len(old)):])
}

// Delete is Kotlin's StringBuilder.delete: Replace by nothing.
func Delete(b *strings.Builder, start, end int) { Replace(b, start, end, "") }

// charAt is the start and the width of the character that holds byte i of s, as a range loop over s finds it. An i outside 0 until len(s) panics
// with an IndexOutOfBoundsException.
func charAt(s string, i int) (start, width int) {
	if i < 0 || i >= len(s) {
		panic(outOfRange("Index", i, len(s)))
	}
	for k := range s {
		if k > i {
			break
		}
		start = k
	}
	return start, RuneWidth(s, start)
}

// DeleteCharAt is Kotlin's StringBuilder.deleteCharAt: the whole character that holds byte i is removed (ADR-0061), so deleteCharAt(Len()-1)
// removes the last character of every text.
func DeleteCharAt(b *strings.Builder, i int) {
	old := b.String()
	start, width := charAt(old, i)
	rewrite(b, old[:start], old[start+width:])
}

// SetCharAt is Kotlin's sb[i] = c: the character that starts at byte i is replaced by c. An i inside a character panics with an
// IllegalArgumentException (ADR-0061).
func SetCharAt(b *strings.Builder, i int, c rune) {
	old := b.String()
	start, width := charAt(old, i)
	if start != i {
		panic(rt.NewIllegalArgumentException(rt.Ptr("Index "+strconv.Itoa(i)+" is inside a character"), nil))
	}
	rewrite(b, old[:i], string(c), old[i+width:])
}

// Reverse is Kotlin's StringBuilder.reverse: the characters in the opposite order, none is cut; a byte that is not valid UTF-8 stays as it is.
func Reverse(b *strings.Builder) {
	old := b.String()
	out := make([]byte, len(old))
	for i := 0; i < len(old); {
		_, width := utf8.DecodeRuneInString(old[i:])
		copy(out[len(old)-i-width:], old[i:i+width])
		i += width
	}
	b.Reset()
	b.Write(out)
}

// NewBuilderCapacity is Kotlin's StringBuilder(capacity): an empty builder with room for n bytes.
func NewBuilderCapacity(n int) *strings.Builder {
	b := new(strings.Builder)
	b.Grow(n)
	return b
}
