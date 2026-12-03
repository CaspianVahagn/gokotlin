// Package strutil holds the String conversions of the gokotlin stdlib that have no one-line Go mapping (S2-07).
//
// Lengths are byte lengths (D7), except padStart / padEnd, which count code points. A malformed number panics with a Kotlin NumberFormatException (S4-08).
package strutil

import (
	"strconv"
	"strings"
	"unicode"
	"unicode/utf8"

	"github.com/CaspianVahagn/gokotlin/rt"
)

// Atoi is Kotlin's String.toInt: a decimal Int, or a panic on bad input.
func Atoi(s string) int {
	n, err := strconv.Atoi(s)
	if err != nil {
		panic(numberFormatError(s))
	}
	return n
}

// AtoiOrNil is Kotlin's String.toIntOrNull: the box of a decimal Int, or nil (null) on bad input (S3-09).
func AtoiOrNil(s string) *int {
	n, err := strconv.Atoi(s)
	if err != nil {
		return nil
	}
	return &n
}

// ParseInt64 is Kotlin's String.toLong.
func ParseInt64(s string) int64 {
	n, err := strconv.ParseInt(s, 10, 64)
	if err != nil {
		panic(numberFormatError(s))
	}
	return n
}

// ParseFloat is Kotlin's String.toDouble.
func ParseFloat(s string) float64 {
	f, err := strconv.ParseFloat(s, 64)
	if err != nil {
		panic(numberFormatError(s))
	}
	return f
}

// ParseFloatOrNil is Kotlin's String.toDoubleOrNull: the box of the number, or nil (null) on bad input (S3-09).
func ParseFloatOrNil(s string) *float64 {
	f, err := strconv.ParseFloat(s, 64)
	if err != nil {
		return nil
	}
	return &f
}

// PadStart is Kotlin's String.padStart: s after as many copies of c as are needed to reach n code points (Q81).
func PadStart(s string, n int, c rune) string {
	need := n - utf8.RuneCountInString(s)
	if need <= 0 {
		return s
	}
	return strings.Repeat(string(c), need) + s
}

// PadEnd is Kotlin's String.padEnd, see PadStart.
func PadEnd(s string, n int, c rune) string {
	need := n - utf8.RuneCountInString(s)
	if need <= 0 {
		return s
	}
	return s + strings.Repeat(string(c), need)
}

// IsWhitespace is Kotlin's Char.isWhitespace (Character.isWhitespace or isSpaceChar): the separator categories Zs, Zl and Zp
// (including the no-break spaces) plus \t \n \u000B \f \r and the information separators U+001C..U+001F. Go's unicode.IsSpace
// differs in U+0085 (in Go, not in Kotlin) and U+001C..U+001F (in Kotlin, not in Go).
func IsWhitespace(r rune) bool {
	switch {
	case r >= '\t' && r <= '\r', r >= 0x1c && r <= 0x1f:
		return true
	case r < 0x80:
		return r == ' '
	}
	return unicode.Is(unicode.Z, r)
}

// Trim is Kotlin's String.trim: no leading or trailing characters of IsWhitespace.
func Trim(s string) string { return strings.TrimFunc(s, IsWhitespace) }

// TrimStart is Kotlin's String.trimStart.
func TrimStart(s string) string { return strings.TrimLeftFunc(s, IsWhitespace) }

// TrimEnd is Kotlin's String.trimEnd.
func TrimEnd(s string) string { return strings.TrimRightFunc(s, IsWhitespace) }

// IsBlank is Kotlin's String.isBlank: empty or only IsWhitespace characters.
func IsBlank(s string) bool {
	return strings.IndexFunc(s, func(r rune) bool { return !IsWhitespace(r) }) < 0
}

// IsNotBlank is Kotlin's String.isNotBlank.
func IsNotBlank(s string) bool { return !IsBlank(s) }

// Lines is Kotlin's String.lines: the text split at "\r\n", "\n" and "\r". A trailing line break gives a last empty line, "" is one empty line.
func Lines(s string) []string {
	var out []string
	start := 0
	for i := 0; i < len(s); i++ {
		switch s[i] {
		case '\n':
			out = append(out, s[start:i])
			start = i + 1
		case '\r':
			out = append(out, s[start:i])
			if i+1 < len(s) && s[i+1] == '\n' {
				i++
			}
			start = i + 1
		}
	}
	return append(out, s[start:])
}

// CharAt is Kotlin's s[i] (ADR-0020): the code point that starts at byte index i, as Go decodes it (a continuation byte or an invalid
// sequence is U+FFFD). An index out of range is the Go runtime error that becomes an IndexOutOfBoundsException.
func CharAt(s string, i int) rune {
	if b := s[i]; b < utf8.RuneSelf {
		return rune(b)
	}
	r, _ := utf8.DecodeRuneInString(s[i:])
	return r
}

// Bytes is Kotlin's String.bytes: the UTF-8 bytes as signed Bytes.
func Bytes(s string) []int8 {
	out := make([]int8, len(s))
	for i := 0; i < len(s); i++ {
		out[i] = int8(s[i])
	}
	return out
}

func numberFormatError(s string) rt.Throwable {
	return rt.NewNumberFormatException(rt.Ptr("For input string: \""+s+"\""), nil)
}
