package rt

import (
	"cmp"
	"slices"
	"testing"
)

func TestHasKey(t *testing.T) {
	m := map[string]int{"a": 0}
	set := map[int]struct{}{1: {}}
	var nilMap map[string]int
	for _, tc := range []struct {
		name string
		got  bool
		want bool
	}{
		{"present with zero value", HasKey(m, "a"), true},
		{"absent", HasKey(m, "b"), false},
		{"set member", HasKey(set, 1), true},
		{"set non-member", HasKey(set, 2), false},
		{"nil map", HasKey(nilMap, "a"), false},
	} {
		if tc.got != tc.want {
			t.Errorf("%s: got %v, want %v", tc.name, tc.got, tc.want)
		}
	}
}

func TestGetOrDefault(t *testing.T) {
	m := map[string]int{"a": 0, "b": 2}
	for _, tc := range []struct {
		key  string
		def  int
		want int
	}{
		{"a", 9, 0},
		{"b", 9, 2},
		{"c", 9, 9},
	} {
		if got := GetOrDefault(m, tc.key, tc.def); got != tc.want {
			t.Errorf("GetOrDefault(%q, %d) = %d, want %d", tc.key, tc.def, got, tc.want)
		}
	}
}

func TestGetValue(t *testing.T) {
	m := map[string]int{"a": 1}
	if got := GetValue(m, "a"); got != 1 {
		t.Errorf("GetValue(a) = %d, want 1", got)
	}
	defer func() {
		e, ok := recover().(NoSuchElementException)
		if !ok {
			t.Fatalf("GetValue of a missing key did not throw NoSuchElementException")
		}
		if got := *e.Message(); got != "Key zz is missing in the map." {
			t.Errorf("message = %q", got)
		}
	}()
	GetValue(m, "zz")
}

func TestKeysValuesSorted(t *testing.T) {
	m := map[string]int{"b": 2, "a": 1, "c": 3}
	keys := Keys(m)
	if len(keys) != 3 || !HasKey(keys, "a") || !HasKey(keys, "c") {
		t.Errorf("Keys = %v", keys)
	}
	delete(keys, "a")
	if !HasKey(m, "a") {
		t.Errorf("Keys is a view: removing from it changed the map")
	}
	values := Values(m)
	slices.Sort(values)
	if !slices.Equal(values, []int{1, 2, 3}) {
		t.Errorf("Values = %v", values)
	}
	if got := Values(map[string]int{}); got == nil || len(got) != 0 {
		t.Errorf("Values of an empty map = %#v, want a non-nil empty slice", got)
	}
	if got := SortedKeys(m); !slices.Equal(got, []string{"a", "b", "c"}) {
		t.Errorf("SortedKeys = %v", got)
	}
	if got := SortedKeys(map[int]struct{}{}); got == nil {
		t.Errorf("SortedKeys of an empty set is nil")
	}
	if got := SortedKeysFunc(map[int]struct{}{3: {}, 1: {}, 2: {}}); !slices.Equal(got, []int{1, 2, 3}) {
		t.Errorf("SortedKeysFunc = %v", got)
	}
}

func TestEntries(t *testing.T) {
	cases := []struct {
		name string
		in   map[string]int
		want []Entry[string, int]
	}{
		{"two", map[string]int{"b": 2, "a": 1}, []Entry[string, int]{{"a", 1}, {"b", 2}}},
		{"empty", map[string]int{}, []Entry[string, int]{}},
		{"nil map", nil, []Entry[string, int]{}},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			got := Entries(c.in)
			if got == nil {
				t.Fatalf("Entries is nil, want a non-nil list (ADR-0019)")
			}
			slices.SortFunc(got, func(a, b Entry[string, int]) int { return cmp.Compare(a.Key, b.Key) })
			if !slices.Equal(got, c.want) {
				t.Errorf("Entries(%v) = %v, want %v", c.in, got, c.want)
			}
		})
	}
}

func TestEntriesBy(t *testing.T) {
	type pointKey struct{ X, Y int }
	text := func(k pointKey) string { return string(rune('a'+k.X)) + string(rune('a'+k.Y)) }
	cases := []struct {
		name string
		in   map[pointKey]int
		want []Entry[string, int]
	}{
		{"two", map[pointKey]int{{1, 0}: 2, {0, 1}: 1}, []Entry[string, int]{{"ab", 1}, {"ba", 2}}},
		{"empty", map[pointKey]int{}, []Entry[string, int]{}},
		{"nil map", nil, []Entry[string, int]{}},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			got := EntriesBy(c.in, text)
			if got == nil {
				t.Fatalf("EntriesBy is nil, want a non-nil list (ADR-0019)")
			}
			slices.SortFunc(got, func(a, b Entry[string, int]) int { return cmp.Compare(a.Key, b.Key) })
			if !slices.Equal(got, c.want) {
				t.Errorf("EntriesBy(%v) = %v, want %v", c.in, got, c.want)
			}
		})
	}
}
