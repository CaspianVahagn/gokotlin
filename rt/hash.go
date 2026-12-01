package rt

import (
	"math"
	"unicode/utf16"
)

// The hash helpers of the generated hashCode of a data class (S3-02). Kotlin's hashCode of a value is a 32-bit int; a Go int holds it
// without the sign of the Kotlin Int, so every helper returns the 32-bit value sign-extended. The values are Kotlin's (Java's) hashes so that
// the output of a program does not depend on the Go representation, though D21 does not promise them.

// HashInt is `x.hashCode()` of an Int: the value itself, wrapped to 32 bits.
func HashInt(v int) int { return int(int32(v)) }

// HashLong is `x.hashCode()` of a Long: `(x xor (x ushr 32)).toInt()`.
func HashLong(v int64) int { return int(int32(v ^ int64(uint64(v)>>32))) }

// HashChar is `c.hashCode()` of a Char: its code.
func HashChar(c rune) int { return int(c) }

// HashBool is `b.hashCode()` of a Boolean: 1231 for true, 1237 for false (Java's constants).
func HashBool(b bool) int {
	if b {
		return 1231
	}
	return 1237
}

// HashDouble is `d.hashCode()` of a Double: the bits of the value (every NaN has the canonical bits, as in Kotlin), folded to 32 bits.
func HashDouble(d float64) int {
	bits := math.Float64bits(d)
	if d != d {
		bits = 0x7ff8000000000000 // the canonical NaN
	}
	return int(int32(bits ^ bits>>32))
}

// HashFloat is `f.hashCode()` of a Float: the bits of the value (the canonical NaN included).
func HashFloat(f float32) int {
	bits := math.Float32bits(f)
	if f != f {
		bits = 0x7fc00000
	}
	return int(int32(bits))
}

// HashString is `s.hashCode()` of a String: Java's hash over the UTF-16 code units, `s[0]*31^(n-1) + ... + s[n-1]` in 32-bit arithmetic.
func HashString(s string) int {
	var h int32
	for _, u := range utf16.Encode([]rune(s)) {
		h = 31*h + int32(u)
	}
	return int(h)
}

// HashCombine is the step of a hash over several fields (`31 * result + h`, the combination of Kotlin's data classes), in 32-bit arithmetic.
func HashCombine(result, h int) int { return int(int32(31*int32(result) + int32(h))) }
