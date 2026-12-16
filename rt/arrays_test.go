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

func TestSortedFloatsNaNLast(t *testing.T) {
	nan := math.NaN()
	got := Sorted([]float64{2, nan, -1, 0})
	if got[0] != -1 || got[1] != 0 || got[2] != 2 || got[3] == got[3] {
		t.Errorf("Sorted = %v, want -1 0 2 NaN (NaN last, as Kotlin)", got)
	}
	if got := Sorted([]float64(nil)); got == nil || len(got) != 0 {
		t.Errorf("Sorted(nil) = %#v, want a non-nil empty slice", got)
	}
}

func TestSortedDescending(t *testing.T) {
	nan := math.NaN()
	cases := []struct {
		name string
		in   []float64
		want []float64
	}{
		{"plain", []float64{1, 3, 2}, []float64{3, 2, 1}},
		{"NaN first", []float64{1, nan, 3}, []float64{nan, 3, 1}},
		{"signed zero", []float64{0, math.Copysign(0, -1)}, []float64{0, math.Copysign(0, -1)}},
		{"empty", []float64{}, []float64{}},
		{"nil", nil, []float64{}},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			got := SortedDescending(c.in)
			if got == nil || len(got) != len(c.want) {
				t.Fatalf("got %#v, want %v", got, c.want)
			}
			for i := range got {
				if !EqDouble(got[i], c.want[i]) {
					t.Errorf("got %v, want %v", got, c.want)
				}
			}
		})
	}
	in := []int{2, 3, 1}
	if got := SortedDescendingOrdered(in); !slices.Equal(got, []int{3, 2, 1}) || in[0] != 2 {
		t.Errorf("SortedDescendingOrdered(%v) = %v: sorted copy expected", in, got)
	}
	if got := SortedDescendingOrdered([]string(nil)); got == nil || len(got) != 0 {
		t.Errorf("SortedDescendingOrdered(nil) = %#v, want a non-nil empty slice", got)
	}
}

func TestSortDescendingInPlace(t *testing.T) {
	ints := []int{2, 9, 4}
	SortDescendingOrdered(ints)
	if !slices.Equal(ints, []int{9, 4, 2}) {
		t.Errorf("SortDescendingOrdered = %v", ints)
	}
	fs := []float64{1, math.NaN(), 3}
	SortDescendingFunc(fs)
	if fs[0] == fs[0] || fs[1] != 3 || fs[2] != 1 {
		t.Errorf("SortDescendingFunc = %v, want NaN 3 1", fs)
	}
}

func TestSliceRange(t *testing.T) {
	a := []int{10, 20, 30, 40}
	tests := []struct {
		name string
		got  []int
		want []int
	}{
		{"inclusive", SliceRange(a, 1, 2), []int{20, 30}},
		{"until", SliceRangeUntil(a, 0, 4), []int{10, 20, 30, 40}},
		{"empty inclusive", SliceRange(a, 2, 1), []int{}},
		{"empty until", SliceRangeUntil(a, 3, 3), []int{}},
		{"empty out of bounds", SliceRange(a, 9, 1), []int{}},
	}
	for _, tc := range tests {
		if tc.got == nil || !slices.Equal(tc.got, tc.want) {
			t.Errorf("%s = %v, want %v", tc.name, tc.got, tc.want)
		}
	}
	got := SliceRange(a, 0, 1)
	got[0] = 99
	if a[0] != 10 {
		t.Errorf("SliceRange shares memory with the array: %v", a)
	}
}

func TestSameArray(t *testing.T) {
	a := make([]int8, 4)
	b := make([]int8, 4)
	var nilA, nilB []int8
	tests := []struct {
		name string
		x, y []int8
		want bool
	}{
		{"same", a, a, true},
		{"copy", a, b, false},
		{"full view", a[0:4], a, true},
		{"shorter view", a[:2], a, false},
		{"offset view", a[1:], a, false},
		{"nil nil", nilA, nilB, true},
	}
	for _, tc := range tests {
		if got := SameArray(tc.x, tc.y); got != tc.want {
			t.Errorf("%s: SameArray = %v, want %v", tc.name, got, tc.want)
		}
	}
}
