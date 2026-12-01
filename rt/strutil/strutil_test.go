package strutil

import (
	"fmt"
	"testing"

	"github.com/gokotlin/gokotlin/rt"
)

func TestAtoi(t *testing.T) {
	tests := []struct {
		in   string
		want int
	}{
		{"42", 42},
		{"-7", -7},
		{"+3", 3},
	}
	for _, tt := range tests {
		if got := Atoi(tt.in); got != tt.want {
			t.Errorf("Atoi(%q) = %d, want %d", tt.in, got, tt.want)
		}
	}
}

func TestParseInt64(t *testing.T) {
	if got := ParseInt64("10000000000"); got != 10000000000 {
		t.Errorf("ParseInt64 = %d", got)
	}
}

func TestParseFloat(t *testing.T) {
	if got := ParseFloat("0.25"); got != 0.25 {
		t.Errorf("ParseFloat = %v", got)
	}
}

func TestPadStart(t *testing.T) {
	tests := []struct {
		s    string
		n    int
		c    rune
		want string
	}{
		{"7", 3, '0', "007"},
		{"abc", 2, '*', "abc"},
		{"", 2, ' ', "  "},
	}
	for _, tt := range tests {
		if got := PadStart(tt.s, tt.n, tt.c); got != tt.want {
			t.Errorf("PadStart(%q, %d, %q) = %q, want %q", tt.s, tt.n, tt.c, got, tt.want)
		}
	}
}

func TestPadEnd(t *testing.T) {
	tests := []struct {
		s    string
		n    int
		c    rune
		want string
	}{
		{"7", 3, '0', "700"},
		{"abc", 2, '*', "abc"},
	}
	for _, tt := range tests {
		if got := PadEnd(tt.s, tt.n, tt.c); got != tt.want {
			t.Errorf("PadEnd(%q, %d, %q) = %q, want %q", tt.s, tt.n, tt.c, got, tt.want)
		}
	}
}

func TestBytes(t *testing.T) {
	got := Bytes("hé")
	want := []int8{104, -61, -87}
	if fmt.Sprint(got) != fmt.Sprint(want) {
		t.Errorf("Bytes = %v, want %v", got, want)
	}
}

func TestMalformedPanics(t *testing.T) {
	tests := []struct {
		name string
		f    func()
	}{
		{"Atoi", func() { Atoi("x1") }},
		{"ParseInt64", func() { ParseInt64("") }},
		{"ParseFloat", func() { ParseFloat("abc") }},
	}
	for _, tt := range tests {
		func() {
			defer func() {
				if recover() == nil {
					t.Errorf("%s: no panic", tt.name)
				}
			}()
			tt.f()
		}()
	}
}

func TestMalformedIsNumberFormatException(t *testing.T) {
	tests := []struct {
		name string
		f    func()
		text string
	}{
		{"Atoi", func() { Atoi("x1") }, `NumberFormatException: For input string: "x1"`},
		{"ParseInt64", func() { ParseInt64("") }, `NumberFormatException: For input string: ""`},
		{"ParseFloat", func() { ParseFloat("abc") }, `NumberFormatException: For input string: "abc"`},
	}
	for _, tt := range tests {
		func() {
			defer func() {
				r := recover()
				e, ok := r.(rt.NumberFormatException)
				if !ok {
					t.Errorf("%s: panic value %T is not a NumberFormatException", tt.name, r)
					return
				}
				if !rt.Is[rt.IllegalArgumentException](e) {
					t.Errorf("%s: NumberFormatException is not an IllegalArgumentException", tt.name)
				}
				if got := e.Error(); got != tt.text {
					t.Errorf("%s: Error() = %q, want %q", tt.name, got, tt.text)
				}
			}()
			tt.f()
		}()
	}
}

func TestAtoiOrNil(t *testing.T) {
	seven := 7
	tests := []struct {
		in   string
		want *int
	}{
		{"7", &seven},
		{"x7", nil},
		{"", nil},
		{"7.5", nil},
		{"99999999999999999999", nil},
	}
	for _, tt := range tests {
		got := AtoiOrNil(tt.in)
		if (got == nil) != (tt.want == nil) || (got != nil && *got != *tt.want) {
			t.Errorf("AtoiOrNil(%q) = %v, want %v", tt.in, got, tt.want)
		}
	}
}

func TestParseFloatOrNil(t *testing.T) {
	half := 0.5
	tests := []struct {
		in   string
		want *float64
	}{
		{"0.5", &half},
		{"abc", nil},
		{"", nil},
	}
	for _, tt := range tests {
		got := ParseFloatOrNil(tt.in)
		if (got == nil) != (tt.want == nil) || (got != nil && *got != *tt.want) {
			t.Errorf("ParseFloatOrNil(%q) = %v, want %v", tt.in, got, tt.want)
		}
	}
}
