package rt

import "testing"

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
