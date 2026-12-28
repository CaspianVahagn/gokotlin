package rt

import "testing"

func TestSameArrayDeque(t *testing.T) {
	a, b := NewArrayDeque[int](), NewArrayDeque[int]()
	a.AddLast(1)
	b.AddLast(1)
	var null *ArrayDeque[int]
	for _, c := range []struct {
		name string
		x, y any
		want bool
	}{
		{"itself", a, a, true},
		{"equal elements", a, b, false},
		{"both empty", NewArrayDeque[int](), NewArrayDeque[int](), false},
		{"null", null, nil, true},
		{"null and a deque", null, a, false},
		{"as a wider Iterable", WidenIterable[any, int](a), a, true},
	} {
		if got := Same(c.x, c.y); got != c.want {
			t.Errorf("%s: Same = %v, want %v", c.name, got, c.want)
		}
	}
	if !Equals(a, b) {
		t.Error("two deques with equal elements must be equal")
	}
}
