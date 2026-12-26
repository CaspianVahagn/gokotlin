package rt

import (
	"fmt"
	"math"
	"reflect"
	"testing"
)

func TestCollectionToString(t *testing.T) {
	list := []int{1, 2, 3}
	mutable := []string{"a", "b"}
	boxedNil := []*int{rt1(1), nil}
	cases := []struct {
		name string
		v    any
		want string
	}{
		{"list", list, "[1, 2, 3]"},
		{"empty list", []int{}, "[]"},
		{"nil list is empty", []int(nil), "[]"},
		{"boxed MutableList", &mutable, "[a, b]"},
		{"doubles print like Kotlin", []float64{1, 2.5}, "[1.0, 2.5]"},
		{"chars", []rune{'a', 'b'}, "[a, b]"},
		{"nullable elements", boxedNil, "[1, null]"},
		{"nested", [][]int{{1}, {2, 3}}, "[[1], [2, 3]]"},
		{"null element of a List<List<Int>?>", [][]int{{1}, nil}, "[[1], null]"},
		{"null value of a Map<K, List<V>?>", map[int][]int{1: nil}, "{1=null}"},
		{"set", map[int]struct{}{3: {}, 1: {}, 2: {}}, "[1, 2, 3]"},
		{"map in key order", map[string]int{"b": 2, "a": 1}, "{a=1, b=2}"},
		{"empty map", map[string]int{}, "{}"},
		{"map of lists", map[int][]string{1: {"x"}}, "{1=[x]}"},
		{"list of Stringers", []stringer{{}, {}}, "[custom, custom]"},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			if got := ToString(c.v); got != c.want {
				t.Errorf("ToString(%v) = %q, want %q", c.v, got, c.want)
			}
		})
	}
}

func TestCollectionEquals(t *testing.T) {
	a, b := []string{"x", "y"}, []string{"x", "y"}
	cases := []struct {
		name string
		x, y any
		want bool
	}{
		{"same elements", []int{1, 2}, []int{1, 2}, true},
		{"order matters", []int{1, 2}, []int{2, 1}, false},
		{"size differs", []int{1}, []int{1, 2}, false},
		{"empty and nil", []int{}, []int(nil), true},
		{"boxed lists", &a, &b, true},
		{"boxed and plain", &a, b, true},
		{"nested", [][]int{{1}, {2}}, [][]int{{1}, {2}}, true},
		{"nested differs", [][]int{{1}, {2}}, [][]int{{1}, {3}}, false},
		{"sets ignore order", map[int]struct{}{1: {}, 2: {}}, map[int]struct{}{2: {}, 1: {}}, true},
		{"sets differ", map[int]struct{}{1: {}}, map[int]struct{}{2: {}}, false},
		{"maps", map[string]int{"a": 1}, map[string]int{"a": 1}, true},
		{"maps differ in value", map[string]int{"a": 1}, map[string]int{"a": 2}, false},
		{"list is no set", []int{1}, map[int]struct{}{1: {}}, false},
		{"list against null", []int{1}, nil, false},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			if got := Equals(c.x, c.y); got != c.want {
				t.Errorf("Equals(%v, %v) = %v, want %v", c.x, c.y, got, c.want)
			}
		})
	}
}

func TestCollectionHashCode(t *testing.T) {
	strs := []string{"a", "b"}
	cases := []struct {
		name string
		v    any
		want int
	}{
		{"empty list", []int{}, 1},
		{"list of Int (Kotlin: listOf(1, 2, 3).hashCode() == 30817)", []int{1, 2, 3}, 30817},
		{"boxed list hashes as the list", &strs, 31*(31*1+97) + 98},
		{"empty set", map[int]struct{}{}, 0},
		{"set sums", map[int]struct{}{1: {}, 2: {}, 3: {}}, 6},
		{"map: key xor value", map[int]int{1: 2}, 1 ^ 2},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			if got := HashCode(c.v); got != c.want {
				t.Errorf("HashCode(%v) = %d, want %d", c.v, got, c.want)
			}
		})
	}
}

func TestNullableCollections(t *testing.T) {
	var nilList []int
	var nilMap map[string]int
	var nilBox *[]int
	box := []int{1}
	toString := []struct {
		name string
		v    any
		want string
	}{
		{"nil slice", nilList, "null"},
		{"nil map", nilMap, "null"},
		{"nil box", nilBox, "null"},
		{"empty slice", []int{}, "[]"},
		{"empty map", map[string]int{}, "{}"},
		{"list", []int{1, 2}, "[1, 2]"},
		{"box", &box, "[1]"},
	}
	for _, c := range toString {
		t.Run("ToStringNull "+c.name, func(t *testing.T) {
			if got := ToStringNull(c.v); got != c.want {
				t.Errorf("ToStringNull(%v) = %q, want %q", c.v, got, c.want)
			}
		})
	}
	equals := []struct {
		name string
		a, b any
		want bool
	}{
		{"null and null", nilList, nilList, true},
		{"null slice and null box", nilList, nilBox, true},
		{"null and empty", nilList, []int{}, false},
		{"empty and null", []int{}, nilList, false},
		{"null map and empty map", nilMap, map[string]int{}, false},
		{"equal lists", []int{1}, []int{1}, true},
		{"different lists", []int{1}, []int{2}, false},
		{"box and list", &box, []int{1}, true},
	}
	for _, c := range equals {
		t.Run("EqualsNull "+c.name, func(t *testing.T) {
			if got := EqualsNull(c.a, c.b); got != c.want {
				t.Errorf("EqualsNull(%v, %v) = %v, want %v", c.a, c.b, got, c.want)
			}
		})
	}
	if HashCodeNull(nilList) != 0 || HashCodeNull([]int{}) != 1 {
		t.Errorf("HashCodeNull: null is 0, an empty list 1")
	}
	if ListOrNil(nilBox) != nil || len(ListOrNil(&box)) != 1 {
		t.Errorf("ListOrNil: nil for nil, the slice otherwise")
	}
	for _, v := range []any{nilList, nilMap, nilBox} {
		func() {
			defer func() {
				if recover() == nil {
					t.Errorf("NotNil(%T(nil)) did not panic", v)
				}
			}()
			NotNil(v)
		}()
	}
	if got := NotNil([]int{}); got == nil {
		t.Errorf("NotNil of an empty list is the list")
	}
}

func TestPtrList(t *testing.T) {
	if PtrList[float64](nil) != nil {
		t.Fatal("nil list must stay nil")
	}
	xs := []float64{1.5, 2.5}
	ps := PtrList(xs)
	xs[0] = 9
	if len(ps) != 2 || *ps[0] != 1.5 || *ps[1] != 2.5 {
		t.Fatalf("got %v", ps)
	}
}

func TestOrEmpty(t *testing.T) {
	type names []string // a defined slice type keeps its type
	backing := []int8{1, 2}
	cases := []struct {
		name    string
		in, out any
		same    bool // the very slice that went in
	}{
		{"nil bytes", OrEmpty[[]int8](nil), []int8{}, false},
		{"empty bytes", OrEmpty([]int8{}), []int8{}, false},
		{"bytes", OrEmpty(backing), backing, true},
		{"nil strings", OrEmpty[[]string](nil), []string{}, false},
		{"nil defined type", OrEmpty[names](nil), names{}, false},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			if reflect.ValueOf(c.in).IsNil() {
				t.Fatal("result is nil")
			}
			if reflect.TypeOf(c.in) != reflect.TypeOf(c.out) || !reflect.DeepEqual(c.in, c.out) {
				t.Fatalf("got %#v, want %#v", c.in, c.out)
			}
			if c.same && &c.in.([]int8)[0] != &backing[0] {
				t.Fatal("a non-nil slice must be returned as it is")
			}
		})
	}
	if n := testing.AllocsPerRun(100, func() { _ = OrEmpty[[]int8](nil) }); n != 0 {
		t.Fatalf("OrEmpty(nil) allocates %v times", n)
	}
}

func TestOrEmptyMap(t *testing.T) {
	present := map[string]int{"a": 1}
	cases := []struct {
		name string
		in   map[string]int
		want int
	}{
		{"nil", nil, 0},
		{"empty", map[string]int{}, 0},
		{"entries", present, 1},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			got := OrEmptyMap(c.in)
			if got == nil || len(got) != c.want {
				t.Fatalf("got %#v", got)
			}
			if c.in != nil {
				got["x"] = 2 // the same map
				if c.in["x"] != 2 {
					t.Fatal("a non-nil map must be returned as it is")
				}
			}
		})
	}
}

func TestRangeLen(t *testing.T) {
	tests := []struct{ first, last, step, want int }{
		{1, 5, 1, 5}, {5, 1, 1, 0}, {0, 10, 5, 3}, {0, 9, 5, 2}, {10, 7, -1, 4}, {7, 10, -1, 0}, {3, 3, 1, 1}, {10, 0, -3, 4},
	}
	for _, tc := range tests {
		if got := RangeLen(tc.first, tc.last, tc.step); got != tc.want {
			t.Errorf("RangeLen(%d, %d, %d) = %d, want %d", tc.first, tc.last, tc.step, got, tc.want)
		}
	}
	if got := RangeLen(int64(1), int64(3), int64(1)); got != 3 {
		t.Errorf("int64: %d", got)
	}
	if got := RangeLen('a', 'e', 2); got != 3 {
		t.Errorf("rune: %d", got)
	}
}

func TestUntil(t *testing.T) {
	tests := []struct{ first, end, step, wantFirst, wantLast, wantLen int }{
		{1, 5, 1, 1, 4, 4}, {5, 5, 1, 5, 4, 0}, {0, 10, 3, 0, 9, 4}, {7, -3, 1, 7, -4, 0}, {5, math.MinInt, 1, 1, 0, 0}, {math.MinInt, math.MinInt, 2, 1, 0, 0},
		{math.MinInt, math.MinInt + 1, 1, math.MinInt, math.MinInt, 1}, {math.MaxInt - 2, math.MaxInt, 1, math.MaxInt - 2, math.MaxInt - 1, 2},
	}
	for _, tc := range tests {
		if f, l, n := UntilFirst(tc.first, tc.end), UntilLast(tc.end), UntilLen(tc.first, tc.end, tc.step); f != tc.wantFirst || l != tc.wantLast || n != tc.wantLen {
			t.Errorf("%d until %d step %d = %d..%d, %d elements, want %d..%d, %d", tc.first, tc.end, tc.step, f, l, n, tc.wantFirst, tc.wantLast, tc.wantLen)
		}
	}
	for _, tc := range []struct{ first, end, wantFirst, wantLast rune }{{'a', 'd', 'a', 'c'}, {'a', 0, 1, 0}, {0, 1, 0, 0}} {
		if f, l := UntilFirstChar(tc.first, tc.end), UntilLastChar(tc.end); f != tc.wantFirst || l != tc.wantLast {
			t.Errorf("%d until %d = %d..%d, want %d..%d", tc.first, tc.end, f, l, tc.wantFirst, tc.wantLast)
		}
	}
}

func TestProgressionLast(t *testing.T) {
	tests := []struct{ first, last, step, want int }{
		{1, 10, 3, 10}, {1, 9, 3, 7}, {10, 1, -4, 2}, {0, 9, 3, 9}, {0, 8, 3, 6}, {5, 1, 2, 1}, {1, 5, -2, 5}, {3, 3, 2, 3},
		{-7, 7, 4, 5}, {7, -7, -4, -5}, {-10, -1, 4, -2},
	}
	for _, tc := range tests {
		if got := ProgressionLast(tc.first, tc.last, tc.step); got != tc.want {
			t.Errorf("ProgressionLast(%d, %d, %d) = %d, want %d", tc.first, tc.last, tc.step, got, tc.want)
		}
	}
	// the whole int64 range: last-first overflows, the remainders do not (Kotlin: (Long.MIN_VALUE..Long.MAX_VALUE step 2).last == Long.MAX_VALUE - 1)
	if got := ProgressionLast(int64(math.MinInt64), int64(math.MaxInt64), 2); got != math.MaxInt64-1 {
		t.Errorf("int64 limits up: %d", got)
	}
	if got := ProgressionLast(int64(math.MaxInt64), int64(math.MinInt64), -3); got != math.MinInt64 { // 2^64-1 is a multiple of 3
		t.Errorf("int64 limits down: %d", got)
	}
	if got := ProgressionLast('a', 'z', 2); got != 'y' {
		t.Errorf("rune: %c", got)
	}
}

// eqShape stands for an interface of the program (a sealed interface): its implementations here are eqPoint (a data class) and plainBox (a class
// without equals).
type eqShape interface{}

func TestListEquality(t *testing.T) {
	p1, p2 := &eqPoint{1}, &eqPoint{2}
	b := &plainBox{1}
	var nilPoint *eqPoint
	shapes := []eqShape{p1, b, p2, &eqPoint{1}}
	points := []*eqPoint{p2, p1, &eqPoint{1}}
	cases := []struct {
		name         string
		index, last  int
		got, gotLast int
	}{
		{"data class by equals", 1, 2, ListIndexOf(points, &eqPoint{1}), ListLastIndexOf(points, &eqPoint{1})},
		{"missing", -1, -1, ListIndexOf(points, &eqPoint{3}), ListLastIndexOf(points, &eqPoint{3})},
		{"empty", -1, -1, ListIndexOf([]*eqPoint{}, p1), ListLastIndexOf([]*eqPoint(nil), p1)},
		{"interface elements", 0, 3, ListIndexOf(shapes, &eqPoint{1}), ListLastIndexOf(shapes, &eqPoint{1})},
		{"class without equals by identity", 1, 1, ListIndexOf(shapes, b), ListLastIndexOf(shapes, b)},
		{"other instance without equals", -1, -1, ListIndexOf(shapes, &plainBox{1}), ListLastIndexOf(shapes, &plainBox{1})},
		{"null element", 1, 2, ListIndexOf([]*eqPoint{p1, nil, nil}, nil), ListLastIndexOf([]*eqPoint{p1, nil, nil}, nil)},
		{"typed nil pointer is null", 1, 1, ListIndexOf([]*eqPoint{p1, nil}, nilPoint), ListLastIndexOf([]*eqPoint{p1, nil}, nilPoint)},
		{"null is no element", -1, -1, ListIndexOf([]*eqPoint{p1}, nil), ListLastIndexOf([]*eqPoint{p1}, nil)},
		{"boxes by value", 1, 1, ListIndexOf([]*int{nil, rt1(1000)}, rt1(1000)), ListLastIndexOf([]*int{nil, rt1(1000)}, rt1(1000))},
		{"NaN equals NaN", 0, 0, ListIndexOf([]float64{math.NaN()}, math.NaN()), ListLastIndexOf([]float64{math.NaN()}, math.NaN())},
		{"-0.0 is not 0.0", -1, -1, ListIndexOf([]float64{0.0}, math.Copysign(0, -1)), ListLastIndexOf([]float64{0.0}, math.Copysign(0, -1))},
		{"lists by elements", 1, 1, ListIndexOf([][]int{{1}, {1, 2}}, []int{1, 2}), ListLastIndexOf([][]int{{1}, {1, 2}}, []int{1, 2})},
		{"comparable LastIndex", 0, 2, ListIndexOf([]string{"a", "b", "a"}, "a"), LastIndex([]string{"a", "b", "a"}, "a")},
		{"comparable LastIndex missing", -1, -1, ListIndexOf([]int{1}, 2), LastIndex([]int{1}, 2)},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			if c.got != c.index || c.gotLast != c.last {
				t.Errorf("index %d, last %d; want %d, %d", c.got, c.gotLast, c.index, c.last)
			}
		})
	}
	if !ListContains(shapes, &eqPoint{2}) || ListContains(shapes, &eqPoint{5}) || ListContains([]eqShape(nil), p1) {
		t.Errorf("ListContains does not follow ListIndexOf")
	}
}

// P-343: WidenNilList of a list of nullable lists or maps: a nil element is the nil interface, an empty one the empty collection; a nil list stays nil.
func TestWidenNilList(t *testing.T) {
	lists := WidenNilList[any]([][]int{nil, {}, {1}})
	if len(lists) != 3 || lists[0] != nil || lists[1] == nil || lists[2] == nil {
		t.Fatalf("WidenNilList of lists = %#v", lists)
	}
	if got := fmt.Sprintf("%T %T", lists[1], lists[2]); got != "[]int []int" {
		t.Fatalf("element types %s", got)
	}
	maps := WidenNilList[any]([]map[string]int{{"a": 1}, nil})
	if len(maps) != 2 || maps[0] == nil || maps[1] != nil {
		t.Fatalf("WidenNilList of maps = %#v", maps)
	}
	if WidenNilList[any, []int](nil) != nil {
		t.Fatal("a nil list must stay nil")
	}
}
