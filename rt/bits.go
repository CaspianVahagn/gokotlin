package rt

import "math/bits"

// The bit functions of an Int and a Long (both 64 bit). Functions, not expressions: Go rejects uint64 of a negative constant.

// CountOneBits is Kotlin's `x.countOneBits()`.
func CountOneBits[T ~int | ~int64](x T) int { return bits.OnesCount64(uint64(x)) }

// CountTrailingZeroBits is Kotlin's `x.countTrailingZeroBits()`.
func CountTrailingZeroBits[T ~int | ~int64](x T) int { return bits.TrailingZeros64(uint64(x)) }

// CountLeadingZeroBits is Kotlin's `x.countLeadingZeroBits()`.
func CountLeadingZeroBits[T ~int | ~int64](x T) int { return bits.LeadingZeros64(uint64(x)) }

// TakeHighestOneBit is Kotlin's `x.takeHighestOneBit()`: the highest 1 bit alone, 0 for 0.
func TakeHighestOneBit[T ~int | ~int64](x T) T {
	if x == 0 {
		return 0
	}
	return T(uint64(1) << (bits.Len64(uint64(x)) - 1))
}

// TakeLowestOneBit is Kotlin's `x.takeLowestOneBit()`.
func TakeLowestOneBit[T ~int | ~int64](x T) T { return x & -x }
