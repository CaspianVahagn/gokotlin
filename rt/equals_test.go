package rt

import (
	"errors"
	"fmt"
	"io"
	"math"
	"slices"
	"strconv"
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

type hashedObj struct{ v int }

func (*hashedObj) HashCode() int  { return 7 }
func (*hashedObj) String() string { return "own" }

// P-726: what `super.toString()` and `super.hashCode()` give a class that has both: the name with the hash of hashCode(), and the hash of the address
func TestIdentityOfClassWithOwnMembers(t *testing.T) {
	a, b := &hashedObj{1}, &hashedObj{1}
	if got := IdentityString(a); got != "hashedObj@7" {
		t.Errorf("IdentityString = %q, want hashedObj@7", got)
	}
	if IdentityHashCode(a) != IdentityHashCode(a) || IdentityHashCode(a) == IdentityHashCode(b) {
		t.Errorf("IdentityHashCode does not tell instances apart")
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

type boxID string

func (i boxID) Equals(other any) bool { o, ok := Unboxed[boxID](other); return ok && i == o }
func (i boxID) HashCode() int         { return HashString(string(i)) }

type boxIDs []int

func (i boxIDs) Equals(other any) bool {
	o, ok := Unboxed[boxIDs](other)
	return ok && slices.Equal([]int(i), []int(o))
}

func (i boxIDs) HashCode() int { return HashCode([]int(i)) }

type boxPoint struct {
	x int
	y float64
}

func (p boxPoint) Equals(other any) bool {
	o, ok := Unboxed[boxPoint](other)
	return ok && p.x == o.x && EqDouble(p.y, o.y)
}

func (p boxPoint) HashCode() int { return HashInt(p.x)*31 + HashDouble(p.y) }

type boxRef struct{ n int }

func (r *boxRef) Equals(other any) bool { o, ok := other.(*boxRef); return ok && r.n == o.n }

func TestEqualsValueClassBoxes(t *testing.T) {
	id := func(s boxID) *boxID { return &s }
	tests := []struct {
		name string
		a, b any
		want bool
	}{
		{"boxes", id("a"), id("a"), true},
		{"different boxes", id("a"), id("b"), false},
		{"box and value", id("a"), boxID("a"), true},
		{"value and box", boxID("a"), id("a"), true},
		{"null box", (*boxID)(nil), id("a"), false},
		{"null boxes", (*boxID)(nil), nil, true},
		{"list of boxes", []*boxID{id("a"), nil}, []*boxID{id("a"), nil}, true},
		{"map of boxes", map[string]*boxID{"k": id("a")}, map[string]*boxID{"k": id("a")}, true},
		{"nested list", [][]*boxID{{id("a")}}, [][]*boxID{{id("a")}}, true},
		{"slice value class", &boxIDs{1}, &boxIDs{1}, true},
		{"several properties", &boxPoint{1, math.NaN()}, &boxPoint{1, math.NaN()}, true},
		{"several properties differ", &boxPoint{1, 0}, &boxPoint{1, math.Copysign(0, -1)}, false},
		{"class references", &boxRef{1}, &boxRef{1}, true},
		{"class references differ", &boxRef{1}, &boxRef{2}, false},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			if got := Equals(tt.a, tt.b); got != tt.want {
				t.Errorf("Equals = %v, want %v", got, tt.want)
			}
			if tt.want && HashCode(tt.a) != HashCode(tt.b) && tt.a != nil && tt.name != "class references" {
				t.Errorf("hashes differ: %d, %d", HashCode(tt.a), HashCode(tt.b))
			}
		})
	}
}

type nullMap map[string]int

func (m nullMap) Equals(other any) bool {
	o, ok := Unboxed[nullMap](other)
	return ok && EqualsNull(map[string]int(m), map[string]int(o))
}
func (m nullMap) HashCode() int  { return HashCodeNull(map[string]int(m)) }
func (m nullMap) String() string { return "M(" + ToStringNull(map[string]int(m)) + ")" }

type nullFunc func(int) int

func (f nullFunc) Equals(other any) bool {
	o, ok := Unboxed[nullFunc](other)
	return ok && (f == nil) == (o == nil)
}
func (f nullFunc) HashCode() int  { return HashAny(FuncOrNil((func(int) int)(f))) }
func (f nullFunc) String() string { return "F(" + ToString(FuncOrNil((func(int) int)(f))) + ")" }

// TestNullInValueClass: a value class that holds a null list, map or function is a value, the box of a nullable one is null when it is nil (P-864).
func TestNullInValueClass(t *testing.T) {
	checkNullIn(t, nullMap(nil), "M(null)")
	checkNullIn(t, nullFunc(nil), "F(null)")
	if !IsNil(map[string]int(nil)) || !IsNil([]int(nil)) || !IsNil((func(int) int)(nil)) {
		t.Error("a nil map, slice and func are null")
	}
}

func checkNullIn[T interface {
	Equaler
	Hasher
}](t *testing.T, v T, text string) {
	t.Helper()
	if IsNil(v) || Erase(v) == nil || OptNil(v).IsNull() || Some(v).Any() == nil {
		t.Errorf("%T is null", v)
	}
	if !IsNil((*T)(nil)) || Erase((*T)(nil)) != nil {
		t.Errorf("the nil box of %T is not null", v)
	}
	if Equals(v, nil) || Equals(nil, v) || !Equals(v, v) || EqualsNull(v, nil) || EqualsNulls(v, nil, NullsAll, NullsAll) || !EqualsNulls(v, v, NullsAll, NullsAll) {
		t.Errorf("Equals of %T", v)
	}
	if got := ToString([]T{v}); got != "["+text+"]" {
		t.Errorf("ToString = %s", got)
	}
	if got := ToStringNull(v); got != text {
		t.Errorf("ToStringNull = %s", got)
	}
	if got := ListIndexOf([]any{nil, v}, v); got != 1 {
		t.Errorf("ListIndexOf = %d", got)
	}
	NotNil(v)
	defer func() {
		if _, ok := recover().(NullPointerException); !ok {
			t.Errorf("null as %T is no NullPointerException", v)
		}
	}()
	AsParam[T](nil, "T")
}

func TestEqPtrDouble(t *testing.T) {
	f := func(x float64) *float64 { return &x }
	g := func(x float32) *float32 { return &x }
	nan, negZero := math.NaN(), math.Copysign(0, -1)
	tests := []struct {
		name string
		a, b *float64
		want bool
	}{
		{"NaN", f(nan), f(nan), true},
		{"signed zero", f(0), f(negZero), false},
		{"equal", f(1.5), f(1.5), true},
		{"nulls", nil, nil, true},
		{"null", nil, f(0), false},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			if got := EqPtrDouble(tt.a, tt.b); got != tt.want {
				t.Errorf("EqPtrDouble = %v, want %v", got, tt.want)
			}
			var x, y *float32
			if tt.a != nil {
				x = g(float32(*tt.a))
			}
			if tt.b != nil {
				y = g(float32(*tt.b))
			}
			if got := EqPtrFloat(x, y); got != tt.want {
				t.Errorf("EqPtrFloat = %v, want %v", got, tt.want)
			}
		})
	}
}

func TestUnbox(t *testing.T) {
	id := boxID("a")
	ref := &boxRef{1}
	tests := []struct {
		name  string
		x     any
		value any
		ok    bool
	}{
		{"value", id, id, true},
		{"box", &id, id, true},
		{"null box", (*boxID)(nil), (*boxID)(nil), false},
		{"null", nil, nil, false},
		{"other type", "a", "a", false},
		{"class reference", ref, ref, false},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			v, ok := Unboxed[boxID](tt.x)
			if ok != tt.ok || ok && v != id || !ok && v != "" {
				t.Errorf("Unboxed = %q, %v, want ok %v", v, ok, tt.ok)
			}
			if got := Unbox[boxID](tt.x); got != tt.value {
				t.Errorf("Unbox = %v, want %v", got, tt.value)
			}
		})
	}
}

// BenchmarkEquals: a class and a value class pay nothing for the box of a value class (P-475).
func BenchmarkEquals(b *testing.B) {
	x, y := boxID("abc"), boxID("abc")
	for _, bb := range []struct {
		name string
		a, b any
	}{
		{"class", &boxRef{1}, &boxRef{1}},
		{"class differs", &boxRef{1}, &boxRef{2}},
		{"value class", x, y},
		{"boxes", &x, &y},
		{"list of classes", []*boxRef{{1}, {2}, {3}, {4}}, []*boxRef{{1}, {2}, {3}, {4}}},
	} {
		b.Run(bb.name, func(b *testing.B) {
			b.ReportAllocs()
			for b.Loop() {
				Equals(bb.a, bb.b)
			}
		})
	}
}

type equalsNothing struct{ calls *[]any }

func (e *equalsNothing) Equals(other any) bool {
	*e.calls = append(*e.calls, other)
	return other == nil
}

func (e *equalsNothing) HashCode() int { return 0 }

func TestEqualsOther(t *testing.T) {
	var calls []any
	a := &equalsNothing{&calls}
	var none *equalsNothing
	var box *int
	cases := []struct {
		name string
		a    *equalsNothing
		b    any
		want bool
	}{
		{"null b is given to Equals", a, nil, true},
		{"a typed nil b is null", a, box, true},
		{"another value", a, 1, false},
		{"null a and null b", none, box, true},
		{"null a", none, 1, false},
	}
	for _, c := range cases {
		if got := EqualsOther(c.a, c.b); got != c.want {
			t.Errorf("%s: %v, want %v", c.name, got, c.want)
		}
	}
	if len(calls) != 3 || calls[1] != nil {
		t.Errorf("Equals was called with %v", calls)
	}
}

// withEqualsForNull runs f as a program with a class whose equals does something for null (rt/nullequals) does.
func withEqualsForNull(f func()) {
	equalsForNull = true
	defer func() { equalsForNull = false }()
	f()
}

func TestEqualsForNull(t *testing.T) {
	var calls []any
	a := &equalsNothing{&calls}
	var none *equalsNothing
	var box *int
	var list []int
	type refs = []*equalsNothing
	ref := func(a, b any) bool { return EqualsRefNull(a.(*equalsNothing), b.(*equalsNothing)) }
	deep := func(depth int) func(a, b any) bool {
		return func(a, b any) bool { return ArraysDeepEqual(a, b, depth) }
	}
	of := func(n Nulls) func(a, b any) bool { return func(a, b any) bool { return EqualsNulls(a, b, n, n) } }
	cases := []struct {
		name  string
		eq    func(a, b any) bool
		a, b  any
		want  bool // on the JVM, with equalsForNull
		calls int  // of Equals, with nil
	}{
		{"null b", Equals, a, nil, true, 1},
		{"a typed nil b", Equals, a, box, true, 1},
		{"null a and null b", Equals, none, box, true, 0},
		{"null a", Equals, none, a, false, 0},
		{"no Equals", Equals, 1, nil, false, 0},
		{"no Equals, equal", Equals, 1, 1, true, 0},
		{"nulls", of(NullsAll), a, nil, true, 1},
		{"nulls, null a", of(NullsAll), nil, a, false, 0},
		{"nulls, a nil list that is null", of(NullsAll), a, list, true, 1},
		{"nullable collection", EqualsNull, a, list, true, 1},
		{"nullable collection, null a", EqualsNull, list, a, false, 0},
		{"references", ref, a, none, true, 1},
		{"references, null a", ref, none, a, false, 0},
		{"references, both null", ref, none, none, true, 0},
		{"lists", Equals, refs{a, nil}, refs{nil, nil}, true, 1},
		{"lists, null in a", Equals, refs{nil}, refs{a}, false, 0},
		{"lists of two types", Equals, refs{a}, []any{nil}, true, 1},
		{"lists in a list", Equals, []refs{{a}}, []refs{{nil}}, true, 1},
		{"a pair", Equals, &Pair[int, *equalsNothing]{1, a}, &Pair[int, *equalsNothing]{1, nil}, true, 1},
		{"a pair, null in a", Equals, &Pair[int, *equalsNothing]{1, nil}, &Pair[int, *equalsNothing]{1, a}, false, 0},
		{"maps", Equals, map[int]*equalsNothing{1: a}, map[int]*equalsNothing{1: nil}, true, 1},
		{"maps, null in a", Equals, map[int]*equalsNothing{1: nil}, map[int]*equalsNothing{1: a}, false, 0},
		{"maps, a missing key", Equals, map[int]*equalsNothing{1: a}, map[int]*equalsNothing{2: a}, true, 1},
		{"maps, a missing key of a null", Equals, map[int]*equalsNothing{1: nil}, map[int]*equalsNothing{2: nil}, false, 0},
		{"a map and a linked map", Equals, map[int]*equalsNothing{1: a}, LinkedMapOf(Entry[int, *equalsNothing]{1, nil}), true, 1},
		{"a map and a linked map, null in a", Equals, map[int]*equalsNothing{1: nil}, LinkedMapOf(Entry[int, *equalsNothing]{1, a}), false, 0},
		{"a linked map and a map", Equals, LinkedMapOf(Entry[int, *equalsNothing]{1, a}), map[int]*equalsNothing{1: nil}, true, 1},
		{"a linked map and a map, null in a", Equals, LinkedMapOf(Entry[int, *equalsNothing]{1, nil}), map[int]*equalsNothing{1: a}, false, 0},
		{"linked maps, a missing key", Equals, LinkedMapOf(Entry[int, *equalsNothing]{1, a}), LinkedMapOf(Entry[int, *equalsNothing]{2, a}), true, 1},
		{"entries", Equals, EntrySet[int, *equalsNothing]{{1, a}}, EntrySet[int, *equalsNothing]{{1, nil}}, true, 1},
		{"entries, null in a", Equals, EntrySet[int, *equalsNothing]{{1, nil}}, EntrySet[int, *equalsNothing]{{1, a}}, false, 0},
		// the elements of the other set are asked
		{"sets of lists", Equals, HashSetOf(refs{nil}), HashSetOf(refs{a}), true, 1},
		{"sets of lists, null in the other", Equals, HashSetOf(refs{a}), HashSetOf(refs{nil}), false, 0},
		{"sets of Go maps", Equals, map[int]struct{}{1: {}}, LinkedSetOf(1), true, 0},
		{"sets of Go maps that differ", Equals, LinkedSetOf(1), map[int]struct{}{2: {}}, false, 0},
		{"arrays", deep(1), refs{a}, refs{nil}, false, 0},
		{"arrays of lists", deep(1), []refs{{a}}, []refs{{nil}}, true, 1},
		{"arrays of arrays", deep(2), []refs{{a}, {nil}}, []refs{{nil}, {nil}}, false, 0},
		{"arrays of arrays, equal", deep(2), []refs{{nil}, nil}, []refs{{nil}, nil}, true, 0},
	}
	for _, c := range cases {
		calls = nil
		withEqualsForNull(func() {
			if got := c.eq(c.a, c.b); got != c.want {
				t.Errorf("%s: %v, want %v", c.name, got, c.want)
			}
		})
		if len(calls) != c.calls || c.calls == 1 && calls[0] != nil {
			t.Errorf("%s: Equals was called with %v", c.name, calls)
		}
		if strings.HasPrefix(c.name, "references") {
			continue
		}
		// without such a class a comparison with null asks nobody
		calls = nil
		c.eq(c.a, c.b)
		if len(calls) != 0 {
			t.Errorf("%s: without the switch Equals was called with %v", c.name, calls)
		}
	}
	calls = nil
	withEqualsForNull(func() {
		if i, j := ListIndexOf(refs{nil}, a), ListIndexOf(refs{a}, nil); i != 0 || j != -1 {
			t.Errorf("ListIndexOf: %d, %d", i, j)
		}
		d := NewArrayDeque[*equalsNothing]()
		d.Add(none)
		if i := d.IndexOf(a); i != 0 {
			t.Errorf("ArrayDeque.IndexOf: %d", i)
		}
		m := LinkedMapOf(Entry[int, *equalsNothing]{1, nil})
		if v := m.ValueView(); !v.Has(a) || v.Has(&equalsNothing{&calls}) != true {
			t.Errorf("values")
		}
		m = LinkedMapOf(Entry[int, *equalsNothing]{1, a})
		if m.ValueView().Has(nil) || !m.EntryView().Has(Entry[int, *equalsNothing]{1, nil}) || m.EntryView().Remove(Entry[int, *equalsNothing]{1, nil}) {
			t.Errorf("a null value")
		}
	})
}

// The classes of rt that have an Equals answer false for null, with which equalsForNull calls them.
func TestEqualsNilOfRuntimeClasses(t *testing.T) {
	m := LinkedMapOf(Entry[string, int]{"a", 1})
	for _, a := range []any{new(HashMap[string, int]), new(HashSet[string]), m, new(LinkedSet[string]),
		m.KeyView(), m.ValueView(), m.EntryView(), Entry[string, int]{}, &Pair[int, int]{}, &Triple[int, int, int]{}, NewGoError(io.EOF), EntrySet[string, int]{}} {
		withEqualsForNull(func() {
			if Equals(a, nil) || EqualsNulls(a, nil, NullsAll, NullsAll) || Equals(nil, a) {
				t.Errorf("%T is equal to null", a)
			}
		})
	}
}

type ptrError struct{ text string }

func (e *ptrError) Error() string { return "ptr: " + e.text }

type sliceError []string

func (e sliceError) Error() string { return "slice of " + strconv.Itoa(len(e)) }

type mapError map[string]int

func (e mapError) Error() string { return "map of " + strconv.Itoa(len(e)) }

type intError int

func (e intError) Error() string { return "code " + strconv.Itoa(int(e)) }

type bothError struct{}

func (*bothError) Error() string  { return "from Error" }
func (*bothError) String() string { return "from String" }

// P-749: a Go error held as Any prints its Error(), whatever Go type it is; a String() still comes first, a nil pointer is null
func TestToStringOfGoError(t *testing.T) {
	var nilErr *ptrError
	n := intError(3)
	cases := []struct {
		name string
		v    any
		want string
	}{
		{"pointer to struct", &ptrError{"x"}, "ptr: x"},
		{"errors.New", errors.New("plain"), "plain"},
		{"wrapped", fmt.Errorf("outer: %w", errors.New("inner")), "outer: inner"},
		{"strconv", &strconv.NumError{Func: "Atoi", Num: "x", Err: strconv.ErrSyntax}, `strconv.Atoi: parsing "x": invalid syntax`},
		{"slice type", sliceError{"a", "b"}, "slice of 2"},
		{"map type", mapError{"a": 1}, "map of 1"},
		{"int type", n, "code 3"},
		{"pointer to int type", &n, "code 3"},
		{"String() before Error()", &bothError{}, "from String"},
		{"nil pointer", error(nilErr), "null"},
		{"in a list", []error{&ptrError{"a"}, nil, nilErr}, "[ptr: a, null, null]"},
		{"a map value", map[string]any{"k": sliceError{"a"}}, "{k=slice of 1}"},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			if got := ToString(c.v); got != c.want {
				t.Errorf("ToString(%#v) = %q, want %q", c.v, got, c.want)
			}
		})
	}
}
