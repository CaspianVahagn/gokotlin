package rt

import (
	"fmt"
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

func TestPtrIterableIteratorSeesAppend(t *testing.T) {
	xs := []int{1}
	it := PtrIterable[int](&xs).Iterator()
	if it.Next() != 1 || it.HasNext() {
		t.Fatalf("one element first")
	}
	xs = append(xs, 2)
	if !it.HasNext() || it.Next() != 2 || it.HasNext() {
		t.Fatalf("an iterator reads the current list")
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
