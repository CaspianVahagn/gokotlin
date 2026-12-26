package rt

import (
	"math"
	"testing"
)

func TestBits(t *testing.T) {
	tests := []struct {
		x                       int64
		ones, trailing, leading int
		highest, lowest         int64
	}{
		{0, 0, 64, 64, 0, 0},
		{5, 2, 0, 61, 4, 1},
		{8, 1, 3, 60, 8, 8},
		{-1, 64, 0, 0, math.MinInt64, 1},
		{math.MinInt64, 1, 63, 0, math.MinInt64, math.MinInt64},
	}
	for _, c := range tests {
		if CountOneBits(c.x) != c.ones || CountTrailingZeroBits(c.x) != c.trailing || CountLeadingZeroBits(c.x) != c.leading ||
			TakeHighestOneBit(c.x) != c.highest || TakeLowestOneBit(c.x) != c.lowest {
			t.Errorf("bits of %d", c.x)
		}
	}
}

func TestRoundToLong(t *testing.T) {
	tests := []struct {
		x    float64
		want int64
	}{
		{2.5, 3}, {-2.5, -2}, {0.5, 1}, {-0.5, 0}, {5.5, 6}, {0.49999999999999994, 0},
		{math.Inf(1), math.MaxInt64}, {math.Inf(-1), math.MinInt64}, {1e30, math.MaxInt64},
	}
	for _, c := range tests {
		if got := RoundToLong(c.x); got != c.want {
			t.Errorf("RoundToLong(%v) = %d, want %d", c.x, got, c.want)
		}
	}
	defer func() {
		if recover() == nil {
			t.Error("RoundToLong(NaN) did not panic")
		}
	}()
	RoundToLong(math.NaN())
}
