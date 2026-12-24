package rt

import "math"

// ZeroDivisor is the integer zero that Go does not see as a constant: `n / rt.ZeroDivisor()` is how a division by the constant
// zero (`n / 0`, a compile error in Go) becomes the run time `ArithmeticException` of Kotlin (Q37).
func ZeroDivisor() int { return 0 }

// Variable is its argument, as a value that Go does not see as a constant: `time.Second * time.Duration(rt.Variable(MAX))` wraps at
// run time as in Kotlin, where the constant expression is a compile error in Go.
func Variable[T any](v T) T { return v }

// DoubleToLong is Kotlin's `Double.toLong()`: it truncates toward zero, saturates at the Long range and maps NaN to 0, where a Go
// conversion of an out of range value or NaN is implementation defined (Q38).
func DoubleToLong(x float64) int64 {
	switch {
	case x != x:
		return 0
	case x >= math.MaxInt64: // 2^63, the first double above the range
		return math.MaxInt64
	case x <= math.MinInt64:
		return math.MinInt64
	}
	return int64(x)
}

// DoubleToInt is Kotlin's `Double.toInt()` for the 64 bit `Int` of the dialect (D1): the same saturation as [DoubleToLong].
func DoubleToInt(x float64) int { return int(DoubleToLong(x)) }

// DoubleToULong is Kotlin's `Double.toULong()` (and `toUInt()`, a 64 bit `UInt`, D3): it truncates toward zero, saturates at 0 and at the
// ULong range, and maps NaN to 0, where a Go conversion of an out of range value is implementation defined.
func DoubleToULong(x float64) uint64 {
	switch {
	case x != x || x <= 0:
		return 0
	case x >= math.MaxUint64: // 2^64, the first double above the range
		return math.MaxUint64
	}
	return uint64(x)
}
