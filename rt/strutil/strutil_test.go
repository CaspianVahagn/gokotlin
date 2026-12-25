package strutil

import (
	"fmt"
	"math"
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

func TestParseFloatRange(t *testing.T) {
	tests := []struct {
		in   string
		want float64
	}{
		{"0.25", 0.25},
		{"-2.5", -2.5},
		{"1e400", math.Inf(1)},
		{"-1e400", math.Inf(-1)},
		{"1e-400", 0},
	}
	for _, tt := range tests {
		if got := ParseFloat(tt.in); got != tt.want {
			t.Errorf("ParseFloat(%q) = %v, want %v", tt.in, got, tt.want)
		}
		got := ParseFloatOrNil(tt.in)
		if got == nil || *got != tt.want {
			t.Errorf("ParseFloatOrNil(%q) = %v, want %v", tt.in, got, tt.want)
		}
	}
}

func TestParseFloatOrNilBadInput(t *testing.T) {
	for _, in := range []string{"x", "", "1.2.3", "abc"} {
		if got := ParseFloatOrNil(in); got != nil {
			t.Errorf("ParseFloatOrNil(%q) = %v, want nil", in, *got)
		}
	}
}

func TestParseFloatBadInputPanics(t *testing.T) {
	for _, in := range []string{"x", "", "1.2.3"} {
		func() {
			defer func() {
				e, ok := recover().(rt.NumberFormatException)
				if !ok {
					t.Errorf("ParseFloat(%q): not a NumberFormatException", in)
					return
				}
				if want := `For input string: "` + in + `"`; e.Message() == nil || *e.Message() != want {
					t.Errorf("ParseFloat(%q) message = %v, want %q", in, e.Message(), want)
				}
			}()
			ParseFloat(in)
		}()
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

func TestParseInt64OrNil(t *testing.T) {
	tests := []struct {
		in   string
		want int64
		ok   bool
	}{
		{"12", 12, true},
		{"-12", -12, true},
		{"+12", 12, true},
		{"9999999999", 9999999999, true},
		{"9223372036854775807", 9223372036854775807, true},
		{"-9223372036854775808", -9223372036854775808, true},
		{"9223372036854775808", 0, false},
		{"x", 0, false},
		{"", 0, false},
		{"-", 0, false},
		{"1_0", 0, false},
		{"0x10", 0, false},
		{" 1", 0, false},
		{"1.5", 0, false},
	}
	for _, tt := range tests {
		got := ParseInt64OrNil(tt.in)
		if (got != nil) != tt.ok || (got != nil && *got != tt.want) {
			t.Errorf("ParseInt64OrNil(%q) = %v, want %d (ok %v)", tt.in, got, tt.want, tt.ok)
		}
	}
}

func TestParseInt64OrNilRadix(t *testing.T) {
	tests := []struct {
		s     string
		radix int
		want  int64
		ok    bool
	}{
		{"ff", 16, 255, true},
		{"-FF", 16, -255, true},
		{"7fffffffffffffff", 16, 9223372036854775807, true},
		{"8000000000000000", 16, 0, false},
		{"zz", 36, 1295, true},
		{"12", 2, 0, false},
		{"", 10, 0, false},
		{"1_0", 10, 0, false},
	}
	for _, tt := range tests {
		got := ParseInt64OrNilRadix(tt.s, tt.radix)
		if (got != nil) != tt.ok || (got != nil && *got != tt.want) {
			t.Errorf("ParseInt64OrNilRadix(%q, %d) = %v", tt.s, tt.radix, got)
		}
	}
	for _, radix := range []int{1, 37, 0, -2} {
		func() {
			defer func() {
				if r := recover(); r == nil {
					t.Errorf("radix %d did not panic", radix)
				}
			}()
			ParseInt64OrNilRadix("1", radix)
		}()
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

func TestParseFloat32(t *testing.T) {
	tests := []struct {
		in   string
		want float32
	}{
		{"0.5", 0.5},
		{"-2.25", -2.25},
		{"1e40", float32(math.Inf(1))},
		{"-1e40", float32(math.Inf(-1))},
		{"1e-50", 0},
	}
	for _, tt := range tests {
		if got := ParseFloat32(tt.in); got != tt.want {
			t.Errorf("ParseFloat32(%q) = %v, want %v", tt.in, got, tt.want)
		}
	}
}

func TestParseFloat32OrNil(t *testing.T) {
	half := float32(0.5)
	tests := []struct {
		in   string
		want *float32
	}{
		{"0.5", &half},
		{"1e40", ptr32(float32(math.Inf(1)))},
		{"x", nil},
		{"", nil},
	}
	for _, tt := range tests {
		got := ParseFloat32OrNil(tt.in)
		if (got == nil) != (tt.want == nil) || (got != nil && *got != *tt.want) {
			t.Errorf("ParseFloat32OrNil(%q) = %v, want %v", tt.in, got, tt.want)
		}
	}
}

func ptr32(f float32) *float32 { return &f }

func TestLastIndexFrom(t *testing.T) {
	tests := []struct {
		s, sub string
		start  int
		want   int
	}{
		{"abcabc", "b", 5, 4},
		{"abcabc", "b", 3, 1},
		{"abcabc", "b", 0, -1},
		{"abcabc", "b", -1, -1},
		{"abcabc", "b", 100, 4},
		{"abc", "", 1, 1},
		{"", "a", 0, -1},
	}
	for _, tt := range tests {
		if got := LastIndexFrom(tt.s, tt.sub, tt.start); got != tt.want {
			t.Errorf("LastIndexFrom(%q, %q, %d) = %d, want %d", tt.s, tt.sub, tt.start, got, tt.want)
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

func TestIndexFrom(t *testing.T) {
	tests := []struct {
		s, sub string
		start  int
		want   int
	}{
		{"abcabc", "b", 2, 4},
		{"abcabc", "b", 5, -1},
		{"abcabc", "b", -3, 1},
		{"abc", "", 5, 3},
		{"abc", "a", 5, -1},
		{"", "", 0, 0},
	}
	for _, tt := range tests {
		if got := IndexFrom(tt.s, tt.sub, tt.start); got != tt.want {
			t.Errorf("IndexFrom(%q, %q, %d) = %d, want %d", tt.s, tt.sub, tt.start, got, tt.want)
		}
	}
}

func TestSplitAny(t *testing.T) {
	tests := []struct {
		s      string
		delims []string
		want   []string
	}{
		{"a,b;c", []string{",", ";"}, []string{"a", "b", "c"}},
		{"", []string{","}, []string{""}},
		{"abc", nil, []string{"abc"}},
		{",a,,b,", []string{","}, []string{"", "a", "", "b", ""}},
		{"a--b-c", []string{"-", "--"}, []string{"a", "", "b", "c"}},
		{"a--b-c", []string{"--", "-"}, []string{"a", "b", "c"}},
		{"a b", []string{"", " "}, []string{"a", "b"}},
	}
	for _, tt := range tests {
		if got := SplitAny(tt.s, tt.delims); !reflect.DeepEqual(got, tt.want) {
			t.Errorf("SplitAny(%q, %q) = %q, want %q", tt.s, tt.delims, got, tt.want)
		}
	}
}

func TestToIntOrNilRadix(t *testing.T) {
	tests := []struct {
		s     string
		radix int
		want  int
		ok    bool
	}{
		{"ff", 16, 255, true},
		{"-FF", 16, -255, true},
		{"+7", 10, 7, true},
		{"zz", 36, 1295, true},
		{"12", 2, 0, false},
		{"", 10, 0, false},
		{"-", 10, 0, false},
		{"1_0", 10, 0, false},
	}
	for _, tt := range tests {
		got := ToIntOrNilRadix(tt.s, tt.radix)
		if (got != nil) != tt.ok || (got != nil && *got != tt.want) {
			t.Errorf("ToIntOrNilRadix(%q, %d) = %v", tt.s, tt.radix, got)
		}
	}
	for _, radix := range []int{1, 37, 0, -2} {
		func() {
			defer func() {
				if r := recover(); r == nil {
					t.Errorf("radix %d did not panic", radix)
				}
			}()
			ToIntOrNilRadix("1", radix)
		}()
	}
}

func TestAtoiRadix(t *testing.T) {
	tests := []struct {
		s     string
		radix int
		want  int
		ok    bool
	}{
		{"600", 8, 384, true},
		{"0755", 8, 493, true},
		{"-17", 8, -15, true},
		{"+7", 10, 7, true},
		{"ff", 16, 255, true},
		{"z", 36, 35, true},
		{"9", 8, 0, false},
		{"0o600", 8, 0, false},
		{"", 8, 0, false},
		{"1_0", 10, 0, false},
	}
	for _, tt := range tests {
		func() {
			defer func() {
				r := recover()
				if tt.ok && r != nil {
					t.Errorf("AtoiRadix(%q, %d) panicked: %v", tt.s, tt.radix, r)
				}
				if !tt.ok {
					if _, isNFE := r.(rt.NumberFormatException); !isNFE {
						t.Errorf("AtoiRadix(%q, %d) = no NumberFormatException, recovered %v", tt.s, tt.radix, r)
					}
				}
			}()
			if got := AtoiRadix(tt.s, tt.radix); got != tt.want {
				t.Errorf("AtoiRadix(%q, %d) = %d, want %d", tt.s, tt.radix, got, tt.want)
			}
		}()
	}
	for _, radix := range []int{1, 37} {
		func() {
			defer func() {
				r := recover()
				_, isIAE := r.(rt.IllegalArgumentException)
				_, isNFE := r.(rt.NumberFormatException)
				if !isIAE || isNFE {
					t.Errorf("radix %d: recovered %v, want an IllegalArgumentException", radix, r)
				}
			}()
			AtoiRadix("1", radix)
		}()
	}
}

func TestFormatRadix(t *testing.T) {
	if got := FormatRadix(255, 16); got != "ff" {
		t.Errorf("FormatRadix = %q", got)
	}
	if got := FormatRadix(-5, 2); got != "-101" {
		t.Errorf("FormatRadix = %q", got)
	}
}

func TestNewBuilder(t *testing.T) {
	b := NewBuilder("ab")
	b.WriteString("c")
	if b.String() != "abc" {
		t.Errorf("builder = %q", b.String())
	}
}

func TestHasPrefixFrom(t *testing.T) {
	tests := []struct {
		s, prefix string
		start     int
		want      bool
	}{
		{"hello", "he", 0, true},
		{"hello", "ll", 2, true},
		{"hello", "ll", 1, false},
		{"hello", "", 5, true},
		{"hello", "", 6, false},
		{"hello", "o", 5, false},
		{"hello", "", -1, false},
		{"hello", "h", -1, false},
		{"héllo", "llo", 3, true},
		{"héllo", "llo", 2, false},
		{"", "", 0, true},
	}
	for _, tt := range tests {
		if got := HasPrefixFrom(tt.s, tt.prefix, tt.start); got != tt.want {
			t.Errorf("HasPrefixFrom(%q, %q, %d) = %v, want %v", tt.s, tt.prefix, tt.start, got, tt.want)
		}
	}
}

func TestParseUint64OrNil(t *testing.T) {
	tests := []struct {
		in   string
		want uint64
		ok   bool
	}{
		{"0", 0, true},
		{"+7", 7, true},
		{"007", 7, true},
		{"18446744073709551615", 18446744073709551615, true},
		{"18446744073709551616", 0, false},
		{"-1", 0, false},
		{"-0", 0, false},
		{"+", 0, false},
		{"++7", 0, false},
		{"+-7", 0, false},
		{"", 0, false},
		{"1_0", 0, false},
		{"0x10", 0, false},
		{" 1", 0, false},
		{"١", 0, false},
	}
	for _, tt := range tests {
		got := ParseUint64OrNil(tt.in)
		if (got != nil) != tt.ok || (got != nil && *got != tt.want) {
			t.Errorf("ParseUint64OrNil(%q) = %v, want %d (ok %v)", tt.in, got, tt.want, tt.ok)
		}
	}
}

func TestParseUint64(t *testing.T) {
	if got := ParseUint64("+18446744073709551615"); got != 18446744073709551615 {
		t.Errorf("ParseUint64 = %d", got)
	}
	for _, in := range []string{"-1", "", "18446744073709551616"} {
		func() {
			defer func() {
				e, ok := recover().(rt.NumberFormatException)
				if !ok {
					t.Errorf("ParseUint64(%q): no NumberFormatException", in)
					return
				}
				if want := "NumberFormatException: Invalid number format: '" + in + "'"; fmt.Sprint(e) != want {
					t.Errorf("ParseUint64(%q) = %q, want %q", in, fmt.Sprint(e), want)
				}
			}()
			ParseUint64(in)
		}()
	}
}

func TestSetLength(t *testing.T) {
	tests := []struct {
		start string
		n     int
		want  string
	}{
		{"abcdef", 0, ""},
		{"abcdef", 3, "abc"},
		{"abcdef", 6, "abcdef"},
		{"ab", 4, "ab\x00\x00"},
		{"", 0, ""},
		{"", 2, "\x00\x00"},
	}
	for _, tt := range tests {
		b := NewBuilder(tt.start)
		SetLength(b, tt.n)
		if b.String() != tt.want {
			t.Errorf("SetLength(%q, %d) = %q, want %q", tt.start, tt.n, b.String(), tt.want)
		}
		b.WriteString("z")
		if b.String() != tt.want+"z" {
			t.Errorf("SetLength(%q, %d) then append = %q", tt.start, tt.n, b.String())
		}
	}
	func() {
		defer func() {
			if _, ok := recover().(rt.IndexOutOfBoundsException); !ok {
				t.Errorf("SetLength(-1): no IndexOutOfBoundsException")
			}
		}()
		SetLength(NewBuilder("a"), -1)
	}()
}

func TestIndentFunctions(t *testing.T) {
	iae := func(f func()) (ok bool) {
		defer func() { _, ok = recover().(rt.IllegalArgumentException) }()
		f()
		return
	}
	tests := []struct {
		name, got, want string
	}{
		{"trimIndent", TrimIndent("\n    a\n      b\n\n    c\n    "), "a\n  b\n\nc"},
		{"trimIndent blank long line keeps rest", TrimIndent("  a\n      \n  b"), "a\n    \nb"},
		{"trimIndent tab", TrimIndent("\t\ta\n\t\t\tb"), "a\n\tb"},
		{"trimIndent only blank", TrimIndent("  \n  "), ""},
		{"replaceIndent", ReplaceIndent("  a\n    b", "> "), "> a\n>   b"},
		{"trimMargin", TrimMargin("\n  |a\n  |  b\n  x\n\n  |c\n", "|"), "a\n  b\n  x\n\nc"},
		{"trimMargin custom", TrimMargin("#a\n  #b", "#"), "a\nb"},
		{"prependIndent", PrependIndent("a\n\n  b", "  "), "  a\n  \n    b"},
	}
	for _, tt := range tests {
		if tt.got != tt.want {
			t.Errorf("%s = %q, want %q", tt.name, tt.got, tt.want)
		}
	}
	if !iae(func() { TrimMargin("a", " ") }) {
		t.Errorf("TrimMargin with a blank prefix does not panic with IllegalArgumentException")
	}
}

// P-484: the syntax of Java's Double.parseDouble; the cases are the results of JVM Kotlin 2.4.21.
func TestParseFloatSyntaxOfJava(t *testing.T) {
	accepted := map[string]float64{
		"  1.5  ": 1.5, "\t1\n": 1, "1.5f": 1.5, "1.5D": 1.5, "2d": 2, ".5": 0.5, "5.": 5, "-.5e1": -5,
		"0X1.8P1": 3, "1\x00": 1, "+Infinity": math.Inf(1), "-Infinity": math.Inf(-1), "1e999": math.Inf(1),
	}
	for in, want := range accepted {
		if got := ParseFloatOrNil(in); got == nil || *got != want {
			t.Errorf("ParseFloatOrNil(%q) = %v, want %v", in, got, want)
		}
	}
	for _, in := range []string{"NaN", "-NaN", "+NaN"} {
		if got := ParseFloatOrNil(in); got == nil || !math.IsNaN(*got) {
			t.Errorf("ParseFloatOrNil(%q) = %v, want NaN", in, got)
		}
	}
	for _, in := range []string{"", " ", "inf", "INF", "infinity", "nan", "1_0", "0x_1p0", "0x1", "1dd", "d", "1.5 d", "+ 1", "--1", "Infinityd", "NaNf", "\u00a01", "."} {
		if got := ParseFloatOrNil(in); got != nil {
			t.Errorf("ParseFloatOrNil(%q) = %v, want nil", in, *got)
		}
		if got := ParseFloat32OrNil(in); got != nil {
			t.Errorf("ParseFloat32OrNil(%q) = %v, want nil", in, *got)
		}
	}
}

func TestRuneWidth(t *testing.T) {
	tests := []struct {
		s    string
		i, w int
	}{
		{"a", 0, 1},
		{"\u00e9a", 0, 2},
		{"\xa9a", 0, 1},
		{"\ufffd", 0, 3},
		{"a", 1, 0},
	}
	for _, tt := range tests {
		if got := RuneWidth(tt.s, tt.i); got != tt.w {
			t.Errorf("RuneWidth(%q, %d) = %d, want %d", tt.s, tt.i, got, tt.w)
		}
	}
}

func TestLastIndex(t *testing.T) {
	tests := []struct {
		s, sub string
		want   int
	}{
		{"abcab", "ab", 3},
		{"abc", "x", -1},
		{"abc", "", 2},
		{"a\u00e9", "", 1},
		{"", "", -1},
	}
	for _, tt := range tests {
		if got := LastIndex(tt.s, tt.sub); got != tt.want {
			t.Errorf("LastIndex(%q, %q) = %d, want %d", tt.s, tt.sub, got, tt.want)
		}
	}
}
