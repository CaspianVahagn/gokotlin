// Package strutil holds the String conversions of the gokotlin stdlib that have no one-line Go mapping (S2-07).
//
// Lengths are byte lengths (D7). A malformed number panics with a Kotlin NumberFormatException (S4-08).
package strutil

import (
	"strconv"
	"strings"

	"github.com/gokotlin/gokotlin/rt"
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

// PadStart is Kotlin's String.padStart: s after as many copies of c as are needed to reach n bytes.
// The fill is repeated bytes of c, so a padding character that is not ASCII overshoots n.
func PadStart(s string, n int, c rune) string {
	need := n - len(s)
	if need <= 0 {
		return s
	}
	return strings.Repeat(string(c), need) + s
}

// PadEnd is Kotlin's String.padEnd, see PadStart.
func PadEnd(s string, n int, c rune) string {
	need := n - len(s)
	if need <= 0 {
		return s
	}
	return s + strings.Repeat(string(c), need)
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
