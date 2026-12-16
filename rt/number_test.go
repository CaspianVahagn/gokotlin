package rt

import (
	"math"
	"testing"
)

type numberEnum int

func TestIsNumber(t *testing.T) {
	tests := []struct {
		name string
		x    any
		want bool
	}{
		{"byte", int8(1), true},
		{"short", int16(2), true},
		{"int", 3, true},
		{"long", int64(4), true},
		{"float", float32(5.5), true},
		{"double", 6.5, true},
		{"char", 'c', false},
		{"string", "7", false},
		{"bool", true, false},
		{"unsigned", uint(8), false},
		{"ubyte", uint8(9), false},
		{"named int (enum, value class)", numberEnum(1), false},
		{"box", new(int), false},
		{"null", nil, false},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := IsNumber(tc.x); got != tc.want {
				t.Fatalf("IsNumber(%#v) = %v, want %v", tc.x, got, tc.want)
			}
			if got := IsNumberOrNil(tc.x); got != (tc.want || tc.x == nil) {
				t.Fatalf("IsNumberOrNil(%#v) = %v", tc.x, got)
			}
			got := AsNumberOrNil(tc.x)
			if tc.want && got != tc.x || !tc.want && got != nil {
				t.Fatalf("AsNumberOrNil(%#v) = %#v", tc.x, got)
			}
		})
	}
}

func TestAsNumber(t *testing.T) {
	tests := []struct {
		name  string
		f     func()
		panic string
	}{
		{"int", func() { _ = AsNumber(3) }, ""},
		{"double", func() { _ = AsNumber(2.5) }, ""},
		{"string", func() { _ = AsNumber("x") }, "ClassCastException: string cannot be cast to kotlin.Number"},
		{"char", func() { _ = AsNumber('c') }, "ClassCastException: int32 cannot be cast to kotlin.Number"},
		{"null", func() { _ = AsNumber(nil) }, "NullPointerException: null cannot be cast to non-null type kotlin.Number"},
		{"nullable cast of null", func() { _ = AsNumberOrNilCast(nil) }, ""},
		{"nullable cast of a long", func() { _ = AsNumberOrNilCast(int64(1)) }, ""},
		{"nullable cast of a string", func() { _ = AsNumberOrNilCast("x") }, "ClassCastException: string cannot be cast to kotlin.Number"},
		{"member of a non-number", func() { _ = NumberToInt("x") }, "ClassCastException: string cannot be cast to kotlin.Number"},
		{"member of null", func() { _ = NumberToDouble(nil) }, "NullPointerException: null cannot be cast to non-null type kotlin.Number"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := mustPanicWith(tc.f); got != tc.panic {
				t.Fatalf("panic %q, want %q", got, tc.panic)
			}
		})
	}
}

func TestNumberConversions(t *testing.T) {
	type want struct {
		b int8
		s int16
		i int
		l int64
		f float32
		d float64
	}
	tests := []struct {
		name string
		x    any
		want want
	}{
		{"byte", int8(-1), want{-1, -1, -1, -1, -1, -1}},
		{"short", int16(300), want{44, 300, 300, 300, 300, 300}},
		{"int", 70000, want{112, 4464, 70000, 70000, 70000, 70000}},
		{"long", int64(1) << 40, want{0, 0, 1 << 40, 1 << 40, 1 << 40, 1 << 40}},
		{"long max", int64(math.MaxInt64), want{-1, -1, math.MaxInt64, math.MaxInt64, float32(math.MaxInt64), float64(math.MaxInt64)}},
		{"float", float32(-3.5), want{-3, -3, -3, -3, -3.5, -3.5}},
		{"double", 2.75, want{2, 2, 2, 2, 2.75, 2.75}},
		{"double through int", 1e10, want{0, -7168, 1e10, 1e10, 1e10, 1e10}},
		{"double above long", 1e300, want{-1, -1, math.MaxInt64, math.MaxInt64, float32(math.Inf(1)), 1e300}},
		{"double below long", -1e300, want{0, 0, math.MinInt64, math.MinInt64, float32(math.Inf(-1)), -1e300}},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			got := want{NumberToByte(tc.x), NumberToShort(tc.x), NumberToInt(tc.x), NumberToLong(tc.x), NumberToFloat(tc.x), NumberToDouble(tc.x)}
			if got != tc.want {
				t.Fatalf("conversions of %#v = %+v, want %+v", tc.x, got, tc.want)
			}
		})
	}
	nan := math.NaN()
	if NumberToInt(nan) != 0 || NumberToLong(float32(nan)) != 0 || NumberToByte(nan) != 0 || !math.IsNaN(NumberToDouble(nan)) || !math.IsNaN(float64(NumberToFloat(nan))) {
		t.Fatalf("NaN: Kotlin's toInt / toLong / toByte are 0, toDouble / toFloat NaN")
	}
}
