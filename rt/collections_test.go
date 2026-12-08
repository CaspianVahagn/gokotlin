package rt

import "testing"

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
}
