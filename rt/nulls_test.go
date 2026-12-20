package rt

import "testing"

func TestEqualsNulls(t *testing.T) {
	var none []int
	var noMap map[string]int
	tests := []struct {
		name   string
		a, b   any
		na, nb Nulls
		want   bool
	}{
		// List<List<Int>?>: a nil element is null, equal only to a nil element
		{"null elements", [][]int{nil, {1}}, [][]int{nil, {1}}, 0b10, 0b10, true},
		{"null vs empty element", [][]int{nil, {1}}, [][]int{{}, {1}}, 0b10, 0b10, false},
		{"empty vs null element", [][]int{{}, {1}}, [][]int{nil, {1}}, 0b10, 0b10, false},
		{"different elements", [][]int{{2}, {1}}, [][]int{{1}, {1}}, 0b10, 0b10, false},
		{"different sizes", [][]int{nil}, [][]int{nil, nil}, 0b10, 0b10, false},
		// List<List<Int>> from Go: a nil element is the empty list (the non-null negative case)
		{"non-null nil element", [][]int{nil, {1}}, [][]int{{}, {1}}, 0, 0, true},
		// one side nullable elements, the other not: the null of the first is not the empty list of the second
		{"mixed sides", [][]int{nil}, [][]int{nil}, 0b10, 0, false},
		// the top of the value: List<List<Int>?>? null
		{"null top", [][]int(nil), [][]int(nil), 0b11, 0b11, true},
		{"null top vs empty", [][]int(nil), [][]int{}, 0b11, 0b11, false},
		// a deeper level: List<List<List<Int>?>>
		{"depth 2", [][][]int{{nil}}, [][][]int{{{}}}, 0b100, 0b100, false},
		{"depth 2 equal", [][][]int{{nil, {3}}}, [][][]int{{nil, {3}}}, 0b100, 0b100, true},
		{"depth 2 non-null", [][][]int{{nil}}, [][][]int{{{}}}, 0, 0, true},
		// Map<String, List<Int>?>: the values
		{"null map value", map[string][]int{"a": nil}, map[string][]int{"a": {}}, 0b10, 0b10, false},
		{"null map values", map[string][]int{"a": nil, "b": {1}}, map[string][]int{"a": nil, "b": {1}}, 0b10, 0b10, true},
		{"missing key", map[string][]int{"a": nil}, map[string][]int{"b": nil}, 0b10, 0b10, false},
		// List<Map<String, Int>?>, List<ByteArray?>
		{"null map element", []map[string]int{noMap}, []map[string]int{{}}, 0b10, 0b10, false},
		{"null bytes element", [][]byte{nil}, [][]byte{{}}, 0b10, 0b10, false},
		{"bytes element", [][]byte{{1}}, [][]byte{{1}}, 0b10, 0b10, true},
		// a MutableList<Int>? element is a pointer: nil is null with or without a bit
		{"null pointer element", []*[]int{nil}, []*[]int{{}}, 0b10, 0b10, false},
		// values that are no collections
		{"ints", 1, 1, 0b10, 0b10, true},
		{"nil", nil, none, 0b10, 0b11, true},
		{"list vs other", [][]int{nil}, 1, 0b10, 0b10, false},
		// P-405: a value of a type parameter (NullsAll): nil is null at every depth, an empty collection the program made is not
		{"T null vs empty", none, []int{}, NullsAll, NullsAll, false},
		{"T null vs null", none, none, NullsAll, NullsAll, true},
		{"T empty vs empty", []int{}, []int{}, NullsAll, NullsAll, true},
		{"T null map vs empty", noMap, map[string]int{}, NullsAll, NullsAll, false},
		{"T null element", [][]int{nil}, [][]int{{}}, NullsAll, NullsAll, false},
		{"T null elements", [][]int{nil, {1}}, [][]int{nil, {1}}, NullsAll, NullsAll, true},
		{"T depth 2", [][][]int{{nil}}, [][][]int{{{}}}, NullsAll, NullsAll, false},
		// List<T>: the elements only
		{"List<T> null element", [][]int{nil}, [][]int{{}}, NullsAll &^ 0b1, NullsAll &^ 0b1, false},
		// a T against an Any? (whose null is the nil interface): the nil slice of the T is null, an empty list in the Any is not
		{"T vs Any", none, any([]int{}), NullsAll, NullsAll &^ 0b1, false},
		{"T vs Any null", none, nil, NullsAll, NullsAll &^ 0b1, true},
		{"T ints", 3, 3, NullsAll, NullsAll, true},
		{"T strings", "a", "b", NullsAll, NullsAll, false},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := EqualsNulls(tc.a, tc.b, tc.na, tc.nb); got != tc.want {
				t.Fatalf("EqualsNulls(%v, %v, %b, %b) = %v, want %v", tc.a, tc.b, tc.na, tc.nb, got, tc.want)
			}
			if got := EqualsNulls(tc.b, tc.a, tc.nb, tc.na); got != tc.want {
				t.Fatalf("EqualsNulls(%v, %v, %b, %b) = %v, want %v (swapped)", tc.b, tc.a, tc.nb, tc.na, got, tc.want)
			}
		})
	}
}

func TestHashCodeNulls(t *testing.T) {
	tests := []struct {
		name string
		v    any
		n    Nulls
		want int
	}{
		// Kotlin: listOf(null, listOf(1), emptyList()).hashCode() is 31 * (31 * (31 + 0) + 32) + 1
		{"null element", [][]int{nil, {1}, {}}, 0b10, 30784},
		{"non-null nil element", [][]int{nil, {1}, {}}, 0, HashCode([][]int{{}, {1}, {}})},
		{"null top", [][]int(nil), 0b11, 0},
		{"depth 2", [][][]int{{nil}}, 0b100, 31 + 31},
		// mapOf("a" to null).hashCode() is "a".hashCode() xor 0
		{"null map value", map[string][]int{"a": nil}, 0b10, HashString("a")},
		{"map value", map[string][]int{"a": {1}}, 0b10, HashString("a") ^ 32},
		{"set", map[string]struct{}{"a": {}}, 0b10, HashString("a")},
		{"int", 7, 0b10, 7},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := HashCodeNulls(tc.v, tc.n); got != tc.want {
				t.Fatalf("HashCodeNulls(%v, %b) = %v, want %v", tc.v, tc.n, got, tc.want)
			}
		})
	}
}

func TestListIndexOfNulls(t *testing.T) {
	var none []int
	xs := [][]int{nil, {1}, {}, nil}
	tests := []struct {
		name        string
		x           any
		ne, nx      Nulls
		first, last int
		contains    bool
	}{
		{"null literal", nil, 0b1, 0, 0, 3, true},
		{"null list", none, 0b1, 0b1, 0, 3, true},
		{"empty list", []int{}, 0b1, 0b1, 2, 2, true},
		{"element", []int{1}, 0b1, 0b1, 1, 1, true},
		{"missing", []int{2}, 0b1, 0b1, -1, -1, false},
		// List<List<Int>> from Go with nil elements and a non-null argument: nil is empty (the negative case)
		{"non-null elements", []int{}, 0, 0, 0, 3, true},
		// a nullable argument that is null against non-null elements: never equal to a (nil) empty element
		{"null argument, non-null elements", none, 0, 0b1, -1, -1, false},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := ListIndexOfNulls(xs, tc.x, tc.ne, tc.nx); got != tc.first {
				t.Fatalf("ListIndexOfNulls = %v, want %v", got, tc.first)
			}
			if got := ListLastIndexOfNulls(xs, tc.x, tc.ne, tc.nx); got != tc.last {
				t.Fatalf("ListLastIndexOfNulls = %v, want %v", got, tc.last)
			}
			if got := ListContainsNulls(xs, tc.x, tc.ne, tc.nx); got != tc.contains {
				t.Fatalf("ListContainsNulls = %v, want %v", got, tc.contains)
			}
		})
	}
}

// TestNullsAllocs: the Nulls forms allocate no more than the plain ones (P-346): the bits cost a shift, not an allocation.
func TestToStringNulls(t *testing.T) {
	var none []int
	var noMap map[string]int
	var noSet map[string]struct{}
	var noPtr *[]int
	tests := []struct {
		name string
		v    any
		n    Nulls
		want string
	}{
		// P-416 (Q1020): a value of a type parameter (NullsAll): a nil slice or map is null at every depth
		{"T null list", none, NullsAll, "null"},
		{"T null map", noMap, NullsAll, "null"},
		{"T null set", noSet, NullsAll, "null"},
		{"T empty list", []int{}, NullsAll, "[]"},
		{"T list", []int{1, 2}, NullsAll, "[1, 2]"},
		{"T null element", [][]int{nil, {}, {1}}, NullsAll, "[null, [], [1]]"},
		{"T nil", nil, NullsAll, "null"},
		{"T nil pointer", noPtr, NullsAll, "null"},
		{"T int", 3, NullsAll, "3"},
		{"T double", 3.0, NullsAll, "3.0"},
		// List<T>: the elements only, the top as ToString
		{"List<T> nil top", none, NullsAll &^ 0b1, "[]"},
		{"List<T> null element", [][]int{nil}, NullsAll &^ 0b1, "[null]"},
		// Q1021: List<List<String>> (NullsAll &^ 0b11): a nil element that Go made is the empty list, a nil map value the empty map
		{"non-null nil element", [][]string{nil, {"x"}}, NullsAll &^ 0b11, "[[], [x]]"},
		{"non-null nil top", [][]string(nil), NullsAll &^ 0b11, "[]"},
		{"non-null nil map value", map[string][]string{"a": nil, "b": {"z"}}, NullsAll &^ 0b11, "{a=[], b=[z]}"},
		{"non-null nil map element", []map[string]int{nil}, NullsAll &^ 0b11, "[{}]"},
		{"non-null nil set element", []map[string]struct{}{nil}, NullsAll &^ 0b11, "[[]]"},
		{"non-null nil bytes element", [][]byte{nil, {1}}, NullsAll &^ 0b11, "[[], [1]]"},
		// List<List<String>>?: the top is null, the elements are not
		{"nullable top", [][]string(nil), NullsAll &^ 0b10, "null"},
		{"nullable top, nil element", [][]string{nil}, NullsAll &^ 0b10, "[[]]"},
		// List<List<String>?>: what ToString prints
		{"nullable element", [][]string{nil, {"y"}}, NullsAll &^ 0b1, "[null, [y]]"},
		// List<List<List<String>>>: the depths 1 and 2 non-null, the strings below
		{"depth 2", [][][]string{{nil}, nil}, NullsAll &^ 0b111, "[[[]], []]"},
		// List<List<List<String>?>>: depth 2 nullable
		{"depth 2 nullable", [][][]string{{nil}, nil}, NullsAll &^ 0b11, "[[null], []]"},
		// List<List<Any>>: an Any keeps ToString's text (its nil interface is null, a non-nil one prints what it holds)
		{"any element", [][]any{{nil, []int(nil)}, nil}, NullsAll &^ 0b11, "[[null, []], []]"},
		// a MutableList<Int>? element is a pointer: nil is null with or without a bit
		{"null pointer element", []*[]int{nil, {1}}, NullsAll &^ 0b11, "[null, [1]]"},
		// a value of a class prints its String()
		{"stringer element", [][]any{{nullsText{}}}, NullsAll &^ 0b11, "[[text]]"},
		{"stringer", nullsText{}, NullsAll &^ 0b11, "text"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := ToStringNulls(tc.v, tc.n); got != tc.want {
				t.Fatalf("ToStringNulls(%#v, %b) = %q, want %q", tc.v, tc.n, got, tc.want)
			}
		})
	}
	// the forms the generated code keeps: ToString is NullsAll &^ 0b1, ToStringNull NullsAll
	for _, v := range []any{none, [][]int{nil, {1}}, map[string][]int{"a": nil}, 1, -7, "a", "", 2.0, nil, noPtr, Some([]int(nil)), None[[]int]()} {
		if a, b := ToString(v), ToStringNulls(v, NullsAll&^0b1); a != b {
			t.Fatalf("ToString(%#v) = %q, ToStringNulls(_, NullsAll &^ 0b1) = %q", v, a, b)
		}
		if a, b := ToStringNull(v), ToStringNulls(v, NullsAll); a != b {
			t.Fatalf("ToStringNull(%#v) = %q, ToStringNulls(_, NullsAll) = %q", v, a, b)
		}
	}
}

type nullsText struct{}

func (nullsText) String() string { return "text" }

func TestNullsAllocs(t *testing.T) {
	xs := [][]int{nil, {1}, {}}
	ys := [][]int{nil, {1}, {}}
	tests := []struct {
		name           string
		direct, helper func()
	}{
		{"equals", func() { _ = Equals(xs, ys) }, func() { _ = EqualsNulls(xs, ys, 0b10, 0b10) }},
		{"hash", func() { _ = HashCode(xs) }, func() { _ = HashCodeNulls(xs, 0b10) }},
		{"indexOf", func() { _ = ListIndexOf(xs, []int{2}) }, func() { _ = ListIndexOfNulls(xs, []int{2}, 0b1, 0b1) }},
		{"text", func() { _ = ToString(xs) }, func() { _ = ToStringNulls(xs, NullsAll&^0b11) }},
		{"text T", func() { _ = ToStringNull(xs) }, func() { _ = ToStringNulls(xs, NullsAll) }},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			direct := testing.AllocsPerRun(100, tc.direct)
			helper := testing.AllocsPerRun(100, tc.helper)
			t.Logf("allocations: Nulls form %v, plain form %v", helper, direct)
			if helper > direct {
				t.Fatalf("allocations: Nulls form %v, plain form %v", helper, direct)
			}
		})
	}
}

// BenchmarkEqualsNullsAll compares the equality of generic code (P-405, NullsAll) with the plain Equals it replaced, for values that are no collections and
// for lists.
func BenchmarkEqualsNullsAll(b *testing.B) {
	xs, ys := []int{1, 2, 3}, []int{1, 2, 3}
	cases := []struct {
		name string
		a, c any
	}{
		{"int", 5, 5},
		{"string", "abc", "abc"},
		{"list", xs, ys},
	}
	for _, tc := range cases {
		b.Run(tc.name+"/Equals", func(b *testing.B) {
			for b.Loop() {
				_ = Equals(tc.a, tc.c)
			}
		})
		b.Run(tc.name+"/EqualsNulls", func(b *testing.B) {
			for b.Loop() {
				_ = EqualsNulls(tc.a, tc.c, NullsAll, NullsAll)
			}
		})
	}
}

// BenchmarkToStringNulls: the text of a `List<List<String>>` with the bits of its static type (P-416) against the plain ToString.
func BenchmarkToStringNulls(b *testing.B) {
	rows := [][]string{nil, {"a", "b"}, {"c"}, {}}
	b.Run("ToString", func(b *testing.B) {
		for range b.N {
			_ = ToString(rows)
		}
	})
	b.Run("ToStringNulls", func(b *testing.B) {
		for range b.N {
			_ = ToStringNulls(rows, NullsAll&^0b11)
		}
	})
	// the text of a `T` (Q1020): ToStringNull instead of ToString
	var v any = "text"
	b.Run("T ToString", func(b *testing.B) {
		for range b.N {
			_ = ToString(v)
		}
	})
	b.Run("T ToStringNull", func(b *testing.B) {
		for range b.N {
			_ = ToStringNull(v)
		}
	})
}
