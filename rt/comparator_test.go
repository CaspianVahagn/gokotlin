package rt

import (
	"slices"
	"testing"
)

type byLen struct{}

func (byLen) Compare(a, b string) int { return len(a) - len(b) }

func TestComparator(t *testing.T) {
	tests := []struct {
		name string
		cmp  Comparator[string]
		in   []string
		want []string
	}{
		{"func", ComparatorFunc[string](func(a, b string) int { return len(b) - len(a) }), []string{"a", "ccc", "bb"}, []string{"ccc", "bb", "a"}},
		{"struct", byLen{}, []string{"ccc", "a", "bb"}, []string{"a", "bb", "ccc"}},
		{"stable", byLen{}, []string{"b", "a", "cc"}, []string{"b", "a", "cc"}},
		{"empty", byLen{}, nil, nil},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			got := slices.Clone(tt.in)
			slices.SortStableFunc(got, tt.cmp.Compare)
			if !slices.Equal(got, tt.want) {
				t.Errorf("got %v, want %v", got, tt.want)
			}
		})
	}
}

func TestCompareValues(t *testing.T) {
	tests := []struct {
		name string
		a, b any
		want int
	}{
		{"ints", 1, 2, -1},
		{"strings", "b", "a", 1},
		{"equal", 2.5, 2.5, 0},
		{"nil first", nil, 1, -1},
		{"nil last", 1, nil, 1},
		{"both nil", nil, nil, 0},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			got := CompareValues(tt.a, tt.b)
			if (got < 0) != (tt.want < 0) || (got > 0) != (tt.want > 0) {
				t.Errorf("CompareValues(%v, %v) = %d, want sign of %d", tt.a, tt.b, got, tt.want)
			}
		})
	}
}

func TestWithIndex(t *testing.T) {
	got := WithIndex([]string{"a", "b"})
	want := []IndexedValue[string]{{0, "a"}, {1, "b"}}
	if !slices.Equal(got, want) {
		t.Errorf("got %v, want %v", got, want)
	}
	if got := WithIndex[int](nil); got == nil || len(got) != 0 {
		t.Errorf("nil input must give an empty non-nil list, got %#v", got)
	}
	if s := got; s != nil && (IndexedValue[string]{1, "x"}).String() != "IndexedValue(index=1, value=x)" {
		t.Errorf("String: %s", (IndexedValue[string]{1, "x"}).String())
	}
}
