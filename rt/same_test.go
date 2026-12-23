package rt

import (
	"errors"
	"testing"
)

type samePlain struct{ n int }

type sameEqual struct{ n int }

func (s *sameEqual) Equals(other any) bool { o, ok := other.(*sameEqual); return ok && o.n == s.n }

type sameIds []int

func (s sameIds) Equals(other any) bool { o, ok := other.(sameIds); return ok && len(o) == len(s) }

func TestSame(t *testing.T) {
	p, q := &samePlain{1}, &samePlain{1}
	e, f := &sameEqual{1}, &sameEqual{1}
	xs := []int{1, 2}
	ptr := &xs
	m := map[string]int{"a": 1}
	made := func(n int) func() int { return func() int { return n } }
	c, d := made(1), made(1)
	err := errors.New("x")
	var none *samePlain
	for _, tc := range []struct {
		name string
		a, b any
		want bool
	}{
		{"one pointer", p, p, true},
		{"two pointers", p, q, false},
		{"equals does not count", e, f, false},
		{"one object with equals", e, e, true},
		{"one slice", xs, xs, true},
		{"equal slices", xs, []int{1, 2}, false},
		{"a part of a slice", xs, xs[:1], false},
		{"nil and empty slice", []int(nil), []int{}, false},
		{"nil slices", []int(nil), []int(nil), true},
		{"one mutable list", ptr, ptr, true},
		{"two mutable lists over one slice", ptr, &[]int{1, 2}, false},
		{"one map", m, m, true},
		{"equal maps", m, map[string]int{"a": 1}, false},
		{"one closure", c, c, true},
		{"two closures of one literal", c, d, false},
		{"ints", 1000, 1000, true},
		{"different ints", 1, 2, false},
		{"int and long", 1, int64(1), false},
		{"strings", "ab", "a" + string('b'), true},
		{"boxes", Ptr(5), Ptr(5), true},
		{"a box and its value", Ptr(5), 5, true},
		{"value class over a list", sameIds{1}, sameIds{1}, true},
		{"nulls", nil, nil, true},
		{"typed null", none, nil, true},
		{"null and a value", none, p, false},
		{"one Go error, wrapped twice", WrapError(err), WrapError(err), true},
		{"two Go errors", WrapError(err), WrapError(errors.New("x")), false},
		{"one slice of different types", xs, []int8{1, 2}, false},
	} {
		if got := Same(tc.a, tc.b); got != tc.want {
			t.Errorf("%s: Same(%v, %v) = %v, want %v", tc.name, tc.a, tc.b, got, tc.want)
		}
	}
}
