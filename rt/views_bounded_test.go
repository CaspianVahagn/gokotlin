package rt

import (
	"slices"
	"testing"
)

// A loop that appends to the collection it walks through a view ends: a walk gives at most the elements there were when it began.
func TestViewWalksEndWhenTheSourceGrows(t *testing.T) {
	list := []int{1, 2}
	deque := &ArrayDeque[int]{}
	deque.AddLast(1)
	deque.AddLast(2)
	cases := []struct {
		name string
		src  Iterable[int]
		add  func(int)
		size func() int
	}{
		{"list view", PtrIterable(&list), func(x int) { list = append(list, x) }, func() int { return len(list) }},
		{"deque", deque, deque.AddLast, deque.Len},
	}
	for _, c := range cases {
		var got []int
		for it := c.src.Iterator(); it.HasNext() && len(got) < 100; {
			x := it.Next()
			got = append(got, x)
			c.add(x)
		}
		if !slices.Equal(got, []int{1, 2}) || c.size() != 4 {
			t.Errorf("%s: walked %v, size %d", c.name, got, c.size())
		}
	}
}

func TestSetAndMapSequencesEndWhenTheSourceGrows(t *testing.T) {
	set := map[int]struct{}{1: {}, 2: {}}
	steps := 0
	for x := range SeqOfSet(set) {
		set[x+1000*(steps+1)] = struct{}{}
		if steps++; steps > 100 {
			break
		}
	}
	m := map[int]int{1: 1, 2: 2}
	entries := 0
	for e := range SeqOfMap(m) {
		m[e.Key+1000*(entries+1)] = e.Value
		if entries++; entries > 100 {
			break
		}
	}
	if steps != 2 || entries != 2 {
		t.Errorf("set %d steps, map %d", steps, entries)
	}
}
