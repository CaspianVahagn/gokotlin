package rt

import "testing"

func TestContentsDiff(t *testing.T) {
	cases := []struct {
		name, got, want string
	}{
		{"element", IterableDiff([]int{1, 2}, []int{1, 3}), "Iterable elements differ at index 1. Expected element <2>, actual element <3>."},
		{"shorter", IterableDiff([]int{1, 2}, []int{1}), "Iterable lengths differ. Expected length is bigger than 1, actual length is 1."},
		{"longer", IterableDiff([]int{1}, []int{1, 2}), "Iterable lengths differ. Expected length is 1, actual length is bigger than 1."},
		{"size", ArrayDiff([]int{1, 2}, []int{1}), "Array sizes differ. Expected size is 2, actual size is 1.\nExpected <[1, 2]>, actual <[1]>."},
		{"array element", ArrayDiff([]string{"a", "b"}, []string{"a", "c"}), "Array elements differ at index 1. Expected element <b>, actual element <c>.\nExpected <[a, b]>, actual <[a, c]>."},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			if c.got != c.want {
				t.Errorf("got %q, want %q", c.got, c.want)
			}
		})
	}
}
