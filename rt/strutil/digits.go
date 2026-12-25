package strutil

import (
	"strconv"
	"unicode"

	"github.com/CaspianVahagn/gokotlin/rt"
)

// The digits of a Char (P-501), as Kotlin/JVM reads them: the decimal digits of every script and, for a radix above 10, the letters a-z, also
// their fullwidth forms.

// digitValue is the value of the digit c, or -1.
func digitValue(c rune) int {
	switch {
	case '0' <= c && c <= '9':
		return int(c - '0')
	case 'a' <= c && c <= 'z':
		return int(c-'a') + 10
	case 'A' <= c && c <= 'Z':
		return int(c-'A') + 10
	case c >= 0xFF21 && c <= 0xFF3A:
		return int(c-0xFF21) + 10
	case c >= 0xFF41 && c <= 0xFF5A:
		return int(c-0xFF41) + 10
	case c < 0x80 || !unicode.IsDigit(c):
		return -1
	}
	// every run of decimal digits of Unicode starts at a zero and has ten of them per script, one run after the other
	zero := c
	for unicode.IsDigit(zero - 1) {
		zero--
	}
	return int(c-zero) % 10
}

// DigitToIntOrNil is Kotlin's Char.digitToIntOrNull: the box of the value of a decimal digit, or nil.
func DigitToIntOrNil(c rune) *int { return DigitToIntOrNilRadix(c, 10) }

// DigitToIntOrNilRadix is Kotlin's Char.digitToIntOrNull(radix).
func DigitToIntOrNilRadix(c rune, radix int) *int {
	checkRadix(radix)
	if v := digitValue(c); v >= 0 && v < radix {
		return &v
	}
	return nil
}

// DigitToInt is Kotlin's Char.digitToInt: an IllegalArgumentException when c is no decimal digit.
func DigitToInt(c rune) int {
	if v := digitValue(c); v >= 0 && v < 10 {
		return v
	}
	panic(rt.NewIllegalArgumentException(rt.Ptr("Char "+string(c)+" is not a decimal digit"), nil))
}

// DigitToIntRadix is Kotlin's Char.digitToInt(radix).
func DigitToIntRadix(c rune, radix int) int {
	if v := DigitToIntOrNilRadix(c, radix); v != nil {
		return *v
	}
	panic(rt.NewIllegalArgumentException(rt.Ptr("Char "+string(c)+" is not a digit in the given radix="+strconv.Itoa(radix)), nil))
}

// DigitToChar is Kotlin's Int.digitToChar: the Char of a decimal digit.
func DigitToChar(n int) rune {
	if n >= 0 && n <= 9 {
		return rune('0' + n)
	}
	panic(rt.NewIllegalArgumentException(rt.Ptr("Int "+strconv.Itoa(n)+" is not a decimal digit"), nil))
}

// DigitToCharRadix is Kotlin's Int.digitToChar(radix): upper case letters above 9.
func DigitToCharRadix(n, radix int) rune {
	if radix < 2 || radix > 36 {
		panic(rt.NewIllegalArgumentException(rt.Ptr("Invalid radix: "+strconv.Itoa(radix)+". Valid radix values are in range 2..36"), nil))
	}
	switch {
	case n < 0 || n >= radix:
		panic(rt.NewIllegalArgumentException(rt.Ptr("Digit "+strconv.Itoa(n)+" does not represent a valid digit in radix "+strconv.Itoa(radix)), nil))
	case n < 10:
		return rune('0' + n)
	}
	return rune('A' + n - 10)
}

// CharOf is Kotlin's Char(code): an IllegalArgumentException outside 0 .. 0x10FFFF (a Char is a code point here).
func CharOf(code int) rune {
	if code < 0 || code > unicode.MaxRune {
		panic(rt.NewIllegalArgumentException(rt.Ptr("Invalid Char code: "+strconv.Itoa(code)), nil))
	}
	return rune(code)
}
