package rt

import (
	"slices"
	"testing"
)

func TestResize(t *testing.T) {
	cases := []struct {
		name string
		in   []int
		n    int
		want []int
	}{
		{"longer pads with zeros", []int{1, 2}, 4, []int{1, 2, 0, 0}},
		{"shorter cuts", []int{1, 2, 3}, 2, []int{1, 2}},
		{"same size copies", []int{1, 2}, 2, []int{1, 2}},
		{"empty", nil, 0, []int{}},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			got := Resize(c.in, c.n)
			if !slices.Equal(got, c.want) {
				t.Errorf("Resize(%v, %d) = %v, want %v", c.in, c.n, got, c.want)
			}
			if len(c.in) > 0 && len(got) > 0 && &got[0] == &c.in[0] {
				t.Errorf("Resize shares the backing array")
			}
		})
	}
}
