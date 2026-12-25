package rt

import (
	"math"
	"time"
)

// DurationOf is `x.seconds` and its siblings of a `Double` (P-541): x times unit, rounded to whole nanoseconds, half up, as `kotlin.time` rounds. NaN throws
// Kotlin's IllegalArgumentException. A value that a time.Duration cannot hold (about 292 years, and the infinities) is the largest or smallest Duration.
func DurationOf(x float64, unit time.Duration) time.Duration {
	ns := x * float64(unit)
	switch {
	case math.IsNaN(ns):
		message := "Duration value cannot be NaN."
		panic(NewIllegalArgumentException(&message, nil))
	case ns >= math.MaxInt64:
		return math.MaxInt64
	case ns <= math.MinInt64:
		return math.MinInt64
	}
	whole := math.Floor(ns)
	if ns-whole >= 0.5 {
		whole++
	}
	return time.Duration(whole)
}
