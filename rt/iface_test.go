package rt

import (
	"fmt"
	"testing"
)

type shape interface{ Area() int }

type square struct{ side int }

func (s *square) Area() int { return s.side * s.side }

func TestIfaceOrNil(t *testing.T) {
	var none *square
	tests := []struct {
		name    string
		in      *square
		wantNil bool
	}{
		{"nil pointer becomes the nil interface", none, true},
		{"live pointer stays an interface value", &square{3}, false},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			got := IfaceOrNil[shape](tc.in)
			if (got == nil) != tc.wantNil {
				t.Fatalf("IfaceOrNil(%v) == nil is %v, want %v", tc.in, got == nil, tc.wantNil)
			}
			if !tc.wantNil && got.Area() != 9 {
				t.Fatalf("Area() = %d, want 9", got.Area())
			}
		})
	}
}

type circle struct{ r int }

func (c *circle) Area() int { return 3 * c.r * c.r }

func TestIsAndAsOrNil(t *testing.T) {
	var nilShape shape
	tests := []struct {
		name   string
		in     shape
		isSq   bool
		isShp  bool
		asCirc bool
	}{
		{"square", &square{2}, true, true, false},
		{"circle", &circle{1}, false, true, true},
		{"nil interface is of no type", nilShape, false, false, false},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := Is[*square](tc.in); got != tc.isSq {
				t.Errorf("Is[*square] = %v, want %v", got, tc.isSq)
			}
			if got := Is[shape](tc.in); got != tc.isShp {
				t.Errorf("Is[shape] = %v, want %v", got, tc.isShp)
			}
			if got := AsOrNil[*circle](tc.in); (got != nil) != tc.asCirc {
				t.Errorf("AsOrNil[*circle] = %v, want non-nil %v", got, tc.asCirc)
			}
			if got := AsOrNil[shape](tc.in); (got != nil) != tc.isShp {
				t.Errorf("AsOrNil[shape] = %v, want non-nil %v", got, tc.isShp)
			}
		})
	}
}

func TestAnyOrNil(t *testing.T) {
	n := 5
	var none *int
	if got := AnyOrNil(&n); got != any(5) {
		t.Fatalf("AnyOrNil(&5) = %v, want the value 5", got)
	}
	if got := AnyOrNil(none); got != nil {
		t.Fatalf("AnyOrNil(nil) = %v, want nil", got)
	}
}

type names []string

type table map[string]int

func TestSliceOrNil(t *testing.T) {
	tests := []struct {
		name     string
		got      any
		wantNil  bool
		wantType string
	}{
		{"nil slice is the nil interface", SliceOrNil([]int(nil)), true, ""},
		{"empty slice is a value", SliceOrNil([]int{}), false, "[]int"},
		{"slice with elements", SliceOrNil([]int{1, 2}), false, "[]int"},
		{"nil named slice is the nil interface", SliceOrNil(names(nil)), true, ""},
		{"named slice keeps its type", SliceOrNil(names{"a"}), false, "rt.names"},
		{"nil map is the nil interface", MapOrNil(map[string]int(nil)), true, ""},
		{"empty map is a value", MapOrNil(map[string]int{}), false, "map[string]int"},
		{"set is a value", MapOrNil(map[string]struct{}{"a": {}}), false, "map[string]struct {}"},
		{"nil named map is the nil interface", MapOrNil(table(nil)), true, ""},
		{"named map keeps its type", MapOrNil(table{"a": 1}), false, "rt.table"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if (tc.got == nil) != tc.wantNil {
				t.Fatalf("== nil is %v, want %v", tc.got == nil, tc.wantNil)
			}
			if !tc.wantNil {
				if typ := fmt.Sprintf("%T", tc.got); typ != tc.wantType {
					t.Fatalf("type %s, want %s", typ, tc.wantType)
				}
			}
		})
	}
}

type pt struct{ n int }

func TestStructValue(t *testing.T) {
	if got := StructValue[any, pt](nil); got != nil {
		t.Fatalf("StructValue(nil) = %v, want the nil interface", got)
	}
	switch v := StructValue[any](&pt{3}).(type) {
	case pt:
		if v.n != 3 {
			t.Fatalf("n = %d", v.n)
		}
	default:
		t.Fatalf("StructValue gave %T, want pt", v)
	}
	got := WidenStructList[any]([]*pt{{1}, nil})
	if _, ok := got[0].(pt); !ok || got[1] != nil || len(got) != 2 {
		t.Fatalf("WidenStructList = %#v", got)
	}
	if WidenStructList[any, pt](nil) != nil {
		t.Fatal("nil list must stay nil")
	}
}

type label string

func (l label) Area() int { return len(l) }

type ids []int

func (i ids) Area() int { return len(i) }

func TestBoxValue(t *testing.T) {
	l := label("abc")
	is := ids{1, 2}
	tests := []struct {
		name     string
		got      shape
		wantNil  bool
		wantArea int
		wantType string
	}{
		{"nil box of a string value class is the nil interface", BoxValue[shape, label](nil), true, 0, ""},
		{"box of a string value class holds the value", BoxValue[shape](&l), false, 3, "label"},
		{"nil box of a list value class is the nil interface", BoxValue[shape, ids](nil), true, 0, ""},
		{"box of a list value class holds the value", BoxValue[shape](&is), false, 2, "ids"},
		{"null Opt of a value class is the nil interface (P-348)", OptValue[shape](None[ids]()), true, 0, ""},
		{"Opt of a value class holds the value (P-348)", OptValue[shape](Some(is)), false, 2, "ids"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if (tc.got == nil) != tc.wantNil {
				t.Fatalf("BoxValue == nil is %v, want %v", tc.got == nil, tc.wantNil)
			}
			if tc.wantNil {
				return
			}
			if got := tc.got.Area(); got != tc.wantArea {
				t.Errorf("Area() = %d, want %d", got, tc.wantArea)
			}
			switch tc.got.(type) {
			case label:
				if tc.wantType != "label" {
					t.Errorf("holds a label, want %s", tc.wantType)
				}
			case ids:
				if tc.wantType != "ids" {
					t.Errorf("holds ids, want %s", tc.wantType)
				}
			default:
				t.Errorf("holds %T, want the value %s (not its box)", tc.got, tc.wantType)
			}
		})
	}
	n := 7
	if got := BoxValue[any](&n); got != any(7) {
		t.Errorf("BoxValue[any](&7) = %#v, want the value 7", got)
	}
}

var sinkAny any

// P-343: SliceOrNil and MapOrNil allocate no more than Go's own conversion of the value to an `any`.
func TestSliceOrNilAllocs(t *testing.T) {
	s := []int{1, 2}
	m := map[string]int{"a": 1}
	tests := []struct {
		name           string
		direct, helper func()
	}{
		{"slice", func() { sinkAny = s }, func() { sinkAny = SliceOrNil(s) }},
		{"map", func() { sinkAny = m }, func() { sinkAny = MapOrNil(m) }},
		{"slice not escaping", func() { _ = any(s) == nil }, func() { _ = SliceOrNil(s) == nil }},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			direct := testing.AllocsPerRun(100, tc.direct)
			helper := testing.AllocsPerRun(100, tc.helper)
			t.Logf("allocations: helper %v, direct conversion %v", helper, direct)
			if helper != direct {
				t.Fatalf("allocations: helper %v, direct conversion %v", helper, direct)
			}
		})
	}
}
