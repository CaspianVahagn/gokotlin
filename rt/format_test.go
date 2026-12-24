package rt

import (
	"math"
	"testing"
)

func TestFormatDouble(t *testing.T) {
	cases := []struct {
		in   float64
		want string
	}{
		{0, "0.0"},
		{math.Copysign(0, -1), "-0.0"},
		{1, "1.0"},
		{-1, "-1.0"},
		{5, "5.0"},
		{1.5, "1.5"},
		{0.1, "0.1"},
		{0.5, "0.5"},
		{100, "100.0"},
		{123456.789, "123456.789"},
		{1234567, "1234567.0"},
		{9999999, "9999999.0"},
		{1e7, "1.0E7"},
		{1.5e7, "1.5E7"},
		{12345678, "1.2345678E7"},
		{1e10, "1.0E10"},
		{1e100, "1.0E100"},
		{0.001, "0.001"},
		{0.0012, "0.0012"},
		{0.00099, "9.9E-4"},
		{1e-4, "1.0E-4"},
		{1.234e-5, "1.234E-5"},
		{1e-300, "1.0E-300"},
		{math.MaxFloat64, "1.7976931348623157E308"},
		{math.SmallestNonzeroFloat64, "4.9E-324"},
		{-math.SmallestNonzeroFloat64, "-4.9E-324"},
		{-0x1p-1073, "-9.9E-324"},
		{-2e-3, "-0.002"},
		{math.Pi, "3.141592653589793"},
		{math.NaN(), "NaN"},
		{math.Inf(1), "Infinity"},
		{math.Inf(-1), "-Infinity"},
	}
	for _, c := range cases {
		if got := FormatDouble(c.in); got != c.want {
			t.Errorf("FormatDouble(%v) = %q, want %q", c.in, got, c.want)
		}
	}
}

func TestFormatDoubleRounding(t *testing.T) {
	a, b := 0.1, 0.2
	if got, want := FormatDouble(a+b), "0.30000000000000004"; got != want {
		t.Errorf("FormatDouble(0.1+0.2) = %q, want %q", got, want)
	}
}

func TestFormatFloat(t *testing.T) {
	cases := []struct {
		in   float32
		want string
	}{
		{0, "0.0"},
		{1, "1.0"},
		{1.5, "1.5"},
		{0.1, "0.1"},
		{3.14, "3.14"},
		{1e10, "1.0E10"},
		{16777216, "1.6777216E7"},
		{math.SmallestNonzeroFloat32, "1.4E-45"},
		{-math.SmallestNonzeroFloat32, "-1.4E-45"},
		{float32(math.Inf(1)), "Infinity"},
		{float32(math.NaN()), "NaN"},
	}
	for _, c := range cases {
		if got := FormatFloat(c.in); got != c.want {
			t.Errorf("FormatFloat(%v) = %q, want %q", c.in, got, c.want)
		}
	}
}
