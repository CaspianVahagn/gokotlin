package rt

import "cmp"

// CheckRange is the test of `x.coerceIn(minimum, maximum)` for `Int`, `Long` and `Double` (P-474, ADR-0059): a maximum below the minimum is an empty range, an
// IllegalArgumentException with Kotlin's message. A NaN limit is below nothing, so it passes, as in Kotlin.
func CheckRange[T cmp.Ordered](minimum, maximum T) {
	if minimum > maximum {
		emptyRange(minimum, maximum)
	}
}

// CheckRangeOf is CheckRange for any `Comparable`, in the order of its compareTo (Compare).
func CheckRangeOf[T any](minimum, maximum T) {
	if Compare(minimum, maximum) > 0 {
		emptyRange(minimum, maximum)
	}
}

// emptyRange is apart from the two checks, which Go can inline.
func emptyRange(minimum, maximum any) {
	panic(NewIllegalArgumentException(Ptr("Cannot coerce value to an empty range: maximum "+ToString(maximum)+" is less than minimum "+ToString(minimum)+"."), nil))
}
