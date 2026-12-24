package rt

import (
	"math"
	"testing"
)

type rangeLevel struct{ n int }

func (l *rangeLevel) CompareTo(o *rangeLevel) int { return l.n - o.n }
func (l *rangeLevel) String() string              { return "L" + ToString(l.n) }

func TestCheckRange(t *testing.T) {
	message := func(maximum, minimum string) string {
		return "Cannot coerce value to an empty range: maximum " + maximum + " is less than minimum " + minimum + "."
	}
	tests := []struct {
		name  string
		check func()
		want  string // "" for no exception
	}{
		{"int", func() { CheckRange(5, 3) }, message("3", "5")},
		{"int equal", func() { CheckRange(5, 5) }, ""},
		{"long", func() { CheckRange[int64](5, -3) }, message("-3", "5")},
		{"double", func() { CheckRange(5.0, 3.5) }, message("3.5", "5.0")},
		{"double whole", func() { CheckRange[float64](5, 3) }, message("3.0", "5.0")},
		{"double NaN minimum", func() { CheckRange(math.NaN(), 3.0) }, ""},
		{"double NaN maximum", func() { CheckRange(5.0, math.NaN()) }, ""},
		{"string", func() { CheckRangeOf("h", "c") }, message("c", "h")},
		{"class", func() { CheckRangeOf(&rangeLevel{5}, &rangeLevel{1}) }, message("L1", "L5")},
		{"class in order", func() { CheckRangeOf(&rangeLevel{1}, &rangeLevel{5}) }, ""},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			got := ""
			func() {
				defer func() {
					if r := recover(); r != nil {
						got = *r.(IllegalArgumentException).Message()
					}
				}()
				tt.check()
			}()
			if got != tt.want {
				t.Errorf("got %q, want %q", got, tt.want)
			}
		})
	}
}
