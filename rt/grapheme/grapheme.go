// Package grapheme cuts a text into what a reader calls characters: a flag, a family emoji, a letter with its accents. They are the extended grapheme
// clusters of Unicode (UAX #29, https://www.unicode.org/reports/tr29/), without rules of a language. It is the Go side of graphemes() and its
// neighbours in gokotlin.text (ADR-0061).
//
// Every index is a byte index, and every cluster is a part of the text, not a copy. A byte that is not valid UTF-8 is a cluster of its own, so the
// clusters of a text always are the text. No other package of rt imports this one: a program without graphemes does not carry the tables.
package grapheme

import (
	"iter"
	"strconv"
	"unicode/utf8"

	"github.com/CaspianVahagn/gokotlin/rt"
)

// next is the length of the first cluster of s, 0 for an empty s.
func next(s string) int {
	if len(s) < 2 || s[0] < utf8.RuneSelf && s[1] < utf8.RuneSelf && s[0] != '\r' {
		return min(len(s), 1)
	}
	c, end := first(s)
	at := begin(c)
	for end < len(s) {
		c, width := first(s[end:])
		behind, joined := join(at, c)
		if !joined {
			break
		}
		at = behind
		end += width
	}
	return end
}

// head is the byte index behind the first n clusters of s, len(s) when it has no more.
func head(s string, n int) int {
	i := 0
	for ; n > 0 && i < len(s); n-- {
		i += next(s[i:])
	}
	return i
}

// tail is the byte index at which the last n clusters of s start, 0 when it has no more. It reads only as much of the end of s as it needs.
func tail(s string, n int) int {
	end := len(s)
	for n > 0 && end > 0 {
		start := sureBreak(s[:end])
		part := s[start:end]
		count := Count(part)
		if count >= n {
			return start + head(part, count-n)
		}
		n -= count
		end = start
	}
	return end
}

// sureBreak is the last place before the last character of s where a cluster starts whatever the text in front of it is, 0 when there is none. s is not empty.
func sureBreak(s string) int {
	c, width := last(s)
	i := len(s) - width
	for i > 0 {
		before, width := last(s[:i])
		if !mayJoin(before, c) {
			break
		}
		c = before
		i -= width
	}
	return i
}

// All is Kotlin's graphemes(): the clusters of s in order.
func All(s string) iter.Seq[string] {
	return func(yield func(string) bool) {
		for i := 0; i < len(s); {
			end := i + next(s[i:])
			if !yield(s[i:end]) {
				return
			}
			i = end
		}
	}
}

// Count is Kotlin's graphemeCount(): the number of clusters of s.
func Count(s string) int {
	n := 0
	for i := 0; i < len(s); n++ {
		i += next(s[i:])
	}
	return n
}

// Take is Kotlin's takeGraphemes: the first n clusters of s. A negative n panics with the IllegalArgumentException of take, so in Drop, TakeLast
// and DropLast.
func Take(s string, n int) string {
	rt.CheckCharCount(n)
	return s[:head(s, n)]
}

// Drop is Kotlin's dropGraphemes: s without its first n clusters.
func Drop(s string, n int) string {
	rt.CheckCharCount(n)
	return s[head(s, n):]
}

// TakeLast is Kotlin's takeLastGraphemes: the last n clusters of s.
func TakeLast(s string, n int) string {
	rt.CheckCharCount(n)
	return s[tail(s, n):]
}

// DropLast is Kotlin's dropLastGraphemes: s without its last n clusters.
func DropLast(s string, n int) string {
	rt.CheckCharCount(n)
	return s[:tail(s, n)]
}

// BoundaryBefore is Kotlin's graphemeBoundaryBefore: the start of the cluster in front of index, or of the one that index is inside of; 0 for 0. An
// index outside 0 .. len(s) panics with an IndexOutOfBoundsException.
func BoundaryBefore(s string, index int) int {
	checkIndex(s, index)
	if index == 0 {
		return 0
	}
	end := charEnd(s, index)
	before := sureBreak(s[:end])
	for i := before; i < end; i += next(s[i:end]) {
		before = i
	}
	return before
}

// BoundaryAfter is Kotlin's graphemeBoundaryAfter: the end of the cluster that starts at index or that index is inside of; len(s) for len(s). An
// index outside 0 .. len(s) panics with an IndexOutOfBoundsException.
func BoundaryAfter(s string, index int) int {
	checkIndex(s, index)
	if index == len(s) {
		return index
	}
	i := sureBreak(s[:charEnd(s, index+1)])
	for i <= index {
		i += next(s[i:])
	}
	return i
}

// charEnd is index, or the end of the character of s that index is inside of. index is not 0.
func charEnd(s string, index int) int {
	for start := index - 1; start >= 0 && start > index-utf8.UTFMax; start-- {
		if utf8.RuneStart(s[start]) {
			_, width := utf8.DecodeRuneInString(s[start:])
			return max(index, start+width)
		}
	}
	return index
}

func checkIndex(s string, index int) {
	if index < 0 || index > len(s) {
		panic(rt.NewIndexOutOfBoundsException(rt.Ptr("Index "+strconv.Itoa(index)+" out of bounds for length "+strconv.Itoa(len(s))), nil))
	}
}
