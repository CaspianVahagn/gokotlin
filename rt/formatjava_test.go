package rt

import (
	"math"
	"testing"
)

// The expected texts are those of JVM Kotlin's "%.Nf".format(x) and "%.Ne".format(x) with Locale.ROOT (JDK 25).
func TestFormatFixedAndExp(t *testing.T) {
	tests := []struct {
		x          float64
		precision  int
		fixed, sci string
	}{
		{0, 2, "0.00", "0.00e+00"},
		{math.Copysign(0, -1), 2, "-0.00", "-0.00e+00"},
		{-0.001, 2, "-0.00", "-1.00e-03"},
		{0.5, 0, "1", "5e-01"},
		{2.5, 0, "3", "3e+00"},
		{0.125, 2, "0.13", "1.25e-01"},
		{1.005, 2, "1.01", "1.01e+00"},
		{-1.005, 2, "-1.01", "-1.01e+00"},
		{2.675, 2, "2.68", "2.68e+00"},
		{9.995, 2, "10.00", "1.00e+01"},
		{0.0049999, 2, "0.00", "5.00e-03"},
		{0.005, 2, "0.01", "5.00e-03"},
		{1e21, 1, "1000000000000000000000.0", "1.0e+21"},
		{1e-7, 6, "0.000000", "1.000000e-07"},
		{4.9e-324, 6, "0.000000", "4.900000e-324"},
		{123456789.123456789, 3, "123456789.123", "1.235e+08"},
		{float64(float32(1.005)), 10, "1.0049999952", "1.0049999952e+00"},
		{math.NaN(), 2, "NaN", "NaN"},
		{math.Inf(1), 2, "Infinity", "Infinity"},
		{math.Inf(-1), 2, "-Infinity", "-Infinity"},
	}
	for _, tt := range tests {
		if got := FormatFixed(tt.x, tt.precision); got != tt.fixed {
			t.Errorf("FormatFixed(%v, %d) = %q, want %q", tt.x, tt.precision, got, tt.fixed)
		}
		if got := FormatExp(tt.x, tt.precision); got != tt.sci {
			t.Errorf("FormatExp(%v, %d) = %q, want %q", tt.x, tt.precision, got, tt.sci)
		}
	}
}

func TestFormatFlags(t *testing.T) {
	var none *float64
	tests := []struct{ got, want string }{
		{GroupDigits("123"), "123"},
		{GroupDigits("-1234567.5"), "-1,234,567.5"},
		{GroupDigits("Infinity"), "Infinity"},
		{PlusSign("1.00"), "+1.00"},
		{PlusSign("-1.00"), "-1.00"},
		{PlusSign("Infinity"), "+Infinity"},
		{PlusSign("NaN"), "NaN"},
		{PlusSign("null"), "null"},
		{ZeroPad("-1.5", 6), "-001.5"},
		{ZeroPad("+1.5", 6), "+001.5"},
		{ZeroPad("-Infinity", 11), "  -Infinity"},
		{ZeroPad("null", 6), "  null"},
		{ZeroPad("12345", 2), "12345"},
		{FormatFixedOrNull(none, 2), "nu"},
		{FormatFixedOrNull(none, 0), ""},
		{FormatExpOrNull(none, 6), "null"},
	}
	for _, tt := range tests {
		if tt.got != tt.want {
			t.Errorf("got %q, want %q", tt.got, tt.want)
		}
	}
}
