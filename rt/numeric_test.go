package rt

import (
	"math"
	"testing"
)

func TestDoubleToLong(t *testing.T) {
	nan := math.NaN()
	tests := []struct {
		name string
		in   float64
		want int64
	}{
		{"fraction", 3.9, 3},
		{"negative fraction", -3.9, -3},
		{"nan", nan, 0},
		{"+inf", math.Inf(1), math.MaxInt64},
		{"-inf", math.Inf(-1), math.MinInt64},
		{"2^63", 9223372036854775808.0, math.MaxInt64},
		{"-2^63", -9223372036854775808.0, math.MinInt64},
		{"large", 1e30, math.MaxInt64},
		{"-large", -1e30, math.MinInt64},
		{"just below 2^63", 9223372036854774784.0, 9223372036854774784},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := DoubleToLong(tc.in); got != tc.want {
				t.Errorf("DoubleToLong(%v) = %d, want %d", tc.in, got, tc.want)
			}
			if got := DoubleToInt(tc.in); int64(got) != tc.want {
				t.Errorf("DoubleToInt(%v) = %d, want %d", tc.in, got, tc.want)
			}
		})
	}
}

func TestDoubleToULong(t *testing.T) {
	tests := []struct {
		name string
		in   float64
		want uint64
	}{
		{"fraction", 3.9, 3},
		{"negative", -3.9, 0},
		{"negative zero", math.Copysign(0, -1), 0},
		{"nan", math.NaN(), 0},
		{"+inf", math.Inf(1), math.MaxUint64},
		{"-inf", math.Inf(-1), 0},
		{"2^63", 9223372036854775808.0, 1 << 63},
		{"2^64", 18446744073709551616.0, math.MaxUint64},
		{"large", 1e30, math.MaxUint64},
		{"just below 2^64", 18446744073709549568.0, 18446744073709549568},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := DoubleToULong(tc.in); got != tc.want {
				t.Errorf("DoubleToULong(%v) = %d, want %d", tc.in, got, tc.want)
			}
		})
	}
}

func TestZeroDivisor(t *testing.T) {
	err := TryErr(func() { _ = 1 / ZeroDivisor() })
	if err == nil {
		t.Fatal("division by ZeroDivisor did not fail")
	}
}
