package rt

import (
	"fmt"
	"testing"
)

func TestOpt(t *testing.T) {
	n := 4
	cases := []struct {
		name  string
		opt   Opt[int]
		null  bool
		text  string
		ptrIs bool
	}{
		{"zero", Opt[int]{}, true, "null", false},
		{"none", None[int](), true, "null", false},
		{"some", Some(7), false, "7", true},
		{"zero value present", Some(0), false, "0", true},
		{"box", OptBox(&n), false, "4", true},
		{"nil box", OptBox[int](nil), true, "null", false},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if tc.opt.IsNull() != tc.null || IsNil(tc.opt) != tc.null {
				t.Fatalf("null = %v, want %v", tc.opt.IsNull(), tc.null)
			}
			if got := ToString(tc.opt); got != tc.text {
				t.Fatalf("ToString = %q, want %q", got, tc.text)
			}
			if (tc.opt.Ptr() != nil) != tc.ptrIs {
				t.Fatalf("Ptr = %v", tc.opt.Ptr())
			}
		})
	}
}

// P-374: MakeOpt and Values are the Opt of the results `(v, ok)` and back; a null Opt is the zero Opt whatever v was (Go's == of two Opts is Kotlin's ==).
func TestMakeOptValues(t *testing.T) {
	type seg struct{ a, b int }
	cases := []struct {
		name string
		v    seg
		ok   bool
		want Opt[seg]
	}{
		{"value", seg{1, 2}, true, Some(seg{1, 2})},
		{"zero value present", seg{}, true, Some(seg{})},
		{"null", seg{}, false, None[seg]()},
		{"null with a value", seg{3, 4}, false, Opt[seg]{}},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			o := MakeOpt(tc.v, tc.ok)
			if o != tc.want || o.IsNull() == tc.ok {
				t.Fatalf("MakeOpt = %+v, want %+v", o, tc.want)
			}
			v, ok := o.Values()
			if ok != tc.ok || (ok && v != tc.v) || (!ok && v != seg{}) {
				t.Fatalf("Values = %+v, %v", v, ok)
			}
		})
	}
	if n := testing.AllocsPerRun(100, func() { _, _ = MakeOpt(seg{1, 2}, true).Values() }); n != 0 {
		t.Fatalf("MakeOpt / Values allocate: %v", n)
	}
}

func TestOptNilAndEquals(t *testing.T) {
	var p *struct{}
	if !OptNil(p).IsNull() || OptNil(&struct{}{}).IsNull() {
		t.Fatalf("OptNil must treat a typed nil pointer as null")
	}
	// P-343: a nil slice or map is a null `List<Int>?` / `Map<K, V>?`, an empty one a value
	if !OptNil([]int(nil)).IsNull() || !OptNil(map[string]int(nil)).IsNull() || OptNil([]int{}).IsNull() || OptNil(map[string]int{}).IsNull() {
		t.Fatalf("OptNil of a slice or map")
	}
	if !Equals(Some(3), Some(3)) || Equals(Some(3), None[int]()) || !Equals(None[int](), nil) {
		t.Fatalf("Equals of Opt values")
	}
	if HashCode(None[int]()) != 0 || HashCode(Some(5)) != HashCode(5) {
		t.Fatalf("HashCode of Opt values")
	}
}

func TestOptGetNull(t *testing.T) {
	defer func() {
		if _, ok := recover().(NullPointerException); !ok {
			t.Fatalf("Get of a null did not throw NullPointerException")
		}
	}()
	None[int]().Get()
}

func TestLookupOpt(t *testing.T) {
	m := map[string]int{"a": 0}
	if o := LookupOpt(m, "a"); o.IsNull() || o.Get() != 0 {
		t.Errorf("LookupOpt present = %v, want Some(0)", o)
	}
	if o := LookupOpt(m, "b"); !o.IsNull() {
		t.Errorf("LookupOpt missing = %v, want null", o)
	}
}

func TestAsOpt(t *testing.T) {
	type cls struct{ n int }
	c := &cls{1}
	var nilc *cls
	tests := []struct {
		name string
		got  Opt[any]
		null bool
		text string
	}{
		{"int holds int", erasedOpt(AsOpt[int](3)), false, "3"},
		{"int holds zero", erasedOpt(AsOpt[int](0)), false, "0"},
		{"int of another type is null, not zero", erasedOpt(AsOpt[int]("s")), true, "null"},
		{"int of nil", erasedOpt(AsOpt[int](nil)), true, "null"},
		{"class holds class", erasedOpt(AsOpt[*cls](c)), false, ""},
		{"class of another type", erasedOpt(AsOpt[*cls](3)), true, "null"},
		{"class of a typed nil", erasedOpt(AsOpt[*cls](nilc)), true, "null"},
		{"AsOptCast of nil", erasedOpt(AsOptCast[int](nil, "T")), true, "null"},
		{"AsOptCast of a value", erasedOpt(AsOptCast[int](5, "T")), false, "5"},
		{"AsOptCast of zero", erasedOpt(AsOptCast[int](0, "T")), false, "0"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if tc.got.IsNull() != tc.null {
				t.Fatalf("null = %v, want %v", tc.got.IsNull(), tc.null)
			}
			if tc.text != "" && ToString(tc.got) != tc.text {
				t.Fatalf("ToString = %q, want %q", ToString(tc.got), tc.text)
			}
		})
	}
	if AsOpt[*cls](c).Get() != c {
		t.Fatal("AsOpt keeps the value")
	}
	if r := recovered(func() { AsOptCast[int]("s", "T") }); r == nil {
		t.Fatal("AsOptCast of another type must be a ClassCastException")
	}
}

// erasedOpt is o as an Opt[any] (the cases of TestAsOpt have different Ts).
func erasedOpt[T any](o Opt[T]) Opt[any] {
	if o.IsNull() {
		return None[any]()
	}
	return Some[any](o.Get())
}

func TestEqOptEquals(t *testing.T) {
	tests := []struct {
		name string
		got  bool
		want bool
	}{
		{"both null", EqOptEquals(None[byEquals](), None[byEquals]()), true},
		{"null and value", EqOptEquals(None[byEquals](), Some(byEquals{[]int{1}})), false},
		{"value and null", EqOptEquals(Some(byEquals{[]int{1}}), None[byEquals]()), false},
		{"equal contents", EqOptEquals(Some(byEquals{[]int{1, 2}}), Some(byEquals{[]int{1, 2}})), true},
		{"different contents", EqOptEquals(Some(byEquals{[]int{1}}), Some(byEquals{[]int{2}})), false},
		{"value and equal value", EqOptValEquals(Some(byEquals{[]int{3}}), byEquals{[]int{3}}), true},
		{"value and other value", EqOptValEquals(Some(byEquals{[]int{3}}), byEquals{[]int{4}}), false},
		{"null and value", EqOptValEquals(None[byEquals](), byEquals{}), false},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if tc.got != tc.want {
				t.Fatalf("got %v, want %v", tc.got, tc.want)
			}
		})
	}
}

// optSegment is the Go struct of a value class with several properties (P-347): `value class Segment(val start: Int, val stop: Int, val padding: Int)`.
type optSegment struct{ Start, Stop, Padding int }

var (
	optSink Opt[optSegment]
	boxSink *optSegment
)

// findOpt is what `fun find(xs: List<Segment>, start: Int): Segment?` compiles to since P-348 (ADR-0055 phase 2).
//
//go:noinline
func findOpt(xs []optSegment, start int) Opt[optSegment] {
	for _, s := range xs {
		if s.Start == start {
			return Some(s)
		}
	}
	return None[optSegment]()
}

// findBox is what it compiled to before (phase 1, the box of D12).
//
//go:noinline
func findBox(xs []optSegment, start int) *optSegment {
	for _, s := range xs {
		if s.Start == start {
			return Ptr(s)
		}
	}
	return nil
}

// TestFindOptAllocs pins the point of P-348: a `Segment?` hit returned by a function that is not inlined allocates nothing as an Opt, where the box
// allocated it on the heap.
func TestFindOptAllocs(t *testing.T) {
	xs := []optSegment{{1, 4, 0}, {5, 8, 1}}
	tests := []struct {
		name string
		run  func()
		want float64
	}{
		{"Opt hit", func() { optSink = findOpt(xs, 5) }, 0},
		{"Opt miss", func() { optSink = findOpt(xs, 9) }, 0},
		{"box hit (phase 1)", func() { boxSink = findBox(xs, 5) }, 1},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if n := testing.AllocsPerRun(100, tc.run); n != tc.want {
				t.Fatalf("%v allocs/op, want %v", n, tc.want)
			}
		})
	}
	if findOpt(xs, 5).Value().Stop != 8 || !findOpt(xs, 9).IsNull() || findBox(xs, 5).Stop != 8 {
		t.Fatalf("find results")
	}
}

func TestWidenOpt(t *testing.T) {
	if got := WidenOpt[any](None[int]()); !IsNil(got) {
		t.Errorf("WidenOpt of None = %v", got)
	}
	if got := WidenOpt[any](Some(3)); IsNil(got) || got.Value() != any(3) {
		t.Errorf("WidenOpt[any](Some(3)) = %v", got)
	}
	if got := WidenOpt[string](Some("a")); IsNil(got) || got.Value() != "a" {
		t.Errorf("WidenOpt[string](Some(a)) = %v", got)
	}
	if got := WidenOpt[fmt.Stringer](Some(&Pair[int, int]{First: 1, Second: 2})); IsNil(got) || got.Value().String() != "(1, 2)" {
		t.Errorf("WidenOpt[fmt.Stringer](Some(pair)) = %v", got)
	}
}
