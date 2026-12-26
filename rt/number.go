package rt

import (
	"fmt"
	"math"
)

// Kotlin's `Number` (P-352) is an `any` that holds the value of one of its subclasses: an int8 (Byte), int16 (Short), int (Int), int64 (Long),
// float32 (Float) or float64 (Double). A rune (Char), an unsigned integer and a value class are no Number, as in Kotlin.

const numberType = "kotlin.Number"

// IsNumber is Kotlin's `x is Number`: whether x holds a Byte, Short, Int, Long, Float or Double. The nil interface (null) is no Number.
func IsNumber(x any) bool {
	switch x.(type) {
	case int8, int16, int, int64, float32, float64:
		return true
	}
	return false
}

// IsNumberOrNil is Kotlin's `x is Number?`: true for null, else IsNumber.
func IsNumberOrNil(x any) bool { return x == nil || IsNumber(x) }

// AsNumber is Kotlin's `x as Number`: x when it is a Number, the NullPointerException of As for null, a ClassCastException for anything else.
func AsNumber(x any) any {
	if !IsNumber(x) {
		notNumber(x)
	}
	return x
}

// AsNumberOrNil is Kotlin's `x as? Number`: x when it is a Number, else nil (null).
func AsNumberOrNil(x any) any {
	if !IsNumber(x) {
		return nil
	}
	return x
}

// AsNumberOrNilCast is Kotlin's `x as Number?`: nil for null, x when it is a Number, a ClassCastException for anything else.
func AsNumberOrNilCast(x any) any {
	if x == nil {
		return nil
	}
	return AsNumber(x)
}

// notNumber panics as a failed `x as Number` (As): a NullPointerException for null, a ClassCastException for a value of any other type.
func notNumber(x any) {
	if x == nil {
		m := "null cannot be cast to non-null type " + numberType
		panic(NewNullPointerException(&m, nil))
	}
	panic(CCE(fmt.Sprintf("%T", x), numberType))
}

// NumberToByte is Kotlin's `Number.toByte()`: the low 8 bits of an integer; a Float or Double goes through NumberToInt, as `Double.toByte()` does.
func NumberToByte(x any) int8 {
	switch v := x.(type) {
	case float32, float64:
		return int8(NumberToInt(v))
	}
	return int8(NumberToLong(x))
}

// NumberToShort is Kotlin's `Number.toShort()`: the low 16 bits of an integer; a Float or Double goes through NumberToInt, as `Double.toShort()` does.
func NumberToShort(x any) int16 {
	switch v := x.(type) {
	case float32, float64:
		return int16(NumberToInt(v))
	}
	return int16(NumberToLong(x))
}

// NumberToInt is Kotlin's `Number.toInt()` for the 64 bit Int of the dialect (D1): an integer as it is (widened), a Float or Double truncated toward
// zero with the saturation and NaN rule of DoubleToInt.
func NumberToInt(x any) int { return int(NumberToLong(x)) }

// NumberToLong is Kotlin's `Number.toLong()`: an integer widened, a Float or Double truncated toward zero with the saturation and NaN rule of DoubleToLong.
func NumberToLong(x any) int64 {
	switch v := x.(type) {
	case int8:
		return int64(v)
	case int16:
		return int64(v)
	case int:
		return int64(v)
	case int64:
		return v
	case float32:
		return DoubleToLong(float64(v))
	case float64:
		return DoubleToLong(v)
	}
	notNumber(x)
	return 0
}

// NumberToFloat is Kotlin's `Number.toFloat()`: the nearest float32.
func NumberToFloat(x any) float32 {
	switch v := x.(type) {
	case float32:
		return v
	case float64:
		return float32(v)
	}
	return float32(NumberToLong(x))
}

// NumberToDouble is Kotlin's `Number.toDouble()`: the nearest float64 (exact for a Float and for an integer up to 2^53).
func NumberToDouble(x any) float64 {
	switch v := x.(type) {
	case float32:
		return float64(v)
	case float64:
		return v
	}
	return float64(NumberToLong(x))
}

// RoundToLong is Kotlin's `x.roundToLong()`: the nearest integer, a tie goes up (towards positive infinity), the bounds of int64 for a value outside of
// them; NaN panics with an IllegalArgumentException.
func RoundToLong(x float64) int64 {
	switch {
	case math.IsNaN(x):
		panic(NewIllegalArgumentException(Ptr("Cannot round NaN value."), nil))
	case x >= math.MaxInt64:
		return math.MaxInt64
	case x <= math.MinInt64:
		return math.MinInt64
	}
	f := math.Floor(x)
	if x-f >= 0.5 {
		f++
	}
	return int64(f)
}

// RoundToInt is Kotlin's `x.roundToInt()`; Int is 64 bit.
func RoundToInt(x float64) int {
	return int(RoundToLong(x))
}

// LogBase is Kotlin's `log(x, base)`: NaN for a base that is 1 or not positive.
func LogBase(x, base float64) float64 {
	if base <= 0 || base == 1 {
		return math.NaN()
	}
	return math.Log(x) / math.Log(base)
}
