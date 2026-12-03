package rt

import "testing"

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
