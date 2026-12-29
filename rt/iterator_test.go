package rt

import (
	"fmt"
	"math"
	"slices"
	"testing"
)

// countIt is a class of the user's code that implements Iterator<Int>: its methods are the Go methods of the interface.
type countIt struct{ left int }

func (c *countIt) HasNext() bool { return c.left > 0 }

func (c *countIt) Next() int {
	c.left--
	return c.left + 1
}

// countdown is a class of the user's code that implements Iterable<Int>: its method Iterator() returns the iterator.
type countdown struct{ from int }

func (c *countdown) Iterator() Iterator[int] { return &countIt{left: c.from} }

var _ Iterator[int] = (*countIt)(nil)

func TestIteratorLoop(t *testing.T) {
	cases := []struct {
		name string
		xs   *countdown
		want []int
	}{
		{"empty", &countdown{from: 0}, nil},
		{"three", &countdown{from: 3}, []int{3, 2, 1}},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			var got []int
			for it := tc.xs.Iterator(); it.HasNext(); {
				got = append(got, it.Next())
			}
			if len(got) != len(tc.want) {
				t.Fatalf("got %v, want %v", got, tc.want)
			}
			for i := range got {
				if got[i] != tc.want[i] {
					t.Fatalf("got %v, want %v", got, tc.want)
				}
			}
		})
	}
}

func TestSliceIterable(t *testing.T) {
	cases := []struct {
		name string
		xs   []int
		want []int
	}{
		{"empty", nil, nil},
		{"three", []int{4, 5, 6}, []int{4, 5, 6}},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			var got []int
			var xs Iterable[int] = SliceIterable[int](tc.xs)
			for it := xs.Iterator(); it.HasNext(); {
				got = append(got, it.Next())
			}
			if len(got) != len(tc.want) {
				t.Fatalf("got %v, want %v", got, tc.want)
			}
			for i := range got {
				if got[i] != tc.want[i] {
					t.Fatalf("got %v, want %v", got, tc.want)
				}
			}
		})
	}
}

func TestSliceIterableExhausted(t *testing.T) {
	defer func() {
		if _, ok := recover().(NoSuchElementException); !ok {
			t.Fatalf("Next on an exhausted iterator did not throw NoSuchElementException")
		}
	}()
	SliceIterable[int](nil).Iterator().Next()
}

func TestIterableOrNil(t *testing.T) {
	if IterableOrNil[int](nil) != nil {
		t.Fatalf("a nil list is a null Iterable")
	}
	if IterableOrNil([]int{1}) == nil {
		t.Fatalf("a list is an Iterable")
	}
}

// bag is a class of the user's code that implements Iterable<Int> over a list it can grow, with a toString.
type bag struct{ xs []int }

func (b *bag) Iterator() Iterator[int] { return SliceIterable[int](b.xs).Iterator() }

func (b *bag) String() string { return "bag" }

func TestWidenIterable(t *testing.T) {
	cases := []struct {
		name string
		xs   Iterable[int]
		want []any
	}{
		{"empty", &countdown{from: 0}, nil},
		{"three", &countdown{from: 3}, []any{3, 2, 1}},
		{"slice", SliceIterable[int]([]int{7}), []any{7}},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			var got []any
			for it := WidenIterable[any](tc.xs).Iterator(); it.HasNext(); {
				got = append(got, it.Next())
			}
			if len(got) != len(tc.want) {
				t.Fatalf("got %v, want %v", got, tc.want)
			}
			for i := range got {
				if got[i] != tc.want[i] {
					t.Fatalf("got %v, want %v", got, tc.want)
				}
			}
		})
	}
}

func TestWidenIterableBoxes(t *testing.T) {
	it := WidenIterable[*int](Iterable[int](&countdown{from: 1})).Iterator()
	if p := it.Next(); p == nil || *p != 1 {
		t.Fatalf("an Int as an Int? is its box, got %v", p)
	}
}

func TestWidenIterableNil(t *testing.T) {
	var none *countdown
	if WidenIterable[any, int](none) != nil {
		t.Fatalf("a null class reference is a null Iterable")
	}
	if WidenIterable[any, int](nil) != nil {
		t.Fatalf("a nil Iterable is a null Iterable")
	}
}

func TestWidenIterableIsAView(t *testing.T) {
	b := &bag{xs: []int{1}}
	w := WidenIterable[any, int](b)
	b.xs = append(b.xs, 2)
	n := 0
	for it := w.Iterator(); it.HasNext(); it.Next() {
		n++
	}
	if n != 2 {
		t.Fatalf("the view sees a later element: got %d elements", n)
	}
	cases := []struct {
		name string
		got  any
		want any
	}{
		{"equals view and object", Equals(w, b), true},
		{"equals object and view", Equals(b, w), true},
		{"equals other object", Equals(w, &bag{}), false},
		{"hashCode", HashCode(w), HashCode(b)},
		{"toString", ToString(w), "bag"},
		{"String", w.(interface{ String() string }).String(), "bag"},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if tc.got != tc.want {
				t.Fatalf("got %v, want %v", tc.got, tc.want)
			}
		})
	}
}

func TestUnview(t *testing.T) {
	b := &bag{}
	cases := []struct {
		name string
		v    any
		want any
	}{
		{"view", WidenIterable[any, int](b), b},
		{"object", b, b},
		{"nil", nil, nil},
		{"value", 3, 3},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if got := Unview(tc.v); got != tc.want {
				t.Fatalf("got %v, want %v", got, tc.want)
			}
		})
	}
}

// cursor is a class of the user's code that implements Iterator<Int> with a toString that shows its position.
type cursor struct{ at, n int }

func (c *cursor) HasNext() bool { return c.at < c.n }

func (c *cursor) Next() int {
	c.at++
	return c.at
}

func (c *cursor) String() string { return fmt.Sprintf("cursor(%d/%d)", c.at, c.n) }

func TestWidenIterator(t *testing.T) {
	cases := []struct {
		name string
		it   Iterator[int]
		want []any
	}{
		{"empty", &cursor{n: 0}, nil},
		{"three", &cursor{n: 3}, []any{1, 2, 3}},
		{"countdown", &countIt{left: 2}, []any{2, 1}},
		{"slice", SliceIterable[int]([]int{7}).Iterator(), []any{7}},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			var got []any
			for it := WidenIterator[any](tc.it); it.HasNext(); {
				got = append(got, it.Next())
			}
			if len(got) != len(tc.want) {
				t.Fatalf("got %v, want %v", got, tc.want)
			}
			for i := range got {
				if got[i] != tc.want[i] {
					t.Fatalf("got %v, want %v", got, tc.want)
				}
			}
		})
	}
}

func TestWidenIteratorBoxes(t *testing.T) {
	it := WidenIterator[*int](Iterator[int](&cursor{n: 1}))
	if p := it.Next(); p == nil || *p != 1 {
		t.Fatalf("an Int as an Int? is its box, got %v", p)
	}
}

func TestWidenIteratorNil(t *testing.T) {
	var none *cursor
	if WidenIterator[any, int](none) != nil {
		t.Fatalf("a null class reference is a null Iterator")
	}
	if WidenIterator[any, int](nil) != nil {
		t.Fatalf("a nil Iterator is a null Iterator")
	}
}

func TestWidenIteratorIsAView(t *testing.T) {
	c := &cursor{n: 3}
	w := WidenIterator[any, int](c)
	c.Next()
	if got := w.Next(); got != 2 {
		t.Fatalf("the view shares the state of the iterator: got %v, want 2", got)
	}
	if c.at != 2 {
		t.Fatalf("a Next of the view advances the iterator: at %d, want 2", c.at)
	}
	cases := []struct {
		name string
		got  any
		want any
	}{
		{"equals view and object", Equals(w, c), true},
		{"equals object and view", Equals(c, w), true},
		{"equals other object", Equals(w, &cursor{}), false},
		{"hashCode", HashCode(w), HashCode(c)},
		{"toString", ToString(w), "cursor(2/3)"},
		{"String", w.(interface{ String() string }).String(), "cursor(2/3)"},
		{"Unview", Unview(w), any(c)},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if tc.got != tc.want {
				t.Fatalf("got %v, want %v", tc.got, tc.want)
			}
		})
	}
}

// collect is every element of xs, in order.
func collect[T any](xs Iterable[T]) []T {
	var out []T
	for it := xs.Iterator(); it.HasNext(); {
		out = append(out, it.Next())
	}
	return out
}

func TestPtrIterableIsAView(t *testing.T) {
	cases := []struct {
		name   string
		start  []int
		change func(p *[]int)
		want   string
	}{
		{"append", []int{1, 2, 3}, func(p *[]int) { *p = append(*p, 4) }, "[1, 2, 3, 4]"},
		{"append to empty", []int{}, func(p *[]int) { *p = append(*p, 1) }, "[1]"},
		{"append to nil slice", nil, func(p *[]int) { *p = append(*p, 1) }, "[1]"},
		{"set", []int{1, 2}, func(p *[]int) { (*p)[0] = 9 }, "[9, 2]"},
		{"remove", []int{1, 2, 3}, func(p *[]int) { *p = (*p)[:1] }, "[1]"},
		{"clear", []int{1, 2}, func(p *[]int) { *p = (*p)[:0] }, "[]"},
		{"no change", []int{5}, func(p *[]int) {}, "[5]"},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			p := &tc.start
			v := PtrIterable[int](p)
			tc.change(p)
			if got := ToString(collect(v)); got != tc.want {
				t.Fatalf("elements %s, want %s", got, tc.want)
			}
			if got := ToString(v); got != tc.want {
				t.Fatalf("toString %s, want %s", got, tc.want)
			}
			if !Equals(v, p) || !Equals(p, v) || !Equals(v, *p) {
				t.Fatalf("the view equals its list")
			}
			if HashCode(v) != HashCode(p) {
				t.Fatalf("hashCode %d, want %d", HashCode(v), HashCode(p))
			}
		})
	}
}

func TestPtrIterableIteratorEndsAtItsLength(t *testing.T) {
	xs := []int{1}
	v := PtrIterable[int](&xs)
	xs = append(xs, 2)
	it := v.Iterator()
	xs = append(xs, 3)
	if it.Next() != 1 || it.Next() != 2 || it.HasNext() {
		t.Fatalf("the two elements the list had when the iterator was made")
	}
	defer func() {
		if recover() == nil {
			t.Fatalf("Next after the end throws NoSuchElementException")
		}
	}()
	it.Next()
}

func TestPtrIterableNil(t *testing.T) {
	if PtrIterable[int](nil) != nil {
		t.Fatalf("a null MutableList is a null Iterable")
	}
}

func TestViewOfAView(t *testing.T) {
	xs := []int{1}
	w := WidenIterable[any, int](PtrIterable[int](&xs))
	xs = append(xs, 2)
	cases := []struct {
		name string
		got  any
		want any
	}{
		{"elements", ToString(collect(w)), "[1, 2]"},
		{"toString", ToString(w), "[1, 2]"},
		{"equals list", Equals(w, &xs), true},
		{"equals list reversed", Equals([]int{1, 2}, w), true},
		{"equals other list", Equals(w, []int{1}), false},
		{"hashCode", HashCode(w), HashCode(xs)},
		{"unview", Unview(w) == any(&xs), true},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if tc.got != tc.want {
				t.Fatalf("got %v, want %v", tc.got, tc.want)
			}
		})
	}
}

// drain walks it to its end through the interface.
func drain[T any](it Iterator[T]) []T {
	out := []T{}
	for it.HasNext() {
		out = append(out, it.Next())
	}
	return out
}

func TestSetIterable(t *testing.T) {
	set := map[int]struct{}{3: {}, 1: {}, 2: {}}
	xs := SetIterable(set)
	for range 2 { // a view: every walk starts again
		got := drain(xs.Iterator())
		slices.Sort(got)
		if !slices.Equal(got, []int{1, 2, 3}) {
			t.Errorf("elements: got %v", got)
		}
	}
	delete(set, 1)
	if got := drain(xs.Iterator()); len(got) != 2 {
		t.Errorf("a later change of the set is not seen: got %v", got)
	}
	if one := SetIterable(map[string]struct{}{"a": {}}); ToString(one) != "[a]" || !Equals(one, map[string]struct{}{"a": {}}) {
		t.Errorf("text or equality of the view is not the set's: %s", ToString(one))
	}
	if SetIterable[int](nil) != nil || SetIterableBy(nil, func(k int) string { return "" }) != nil {
		t.Error("the view of a null set is not nil")
	}
	texts := drain(SetIterableBy(map[int]struct{}{7: {}}, func(k int) string { return "n" + ToString(k) }).Iterator())
	if !slices.Equal(texts, []string{"n7"}) {
		t.Errorf("SetIterableBy: got %v", texts)
	}
}

func TestHashSetIterator(t *testing.T) {
	var xs Iterable[float64] = HashSetOf(2.5, 1.5, 2.5)
	if got := drain(xs.Iterator()); !slices.Equal(got, []float64{2.5, 1.5}) {
		t.Errorf("got %v", got)
	}
}

func TestIndexedIterable(t *testing.T) {
	xs := IndexedIterable[string](SliceIterable[string]{"a", "b"})
	for range 2 {
		got := drain(xs.Iterator())
		if len(got) != 2 || got[0] != (IndexedValue[string]{0, "a"}) || got[1] != (IndexedValue[string]{1, "b"}) {
			t.Errorf("got %v", got)
		}
	}
}

func TestRangeIterator(t *testing.T) {
	tests := []struct {
		name        string
		first, last int
		step        int
		want        []int
	}{
		{"up", 1, 3, 1, []int{1, 2, 3}},
		{"one", 4, 4, 1, []int{4}},
		{"empty", 5, 1, 1, []int{}},
		{"step passes last", 1, 6, 2, []int{1, 3, 5}},
		{"down", 3, 1, -1, []int{3, 2, 1}},
		{"down by 2", 6, 1, -2, []int{6, 4, 2}},
		{"empty down", 1, 5, -1, []int{}},
		{"to the limit", math.MaxInt - 1, math.MaxInt, 1, []int{math.MaxInt - 1, math.MaxInt}},
		{"step over the limit", math.MaxInt - 1, math.MaxInt, 5, []int{math.MaxInt - 1}},
		{"down to the limit", math.MinInt + 1, math.MinInt, -1, []int{math.MinInt + 1, math.MinInt}},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			if got := drain(RangeIterator(tt.first, tt.last, tt.step)); !slices.Equal(got, tt.want) {
				t.Errorf("got %v, want %v", got, tt.want)
			}
		})
	}
	if got := drain(RangeIterator('a', 'c', 1)); string(got) != "abc" {
		t.Errorf("runes: got %q", string(got))
	}
	if got := drain(RangeIterator[uint](2, 0, -1)); !slices.Equal(got, []uint{2, 1, 0}) {
		t.Errorf("unsigned down: got %v", got)
	}
	if got := drain(UntilIterator[uint](0, 0, 1)); len(got) != 0 {
		t.Errorf("0u until 0u: got %v", got)
	}
	if got := drain(UntilIterator(0, 3, 1)); !slices.Equal(got, []int{0, 1, 2}) {
		t.Errorf("0 until 3: got %v", got)
	}
	if got := drain(UntilIterator(0, 5, -2)); !slices.Equal(got, []int{4, 2, 0}) {
		t.Errorf("(0 until 5).reversed() step 2: got %v", got)
	}
	if got := drain(UntilIterator(0, math.MinInt, -1)); len(got) != 0 {
		t.Errorf("(0 until the least Int).reversed(): got %v", got)
	}
}

func TestRangeIteratorPastTheEnd(t *testing.T) {
	defer func() {
		if _, ok := recover().(NoSuchElementException); !ok {
			t.Error("next() after the last element does not throw NoSuchElementException")
		}
	}()
	it := RangeIterator(1, 1, 1)
	it.Next()
	it.Next()
}

func TestRangeCap(t *testing.T) {
	for _, tt := range []struct{ first, last, step, want int }{
		{1, 5, 1, 5}, {5, 1, 1, 0}, {5, 1, -2, 3}, {0, 1 << 40, 1, maxRangeCap}, {math.MinInt, math.MaxInt, 1, maxRangeCap},
	} {
		if got := RangeCap(tt.first, tt.last, tt.step); got != tt.want {
			t.Errorf("RangeCap(%d, %d, %d) = %d, want %d", tt.first, tt.last, tt.step, got, tt.want)
		}
	}
}

func TestIteratorWithIndex(t *testing.T) {
	tests := []struct {
		name  string
		xs    []string
		taken int
		want  []IndexedValue[string]
	}{
		{"all", []string{"a", "b"}, 0, []IndexedValue[string]{{0, "a"}, {1, "b"}}},
		{"partly read counts from 0", []string{"a", "b", "c"}, 1, []IndexedValue[string]{{0, "b"}, {1, "c"}}},
		{"empty", nil, 0, nil},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			it := SliceIterable[string](tt.xs).Iterator()
			for range tt.taken {
				it.Next()
			}
			if got := drain(IteratorWithIndex(it)); !slices.Equal(got, tt.want) {
				t.Errorf("got %v, want %v", got, tt.want)
			}
		})
	}
}

func TestUnwiden(t *testing.T) {
	c := &cursor{n: 2}
	inner := WidenIterator[any, int](c)
	if got := Unwiden[*cursor](WidenIterator[any, int](c)); got != c {
		t.Errorf("behind a view: %v", got)
	}
	if got := Unwiden[*cursor](c); got != c {
		t.Errorf("no view: %v", got)
	}
	if got := Unwiden[Iterator[any]](inner); got != inner {
		t.Errorf("a view that is the wanted type stays: %v", got)
	}
}

// P-815: the iterators of `withIndex()` over a list: the element is read when it is taken, and what is added before the walk is seen through the pointer.
func TestIndexedIterableOfLists(t *testing.T) {
	list := []string{"a", "b"}
	sources := map[string]Iterable[string]{"slice": SliceIterable[string](list), "pointer": PtrIterable(&list), "other": SetIterable(map[string]struct{}{"a": {}})}
	for name, src := range sources {
		t.Run(name, func(t *testing.T) {
			it := IndexedIterable(src).Iterator()
			for i := 0; it.HasNext(); i++ {
				if e := it.Next(); e.Index != i || e.Value != []string{"a", "b"}[i] {
					t.Errorf("element %d: %v", i, e)
				}
			}
			defer func() {
				if _, ok := recover().(NoSuchElementException); !ok {
					t.Error("Next at the end must throw NoSuchElementException")
				}
			}()
			it.Next()
		})
	}
	view := IndexedIterable(PtrIterable(&list))
	list = append(list, "c")
	it := view.Iterator()
	it.Next()
	list[1] = "x"
	if e := it.Next(); e != (IndexedValue[string]{1, "x"}) {
		t.Errorf("a write during the walk: %v", e)
	}
	if e := it.Next(); e != (IndexedValue[string]{2, "c"}) || it.HasNext() {
		t.Errorf("an element added before the walk: %v", e)
	}
	if s := (IndexedValue[string]{1, "x"}).String(); s != "IndexedValue(index=1, value=x)" {
		t.Errorf("String: %s", s)
	}
}
