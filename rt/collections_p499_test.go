package rt

import (
	"slices"
	"testing"
)

func TestArrayDequeWrapsAround(t *testing.T) {
	cases := []struct {
		name string
		ops  func(d *ArrayDeque[int])
		want []int
	}{
		{"add at both ends", func(d *ArrayDeque[int]) { d.AddFirst(2); d.AddLast(3); d.AddFirst(1) }, []int{1, 2, 3}},
		{"remove at both ends", func(d *ArrayDeque[int]) {
			for i := range 20 {
				d.AddLast(i)
			}
			for range 9 {
				d.RemoveFirst()
				d.RemoveLast()
			}
		}, []int{9, 10}},
		{"insert and remove inside", func(d *ArrayDeque[int]) { d.AddLast(1); d.AddLast(3); d.Insert(1, 2); d.RemoveAt(0) }, []int{2, 3}},
		{"clear", func(d *ArrayDeque[int]) { d.AddLast(1); d.Clear() }, nil},
	}
	for _, c := range cases {
		d := &ArrayDeque[int]{}
		c.ops(d)
		var got []int
		for i := range d.Len() {
			got = append(got, d.Get(i))
		}
		if !slices.Equal(got, c.want) {
			t.Errorf("%s: %v, want %v", c.name, got, c.want)
		}
	}
}

func TestListIteratorChangesTheList(t *testing.T) {
	xs := []int{1, 2, 3}
	it := MutableListIteratorOf(&xs, 0)
	for it.HasNext() {
		x := it.Next()
		if x == 2 {
			it.Remove()
			continue
		}
		it.Set(x * 10)
		if x == 3 {
			it.Add(4)
		}
	}
	if want := []int{10, 30, 4}; !slices.Equal(xs, want) {
		t.Errorf("%v, want %v", xs, want)
	}
}
