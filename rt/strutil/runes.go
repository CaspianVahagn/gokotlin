package strutil

import (
	"strconv"
	"unicode/utf8"

	"github.com/CaspianVahagn/gokotlin/rt"
)

// A number of characters counts code points, never bytes (ADR-0061): the functions of this file cut a String only where a `range` loop over it
// starts a character, so no character is cut and a byte that is not valid UTF-8 counts as one character and stays as it is.

// head walks over at most n characters of s: it gives the byte index behind them and how many there were.
func head(s string, n int) (end, count int) {
	for i := range s {
		if count == n {
			return i, count
		}
		count++
	}
	return len(s), count
}

// tail is the byte index at which the last n characters of s start, 0 when s has no more than n.
func tail(s string, n int) int {
	if n >= len(s) {
		return 0
	}
	i := len(s)
	for ; n > 0 && i > 0; n-- {
		_, width := utf8.DecodeLastRuneInString(s[:i])
		i -= width
	}
	return i
}

// Take is Kotlin's String.take: the first n characters of s. A negative n panics with Kotlin's IllegalArgumentException, so in Drop, TakeLast
// and DropLast.
func Take(s string, n int) string {
	rt.CheckCharCount(n)
	if n >= len(s) {
		return s
	}
	end, _ := head(s, n)
	return s[:end]
}

// Drop is Kotlin's String.drop: s without its first n characters.
func Drop(s string, n int) string {
	rt.CheckCharCount(n)
	if n >= len(s) {
		return ""
	}
	end, _ := head(s, n)
	return s[end:]
}

// TakeLast is Kotlin's String.takeLast: the last n characters of s.
func TakeLast(s string, n int) string {
	rt.CheckCharCount(n)
	return s[tail(s, n):]
}

// DropLast is Kotlin's String.dropLast: s without its last n characters.
func DropLast(s string, n int) string {
	rt.CheckCharCount(n)
	return s[:tail(s, n)]
}

// LastChar is the last character of s, which is not empty: U+FFFD for a byte that is not valid UTF-8, as in a `range` loop.
func LastChar(s string) rune {
	r, _ := utf8.DecodeLastRuneInString(s)
	return r
}

// Windowed is Kotlin's String.windowed: the pieces of size characters that start every step characters, parts of s (no copy). With partial the
// shorter pieces at the end are in the list too.
func Windowed(s string, size, step int, partial bool) []string {
	checkWindow(size, step)
	out := []string{}
	for i := 0; i < len(s); {
		end, count := head(s[i:], size)
		if count < size && !partial {
			break
		}
		out = append(out, s[i:i+end])
		next, _ := head(s[i:], step)
		i += next
	}
	return out
}

// Chunked is Kotlin's String.chunked: s cut into pieces of size characters, the last one may be shorter.
func Chunked(s string, size int) []string { return Windowed(s, size, size, true) }

func checkWindow(size, step int) {
	if size > 0 && step > 0 {
		return
	}
	message := "size " + strconv.Itoa(size) + " must be greater than zero."
	if size != step {
		message = "Both size " + strconv.Itoa(size) + " and step " + strconv.Itoa(step) + " must be greater than zero."
	}
	panic(rt.NewIllegalArgumentException(rt.Ptr(message), nil))
}
