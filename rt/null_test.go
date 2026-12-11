package rt

import (
	"fmt"
	"testing"
)

type color int

func (c color) String() string { return [...]string{"RED", "GREEN"}[c] }

type node struct{ id int }

// mustPanic runs f and reports the value it panicked with ("" when it did not).
func mustPanic(f func()) (msg string) {
	defer func() {
		if r := recover(); r != nil {
			msg = fmt.Sprint(r)
		}
	}()
	f()
	return ""
}

func TestPtrAndDeref(t *testing.T) {
	tests := []struct {
		name string
		got  func() any
		want any
	}{
		{"int", func() any { return Deref(Ptr(41)) + 1 }, 42},
		{"string", func() any { return Deref(Ptr("kt")) }, "kt"},
		{"float", func() any { return Deref(Ptr(1.5)) }, 1.5},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := tc.got(); got != tc.want {
				t.Fatalf("got %v, want %v", got, tc.want)
			}
		})
	}
}

func TestPtrBoxesAreIndependent(t *testing.T) {
	x := 5
	a := Ptr(x)
	x = 6
	if *a != 5 {
		t.Fatalf("the box follows the variable: %d", *a)
	}
}

func TestNPE(t *testing.T) {
	var none *int
	var none2 *node
	tests := []struct {
		name string
		f    func()
	}{
		{"NPE", func() { NPE() }},
		{"Deref of nil", func() { Deref(none) }},
		{"NotNil of nil pointer", func() { NotNil(none2) }},
		{"NotNil of nil interface", func() { NotNil[fmt.Stringer](nil) }},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := mustPanic(tc.f); got != "NullPointerException" {
				t.Fatalf("panic = %q, want NullPointerException", got)
			}
		})
	}
	n := &node{}
	if NotNil(n) != n {
		t.Fatal("NotNil changed its operand")
	}
}

func TestEquality(t *testing.T) {
	tests := []struct {
		name string
		got  bool
		want bool
	}{
		{"both null", EqPtr[int](nil, nil), true},
		{"null and value", EqPtr(nil, Ptr(1)), false},
		{"value and null", EqPtr(Ptr(1), nil), false},
		{"equal values in different boxes", EqPtr(Ptr(3), Ptr(3)), true},
		{"different values", EqPtr(Ptr(3), Ptr(4)), false},
		{"box and equal value", EqVal(Ptr("a"), "a"), true},
		{"box and other value", EqVal(Ptr("a"), "b"), false},
		{"null and value", EqVal[int](nil, 0), false},
		{"enum box", EqVal(Ptr(color(1)), color(1)), true},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if tc.got != tc.want {
				t.Fatalf("got %v, want %v", tc.got, tc.want)
			}
		})
	}
}

func TestStr(t *testing.T) {
	var noInt *int
	var noDouble *float64
	var noFloat *float32
	var noChar *rune
	var noColor *color
	f32, d, r, c := float32(2), 5.0, 'x', color(1)
	tests := []struct {
		name string
		got  string
		want string
	}{
		{"int", Str(Ptr(7)), "7"},
		{"null int", Str(noInt), "null"},
		{"bool", Str(Ptr(true)), "true"},
		{"string", Str(Ptr("s")), "s"},
		{"enum prints its entry", Str(&c), "GREEN"},
		{"null enum", Str(noColor), "null"},
		{"double", StrDouble(&d), "5.0"},
		{"null double", StrDouble(noDouble), "null"},
		{"float", StrFloat(&f32), "2.0"},
		{"null float", StrFloat(noFloat), "null"},
		{"char", StrChar(&r), "x"},
		{"null char", StrChar(noChar), "null"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if tc.got != tc.want {
				t.Fatalf("got %q, want %q", tc.got, tc.want)
			}
		})
	}
}

func TestLookup(t *testing.T) {
	m := map[string]int{"a": 1, "z": 0}
	tests := []struct {
		key  string
		want *int
	}{
		{"a", Ptr(1)},
		{"z", Ptr(0)}, // a present zero is not null
		{"q", nil},
	}
	for _, tc := range tests {
		t.Run(tc.key, func(t *testing.T) {
			if got := Lookup(m, tc.key); !EqPtr(got, tc.want) {
				t.Fatalf("Lookup(%q) = %v, want %v", tc.key, got, tc.want)
			}
		})
	}
}

func TestErase(t *testing.T) {
	n := 7
	var nilPtr *int
	var nilShape *struct{}
	cases := []struct {
		name string
		got  any
		want any
	}{
		{"int", Erase(3), 3},
		{"string", Erase("a"), "a"},
		{"box", Erase(&n), 7},
		{"nil box", Erase(nilPtr), nil},
		{"typed nil", Erase(nilShape), nil},
		{"nil any", Erase[any](nil), nil},
		{"opt", Erase(Some(3)), 3},
		{"opt none", Erase(None[int]()), nil},
		{"opt of a box", Erase(Some(&n)), 7},
		{"opt of a typed nil", Erase(Some(nilShape)), nil},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if tc.got != tc.want {
				t.Fatalf("got %#v, want %#v", tc.got, tc.want)
			}
		})
	}
}

type areaer interface{ area() int }

type tile struct{ side int }

func (s *tile) area() int { return s.side * s.side }

func TestNonNil(t *testing.T) {
	var nilShape areaer
	var nilSquare *tile
	var nilFunc func() int
	var nilChan chan int
	var nilSlice []int
	var nilMap map[string]int
	tests := []struct {
		name  string
		f     func()
		panic string
	}{
		{"pointer", func() { NonNil(&tile{2}, "pkg.New") }, ""},
		{"interface", func() { NonNil[areaer](&tile{2}, "pkg.Shape") }, ""},
		{"func", func() { NonNil(func() int { return 1 }, "pkg.Option") }, ""},
		{"value", func() { NonNil(0, "pkg.Zero") }, ""},
		{"nil slice is a value", func() { NonNil(nilSlice, "pkg.Slice") }, ""},
		{"nil map is a value", func() { NonNil(nilMap, "pkg.Map") }, ""},
		{"nil interface", func() { NonNil(nilShape, "pkg.Background") }, "NullPointerException: pkg.Background returned nil where its binding declares a non-null result"},
		{"typed nil in an interface", func() { NonNil[areaer](nilSquare, "pkg.Shape") }, "NullPointerException: pkg.Shape returned nil where its binding declares a non-null result"},
		{"nil pointer", func() { NonNil(nilSquare, "pkg.Open") }, "NullPointerException: pkg.Open returned nil where its binding declares a non-null result"},
		{"nil func", func() { NonNil(nilFunc, "pkg.WithWidth") }, "NullPointerException: pkg.WithWidth returned nil where its binding declares a non-null result"},
		{"nil chan", func() { NonNil(nilChan, "pkg.After") }, "NullPointerException: pkg.After returned nil where its binding declares a non-null result"},
		{"results", func() { NonNilResults("pkg.WithCancel", &tile{1}, func() {}) }, ""},
		{"second result nil", func() { NonNilResults("pkg.WithCancel", &tile{1}, nilFunc) }, "NullPointerException: pkg.WithCancel returned nil where its binding declares a non-null result"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := mustPanic(tc.f); got != tc.panic {
				t.Fatalf("got panic %q, want %q", got, tc.panic)
			}
		})
	}
}
