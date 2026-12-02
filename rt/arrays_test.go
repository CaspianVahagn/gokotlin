package rt

import (
	"math"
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

func TestSortedOrdered(t *testing.T) {
	in := []int{3, 1, 2}
	if got := SortedOrdered(in); !slices.Equal(got, []int{1, 2, 3}) || in[0] != 3 {
		t.Errorf("SortedOrdered(%v) = %v: sorted copy expected", in, got)
	}
	if got := SortedOrdered([]string(nil)); got == nil || len(got) != 0 {
		t.Errorf("SortedOrdered(nil) = %#v, want a non-nil empty slice", got)
	}
	if got := SortedOrdered([]string{}); got == nil {
		t.Errorf("SortedOrdered(empty) is nil")
	}
}

func TestSortInPlace(t *testing.T) {
	nan := math.NaN()
	got := []float64{2, nan, -1, 0}
	SortInPlace(got)
	if got[0] != -1 || got[1] != 0 || got[2] != 2 || got[3] == got[3] {
		t.Errorf("SortInPlace = %v, want -1 0 2 NaN (NaN last, as Kotlin)", got)
	}
}

func TestCopyInto(t *testing.T) {
	cases := []struct {
		name               string
		src, dst           []int
		offset, start, end int
		want               []int
	}{
		{"whole", []int{1, 2}, []int{0, 0, 0}, 0, 0, 2, []int{1, 2, 0}},
		{"offset", []int{1, 2}, []int{0, 0, 0}, 1, 0, 2, []int{0, 1, 2}},
		{"range", []int{1, 2, 3}, []int{0, 0}, 0, 1, 3, []int{2, 3}},
		{"empty range", []int{1}, []int{9}, 0, 0, 0, []int{9}},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			got := CopyInto(c.src, c.dst, c.offset, c.start, c.end)
			if !slices.Equal(got, c.want) || &got[0] != &c.dst[0] {
				t.Errorf("CopyInto = %v, want %v in the destination", got, c.want)
			}
		})
	}
	shift := []int{1, 2, 3, 4}
	CopyInto(shift, shift, 1, 0, 3)
	if !slices.Equal(shift, []int{1, 1, 2, 3}) {
		t.Errorf("overlapping CopyInto = %v, want [1 1 2 3]", shift)
	}
	func() {
		defer func() {
			if recover() == nil {
				t.Errorf("CopyInto past the destination did not panic")
			}
		}()
		CopyInto([]int{1, 2, 3}, []int{0}, 0, 0, 3)
	}()
}
