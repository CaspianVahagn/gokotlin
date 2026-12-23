package rt

import (
	"fmt"
	"math"
	"strings"
	"testing"
)

func nanBox() *float64 {
	d := math.NaN()
	return &d
}

type eqCase struct {
	name string
	a, b any
	want bool
}

type eqPoint struct{ x int }

func (p *eqPoint) Equals(other any) bool {
	q, ok := other.(*eqPoint)
	return ok && q.x == p.x
}

type plainBox struct{ v int }

// uncomparable is a Go struct that == cannot compare (as slog.Attr): P-270.
type uncomparable struct {
	k  string
	vs []int
}

func rt1(v int) *int { return &v }

func TestEquals(t *testing.T) {
	var nilPoint *eqPoint
	var nilBox *plainBox
	cases := []eqCase{
		{"null and null", nil, nil, true},
		{"null and value", nil, 1, false},
		{"value and null", "a", nil, false},
		{"typed nil pointer is null", nilPoint, nil, true},
		{"two typed nil pointers", nilPoint, nilBox, true},
		{"int and int", 1, 1, true},
		{"int and other int", 1, 2, false},
		{"int and int64 are different types", 1, int64(1), false},
		{"string", "ab", "ab", true},
		{"bool", true, false, false},
		{"pointer without Equals is identity", &plainBox{1}, &plainBox{1}, false},
		{"same pointer", nilBox, nilBox, true},
		{"Equaler decides", &eqPoint{1}, &eqPoint{1}, true},
		{"Equaler with another value", &eqPoint{1}, &eqPoint{2}, false},
		{"Equaler against null", &eqPoint{1}, nil, false},
		{"boxes of Int? compare by value", rt1(1), rt1(1), true},
		{"boxes of Int? with other values", rt1(1), rt1(2), false},
		{"box of Int? and the value it holds (P-195)", rt1(1), 1, true},
		{"value and a box that holds it (P-195)", 1, rt1(1), true},
		{"box of Int? and another value", rt1(1), 2, false},
		{"box of Int? and a Long of the same value", rt1(1), int64(1), false},
		{"box of String? and the string", Ptr("a"), "a", true},
		{"box of Double? and the double", Ptr(1.5), 1.5, true},
		{"Double NaN equals NaN by bits", math.NaN(), math.NaN(), true},
		{"Float NaN equals NaN by bits", float32(math.NaN()), float32(math.NaN()), true},
		{"Double -0.0 differs from 0.0", math.Copysign(0, -1), 0.0, false},
		{"Double equal values", 1.5, 1.5, true},
		{"Double different values", 1.5, 2.5, false},
		{"box of Double? that is NaN", nanBox(), nanBox(), true},
		{"slices are equal by elements (P-10, Q169)", []int{1}, []int{1}, true},
		{"uncomparable against comparable", []int{1}, 1, false},
		{"uncomparable struct values by contents (P-270)", uncomparable{"k", []int{1}}, uncomparable{"k", []int{1}}, true},
		{"uncomparable struct values that differ (P-270)", uncomparable{"k", []int{1}}, uncomparable{"k", []int{2}}, false},
		{"uncomparable struct value and its pointer (P-270)", uncomparable{"k", nil}, &uncomparable{"k", nil}, false},
		{"comparable struct values by == (P-105)", plainBox{1}, plainBox{1}, true},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			if got := Equals(c.a, c.b); got != c.want {
				t.Errorf("Equals(%v, %v) = %v, want %v", c.a, c.b, got, c.want)
			}
		})
	}
}

func TestEqualsRef(t *testing.T) {
	var nilPoint *eqPoint
	p := &eqPoint{1}
	cases := []struct {
		name string
		a, b *eqPoint
		want bool
	}{
		{"null and null", nil, nil, true},
		{"null and value", nil, p, false},
		{"value and null", p, nilPoint, false},
		{"equal by Equals", p, &eqPoint{1}, true},
		{"different by Equals", p, &eqPoint{2}, false},
		{"same reference", p, p, true},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			if got := EqualsRef(c.a, c.b); got != c.want {
				t.Errorf("EqualsRef(%v, %v) = %v, want %v", c.a, c.b, got, c.want)
			}
		})
	}
}

type stringer struct{}

func (stringer) String() string { return "custom" }

type plainObj struct{ v int }

func TestToString(t *testing.T) {
	var nilPoint *eqPoint
	cases := []struct {
		name string
		v    any
		want string
	}{
		{"null", nil, "null"}, // the nil interface
		{"typed nil pointer", nilPoint, "null"},
		{"Stringer", stringer{}, "custom"},
		{"int", 42, "42"},
		{"Double prints like Kotlin", 5.0, "5.0"},
		{"Float prints like Kotlin", float32(2.5), "2.5"},
		{"Char prints its character", rune('x'), "x"},
		{"bool", false, "false"},
		{"string", "s", "s"},
		{"Unit", struct{}{}, "kotlin.Unit"},
		{"box of Int?", rt1(7), "7"},
		{"box of Double?", func() *float64 { d := 2.0; return &d }(), "2.0"},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			if got := ToString(c.v); got != c.want {
				t.Errorf("ToString(%v) = %q, want %q", c.v, got, c.want)
			}
		})
	}
	// a class instance without toString: its name and an address (Kotlin's ClassName@hash shape)
	if got := ToString(&plainObj{1}); !strings.HasPrefix(got, "plainObj@") {
		t.Errorf("ToString(class instance) = %q, want the ClassName@ shape", got)
	}
	// the text is Kotlin's: the name, `@`, and the hex of the identity hash that hashCode() returns (P-09)
	obj := &plainObj{2}
	if got, want := ToString(obj), fmt.Sprintf("plainObj@%x", uint32(HashCode(obj))); got != want {
		t.Errorf("ToString(class instance) = %q, want %q", got, want)
	}
	if HashCode(obj) != HashCode(obj) {
		t.Errorf("HashCode of one instance is not stable")
	}
}

type animalBase struct{ v int }

type boxBase[T any] struct{ v T }

// a class whose Go struct is not named like the Kotlin class prints the registered name (Q194); a generic struct prints its name without the type arguments
func TestToStringClassName(t *testing.T) {
	RegisterClassName(new(animalBase), "Animal")
	if got := ToString(&animalBase{1}); !strings.HasPrefix(got, "Animal@") {
		t.Errorf("ToString(registered class) = %q, want the Animal@ shape", got)
	}
	if got := ToString(&boxBase[int]{1}); !strings.HasPrefix(got, "boxBase@") {
		t.Errorf("ToString(generic class) = %q, want the boxBase@ shape", got)
	}
}

// P-461: a function value is equal to itself only.
func TestEqualsFunctions(t *testing.T) {
	made := func(n int) func() int { return func() int { return n } }
	c, d := made(1), made(2)
	e := made(1)
	var none func() int
	var other func(int)
	var ptr *int
	type named func() int
	for _, tc := range []struct {
		name string
		a, b any
		want bool
	}{
		{"one closure", c, c, true},
		{"two closures of one literal, other captures", c, d, false},
		{"two closures of one literal, same captures", c, e, false},
		{"nil funcs", none, none, true},
		{"nil funcs of two types", none, other, true},
		{"nil func and null", none, nil, true},
		{"null and nil func", nil, none, true},
		{"nil func and typed nil pointer", none, ptr, true},
		{"nil func and a func", none, c, false},
		{"a func and null", c, nil, false},
		{"a func and a non-func", c, 1, false},
		{"a non-func and a func", "x", c, false},
		{"one closure as two types", c, named(c), false},
		{"different func types", c, func(int) {}, false},
	} {
		if got := Equals(tc.a, tc.b); got != tc.want {
			t.Errorf("%s: Equals = %v, want %v", tc.name, got, tc.want)
		}
		if tc.want && HashCode(tc.a) != HashCode(tc.b) {
			t.Errorf("%s: equal values hash differently", tc.name)
		}
	}
	fs := []func() int{c, d}
	if !Equals(fs, fs) || !Equals(fs, []func() int{c, d}) || ListIndexOf(fs, d) != 1 || !ListContains(fs, c) || ListContains(fs, e) {
		t.Error("functions in a slice")
	}
	if HashCode(fs) != HashCode([]func() int{c, d}) || HashAny(c) != HashCode(c) {
		t.Error("hash of functions")
	}
	if !Same(none, nil) || Same(none, c) {
		t.Error("Same of a nil func")
	}
}
