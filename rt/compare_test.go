package rt

import (
	"cmp"
	"math"
	"slices"
	"strings"
	"testing"
	"unicode/utf8"
)

type version struct{ major, minor int }

func (v *version) CompareTo(o *version) int {
	if v.major != o.major {
		return v.major - o.major
	}
	return v.minor - o.minor
}

type level int

func sign(n int) int {
	switch {
	case n < 0:
		return -1
	case n > 0:
		return 1
	}
	return 0
}

func TestCompare(t *testing.T) {
	tests := []struct {
		name string
		got  int
		want int
	}{
		{"int less", Compare(1, 2), -1},
		{"int equal", Compare(3, 3), 0},
		{"int greater", Compare(5, 2), 1},
		{"int64", Compare(int64(9), int64(2)), 1},
		{"string", Compare("apple", "banana"), -1},
		{"string equal", Compare("x", "x"), 0},
		{"char", Compare('b', 'a'), 1},
		{"double", Compare(1.5, 2.5), -1},
		{"double NaN is greater than a number", Compare(math.NaN(), 1.0), 1},
		{"double NaN equals itself", Compare(math.NaN(), math.NaN()), 0},
		{"double negative zero is less than zero", Compare(math.Copysign(0, -1), 0.0), -1},
		{"float32 through reflection", Compare(float32(1), float32(2)), -1},
		{"uint8", Compare(uint8(3), uint8(1)), 1},
		{"named integer type (an enum)", Compare(level(1), level(2)), -1},
		{"bool", Compare(true, false), 1},
		{"class with CompareTo", sign(Compare(&version{1, 2}, &version{1, 9})), -1},
		{"class with CompareTo, greater", sign(Compare(&version{2, 0}, &version{1, 9})), 1},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if tc.got != tc.want {
				t.Fatalf("got %d, want %d", tc.got, tc.want)
			}
		})
	}
}

type sized interface{ size() int }

type box struct{ n int }

func (b *box) size() int             { return b.n }
func (b *box) CompareTo(o sized) int { return b.n - o.size() }

// crate inherits the CompareTo of box, which takes any sized.
type crate struct{ box }

// negative is a value class over an Int that is compared as a sized, not by its number.
type negative int

func (n negative) size() int             { return -int(n) }
func (n negative) HashCode() int         { return int(n) }
func (n negative) CompareTo(o sized) int { return n.size() - o.size() }

type anything struct{}

func (*anything) CompareTo(o any) int {
	if o == nil {
		return 100
	}
	if n, ok := o.(int); ok {
		return n
	}
	return 50
}

type shade int

// P-856: a value that is only known as a Comparable<T>, and a class whose CompareTo takes a supertype of the type that is compared.
func TestCompareTo(t *testing.T) {
	seven := 7
	tests := []struct {
		name      string
		got, want int
	}{
		{"int", CompareTo(any(5), 3), 1},
		{"string", CompareTo(any("a"), "b"), -1},
		{"string, the difference", CompareTo(any("abc"), "a"), 2},
		{"char, the difference", CompareTo(any('a'), 'd'), -3},
		{"byte, the difference", CompareTo(any(int8(9)), int8(4)), 5},
		{"NaN", CompareTo(any(2.5), math.NaN()), -1},
		{"bool", CompareTo(any(true), false), 1},
		{"enum", CompareTo(any(shade(1)), shade(2)), -1},
		{"enum, the difference", CompareTo(any(shade(0)), shade(2)), -2},
		{"class", CompareTo(any(&version{2, 0}), &version{1, 0}), 1},
		{"base class", CompareTo[sized](any(&crate{box{3}}), &crate{box{1}}), 2},
		{"base class as the subclass", CompareTo(any(&box{3}), &crate{box{1}}), 2},
		{"two of a subclass", Compare(&crate{box{1}}, &crate{box{4}}), -3},
		{"value class of an interface", Compare(negative(1), negative(3)), 2},
		{"two Bytes", Compare(int8(-3), int8(2)), -1},
		{"two Shorts", Compare(int16(300), int16(2)), 1},
		{"two UBytes", Compare(uint8(200), uint8(3)), 1},
		{"two UInts", Compare(uint32(4_000_000_000), uint32(3)), 1},
		{"two ULongs", Compare(uint64(1), uint64(1)), 0},
		{"two Floats, NaN is the greatest", Compare(float32(math.NaN()), float32(1)), 1},
		{"two Floats, -0.0 is less", Compare(float32(math.Copysign(0, -1)), float32(0)), -1},
		{"value class as a Comparable", CompareTo(any(negative(1)), negative(3)), 2},
		{"anything and an Int", CompareTo(any(&anything{}), 9), 9},
		{"anything and an Int?", CompareTo(any(&anything{}), &seven), 7},
		{"anything and a null Int?", CompareTo[*int](any(&anything{}), nil), 100},
		{"anything and a null class", CompareTo[*version](any(&anything{}), nil), 100},
		{"anything and a null list", CompareTo[[]int](any(&anything{}), nil), 100},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			if tt.got != tt.want {
				t.Fatalf("got %d, want %d", tt.got, tt.want)
			}
		})
	}
	if msg := mustPanic(func() { CompareTo(any(&version{1, 0}), 3) }); msg == "" {
		t.Error("a class and an Int have no order")
	}
}

func TestCompareRejectsOtherTypes(t *testing.T) {
	if msg := mustPanic(func() { Compare(struct{ a int }{1}, struct{ a int }{2}) }); msg == "" {
		t.Fatal("expected a panic for a type that is not Comparable")
	}
}

func TestZeroAndIsNil(t *testing.T) {
	var p *version
	if !IsNil(p) || IsNil(&version{}) {
		t.Error("IsNil of a pointer")
	}
	var a any
	if !IsNil(a) || IsNil[any](1) {
		t.Error("IsNil of an interface")
	}
	if IsNil(0) || IsNil("") {
		t.Error("a non-nilable value is never null")
	}
	// P-343: a nil slice or map is the null of a `T` instantiated by `List<Int>?` / `Map<K, V>?`; an empty one is a value
	if !IsNil([]int(nil)) || !IsNil(map[string]int(nil)) || IsNil([]int{}) || IsNil(map[string]int{}) {
		t.Error("IsNil of a slice or map")
	}
	if Zero[*version]() != nil || Zero[int]() != 0 || Zero[any]() != nil {
		t.Error("Zero")
	}
	if got := mustPanic(func() { NotNil(p) }); got != "NullPointerException" {
		t.Errorf("NotNil of a nil pointer: %q", got)
	}
}

func TestSorted(t *testing.T) {
	in := []int{3, 1, 2}
	if got := Sorted(in); !slices.Equal(got, []int{1, 2, 3}) {
		t.Fatalf("ints: got %v", got)
	}
	if !slices.Equal(in, []int{3, 1, 2}) {
		t.Fatalf("the receiver changed: %v", in)
	}
	if got := Sorted([]string{"b", "a"}); !slices.Equal(got, []string{"a", "b"}) {
		t.Fatalf("strings: got %v", got)
	}
	vs := []*version{{2, 0}, {1, 9}, {1, 2}}
	got := Sorted(vs)
	if got[0] != vs[2] || got[1] != vs[1] || got[2] != vs[0] {
		t.Fatalf("classes: got %v", got)
	}
	if got := Sorted([]int(nil)); len(got) != 0 {
		t.Fatalf("empty: got %v", got)
	}
}

// EqDouble / EqFloat are the equality of the generated data class equals (Kotlin/JVM): NaN equals NaN, 0.0 and -0.0 differ.
func TestEqDouble(t *testing.T) {
	nan := math.NaN()
	otherNaN := math.Float64frombits(0x7ff0000000000001) // another NaN payload
	inf := math.Inf(1)
	tests := []struct {
		name string
		a, b float64
		want bool
	}{
		{"equal", 1.5, 1.5, true},
		{"different", 1.5, 2.5, false},
		{"NaN and NaN", nan, nan, true},
		{"NaN payloads", nan, otherNaN, true},
		{"NaN and a number", nan, 0, false},
		{"number and NaN", 0, nan, false},
		{"0.0 and -0.0", 0.0, math.Copysign(0, -1), false},
		{"-0.0 and 0.0", math.Copysign(0, -1), 0.0, false},
		{"-0.0 and -0.0", math.Copysign(0, -1), math.Copysign(0, -1), true},
		{"infinities", inf, inf, true},
		{"infinity and minus infinity", inf, math.Inf(-1), false},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			if got := EqDouble(tt.a, tt.b); got != tt.want {
				t.Errorf("EqDouble(%v, %v) = %v, want %v", tt.a, tt.b, got, tt.want)
			}
		})
	}
}

func TestEqFloat(t *testing.T) {
	nan := float32(math.NaN())
	otherNaN := math.Float32frombits(0x7fc00001)
	negZero := float32(math.Copysign(0, -1))
	tests := []struct {
		name string
		a, b float32
		want bool
	}{
		{"equal", 1.5, 1.5, true},
		{"different", 1.5, 2.5, false},
		{"NaN and NaN", nan, nan, true},
		{"NaN payloads", nan, otherNaN, true},
		{"NaN and a number", nan, 0, false},
		{"0.0 and -0.0", 0, negZero, false},
		{"-0.0 and -0.0", negZero, negZero, true},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			if got := EqFloat(tt.a, tt.b); got != tt.want {
				t.Errorf("EqFloat(%v, %v) = %v, want %v", tt.a, tt.b, got, tt.want)
			}
		})
	}
}

func TestCompareStrings(t *testing.T) {
	tests := []struct {
		name string
		a, b string
		want int
	}{
		{"equal", "abc", "abc", 0},
		{"both empty", "", "", 0},
		{"first differs", "a", "c", -2},
		{"greater", "b", "a", 1},
		{"prefix", "ab", "abcd", -2},
		{"prefix reversed", "abcd", "ab", 2},
		{"empty first", "", "abc", -3},
		{"empty second", "abc", "", 3},
		{"non-ascii", "é", "e", 0xe9 - 'e'},
		{"supplementary is a code point", "😀", "a", 0x1F600 - 'a'},
		{"supplementary length", "a", "a😀", -2},
		{"supplementary above U+FFFF", "😀", "\uFFFF", 0x1F600 - 0xFFFF},
		{"after a shared supplementary", "😀a", "😀c", -2},
		{"invalid byte is U+FFFD", "\xff", "\uFFFD", 0},
		{"invalid prefix tail", "a\xe2", "a\xe2\x82\xac", 0xFFFD - 0x20AC},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := CompareStrings(tc.a, tc.b); got != tc.want {
				t.Errorf("CompareStrings(%q, %q) = %d, want %d", tc.a, tc.b, got, tc.want)
			}
		})
	}
}

// P-423: the value has the sign of Go's `<` and, for characters below U+E000, is the JVM's value.
func TestCompareStringsOrder(t *testing.T) {
	alphabet := []string{"", "a", "b", "é", "\uD7FF", "\uFFFF", "\U0001F600", "\U00010000", "\xff", "\xe2"}
	var all []string
	var gen func(prefix string, depth int)
	gen = func(prefix string, depth int) {
		all = append(all, prefix)
		if depth == 0 {
			return
		}
		for _, s := range alphabet[1:] {
			gen(prefix+s, depth-1)
		}
	}
	gen("", 3)
	sign := func(x int) int { return cmp.Compare(x, 0) }
	for _, a := range all {
		for _, b := range all {
			got := CompareStrings(a, b)
			if got != compareStringsRunes(a, b) {
				t.Fatalf("CompareStrings(%q, %q) = %d, by definition %d", a, b, got, compareStringsRunes(a, b))
			}
			if utf8.ValidString(a) && utf8.ValidString(b) && sign(got) != strings.Compare(a, b) {
				t.Fatalf("CompareStrings(%q, %q) = %d, Go says %d", a, b, got, strings.Compare(a, b))
			}
		}
	}
}

type reversed int

func (r reversed) CompareTo(o reversed) int { return int(o - r) }

// P-468: the typed helpers of a class key, a nullable one and a boxed value class, and CompareDoubles in Kotlin's order.
func TestCompareTypedKeys(t *testing.T) {
	nan := math.NaN()
	one, five := reversed(1), reversed(5)
	var none *version
	tests := []struct {
		name string
		got  int
		want int
	}{
		{"class", CompareRefs(&version{5, 0}, &version{2, 0}), 3},
		{"class equal", CompareRefs(&version{5, 1}, &version{5, 1}), 0},
		{"null class first", CompareRefs(none, &version{2, 0}), -1},
		{"null class second", CompareRefs(&version{2, 0}, none), 1},
		{"both null", CompareRefs(none, none), 0},
		{"value class", CompareBoxed(&one, &five), 4},
		{"null value class", CompareBoxed(nil, &five), -1},
		{"value class and null", CompareBoxed(&one, nil), 1},
		{"both boxes null", CompareBoxed[reversed](nil, nil), 0},
		{"NaN greatest", CompareDoubles(nan, math.Inf(1)), 1},
		{"NaN equal", CompareDoubles(nan, nan), 0},
		{"minus zero", CompareDoubles(math.Copysign(0, -1), 0), -1},
	}
	for _, tt := range tests {
		if tt.got != tt.want {
			t.Errorf("%s: got %d, want %d", tt.name, tt.got, tt.want)
		}
	}
}

func TestCompareBools(t *testing.T) {
	for _, c := range []struct {
		a, b bool
		want int
	}{{false, false, 0}, {false, true, -1}, {true, false, 1}, {true, true, 0}} {
		if got := CompareBools(c.a, c.b); got != c.want {
			t.Errorf("CompareBools(%v, %v) = %d, want %d", c.a, c.b, got, c.want)
		}
		if got := Compare(c.a, c.b); got != c.want {
			t.Errorf("Compare(%v, %v) = %d, want %d", c.a, c.b, got, c.want)
		}
	}
}

func TestComparePtrs(t *testing.T) {
	a, b := 1, 2
	x, y := math.NaN(), 0.0
	tests := []struct {
		name      string
		got, want int
	}{
		{"both nil", ComparePtrs[int](nil, nil), 0},
		{"nil first", ComparePtrs(nil, &a), -1},
		{"nil second", ComparePtrs(&a, nil), 1},
		{"less", ComparePtrs(&a, &b), -1},
		{"NaN greatest", CompareFloatPtrs(&x, &y), 1},
		{"nil below NaN", CompareFloatPtrs(nil, &x), -1},
		{"float nil second", CompareFloatPtrs(&y, nil), 1},
	}
	for _, tt := range tests {
		if tt.got != tt.want {
			t.Errorf("%s = %d, want %d", tt.name, tt.got, tt.want)
		}
	}
}

func TestCompareIgnoreCase(t *testing.T) {
	tests := []struct {
		a, b string
		want int
	}{
		{"abc", "ABC", 0},
		{"a", "c", -2},
		{"ab", "A", 1},
		{"", "a", -1},
		{"é", "É", 0},
		{"\u212A", "k", 0},
		{"_", "a", -2},
	}
	for _, tt := range tests {
		if got := CompareIgnoreCase(tt.a, tt.b); got != tt.want {
			t.Errorf("CompareIgnoreCase(%q, %q) = %d, want %d", tt.a, tt.b, got, tt.want)
		}
	}
	if CaseInsensitiveOrder.Compare("B", "a") <= 0 {
		t.Error("B comes after a")
	}
}

func TestCompareOpts(t *testing.T) {
	cases := []struct {
		a, b Opt[string]
		want int
	}{
		{None[string](), None[string](), 0},
		{None[string](), Some("a"), -1},
		{Some("a"), None[string](), 1},
		{Some("a"), Some("b"), -1},
		{Some("b"), Some("b"), 0},
	}
	for _, tc := range cases {
		if got := CompareOpts(tc.a, tc.b); got != tc.want {
			t.Errorf("CompareOpts(%v, %v) = %d, want %d", tc.a, tc.b, got, tc.want)
		}
	}
}
