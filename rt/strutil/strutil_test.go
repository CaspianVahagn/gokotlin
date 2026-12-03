package strutil

import (
	"fmt"
	"reflect"
	"testing"
	"unicode/utf8"

	"github.com/CaspianVahagn/gokotlin/rt"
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
		{"héllo", 7, '*', "**héllo"},
		{"7", 3, 'é', "éé7"},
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
		{"é", 3, '.', "é.."},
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

func TestLines(t *testing.T) {
	tests := []struct {
		name string
		in   string
		want []string
	}{
		{"empty", "", []string{""}},
		{"lf", "a\nb", []string{"a", "b"}},
		{"crlf", "a\r\nb\r\nc", []string{"a", "b", "c"}},
		{"cr", "a\rb", []string{"a", "b"}},
		{"mixed", "a\r\nb\nc\rd", []string{"a", "b", "c", "d"}},
		{"trailing", "a\r\n", []string{"a", ""}},
		{"blank lines", "a\n\n\rb", []string{"a", "", "", "b"}},
		{"cr then lf is one break only when adjacent", "a\r\r\nb", []string{"a", "", "b"}},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			if got := Lines(tt.in); !reflect.DeepEqual(got, tt.want) {
				t.Errorf("Lines(%q) = %q, want %q", tt.in, got, tt.want)
			}
		})
	}
}

func TestWhitespace(t *testing.T) {
	tests := []struct {
		r    rune
		want bool
	}{
		{' ', true}, {'\t', true}, {'\n', true}, {0x0b, true}, {'\f', true}, {'\r', true},
		{0x1c, true}, {0x1f, true}, // Kotlin only
		{0x85, false}, // Go's IsSpace only
		{0xa0, true}, {0x2007, true}, {0x2028, true}, {0x2029, true}, {0x3000, true},
		{'a', false}, {'0', false}, {0x200b, false},
	}
	for _, tt := range tests {
		if got := IsWhitespace(tt.r); got != tt.want {
			t.Errorf("IsWhitespace(%U) = %v, want %v", tt.r, got, tt.want)
		}
	}
	if got := Trim("\u00a0 x\u3000\x1f"); got != "x" {
		t.Errorf("Trim = %q", got)
	}
	if got := TrimStart("\u0085 x "); got != "\u0085 x " {
		t.Errorf("TrimStart = %q", got)
	}
	if got := TrimEnd(" x \u00a0"); got != " x" {
		t.Errorf("TrimEnd = %q", got)
	}
	if !IsBlank("") || !IsBlank(" \u00a0\t") || IsBlank(" a ") || IsNotBlank("  ") || !IsNotBlank("a") {
		t.Errorf("IsBlank / IsNotBlank")
	}
}

func TestCharAt(t *testing.T) {
	tests := []struct {
		name string
		s    string
		i    int
		want rune
	}{
		{"ascii", "abc", 1, 'b'},
		{"start of a two byte char", "héllo", 1, 'é'},
		{"continuation byte", "héllo", 2, utf8.RuneError},
		{"after it", "héllo", 3, 'l'},
		{"three byte char", "a€", 1, '€'},
		{"four byte char", "😀x", 0, '😀'},
		{"invalid byte", "\xff", 0, utf8.RuneError},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			if got := CharAt(tt.s, tt.i); got != tt.want {
				t.Errorf("CharAt(%q, %d) = %U, want %U", tt.s, tt.i, got, tt.want)
			}
		})
	}
	for _, i := range []int{3, -1} {
		func() {
			defer func() {
				if recover() == nil {
					t.Errorf("CharAt(\"abc\", %d) did not panic", i)
				}
			}()
			CharAt("abc", i)
		}()
	}
}
