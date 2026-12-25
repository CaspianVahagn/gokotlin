package rt

import (
	"math"
	"testing"
	"time"
)

func TestDurationOf(t *testing.T) {
	tests := []struct {
		name string
		x    float64
		unit time.Duration
		want time.Duration
	}{
		{"fraction", 1.2, time.Second, 1200 * time.Millisecond},
		{"half up", 1.5, time.Nanosecond, 2},
		{"negative half up", -1.5, time.Nanosecond, -1},
		{"just below half", 0.49999999999999994, time.Nanosecond, 0},
		{"infinite", math.Inf(1), time.Second, math.MaxInt64},
		{"negative infinite", math.Inf(-1), time.Second, math.MinInt64},
		{"too large", 1e30, time.Hour, math.MaxInt64},
	}
	for _, tt := range tests {
		if got := DurationOf(tt.x, tt.unit); got != tt.want {
			t.Errorf("%s: DurationOf(%v, %v) = %d, want %d", tt.name, tt.x, tt.unit, got, tt.want)
		}
	}
}

func TestDurationOfNaN(t *testing.T) {
	defer func() {
		if _, ok := recover().(IllegalArgumentException); !ok {
			t.Error("NaN does not throw IllegalArgumentException")
		}
	}()
	DurationOf(math.NaN(), time.Second)
}
