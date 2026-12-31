package rt

import (
	"slices"
	"testing"
)

type tagKey struct{ name string }

func (t *tagKey) Equals(o any) bool {
	u, ok := o.(*tagKey)
	return ok && len(u.name) == len(t.name)
}
func (t *tagKey) HashCode() int { return len(t.name) }

func TestHashSetOfLists(t *testing.T) {
	s := HashSetOf([]int{1, 2}, []int{3}, []int{1, 2})
	if s.Len() != 2 {
		t.Fatalf("Len = %d, want 2", s.Len())
	}
	tests := []struct {
		name string
		xs   []int
		want bool
	}{
		{"present", []int{1, 2}, true},
		{"copy of present", slices.Clone([]int{3}), true},
		{"absent", []int{2, 1}, false},
		{"empty", []int{}, false},
	}
	for _, tt := range tests {
		if got := s.Has(tt.xs); got != tt.want {
			t.Errorf("%s: Has(%v) = %v, want %v", tt.name, tt.xs, got, tt.want)
		}
	}
	if s.Add([]int{3}) {
		t.Error("Add of an equal list reported a new element")
	}
	if !s.Add([]int{9}) || s.Len() != 3 {
		t.Error("Add of a new list failed")
	}
	if !s.Remove([]int{1, 2}) || s.Remove([]int{1, 2}) || s.Len() != 2 {
		t.Error("Remove misbehaves")
	}
	if got, want := s.String(), "[[3], [9]]"; got != want {
		t.Errorf("String = %q, want %q", got, want)
	}
}

func TestHashMapOrderAndCompaction(t *testing.T) {
	m := HashMapOf[[]int, int]()
	for i := 0; i < 100; i++ {
		m.Put([]int{i}, i)
	}
	for i := 0; i < 90; i++ {
		if !m.Remove([]int{i}) {
			t.Fatalf("Remove %d failed", i)
		}
	}
	if m.Len() != 10 {
		t.Fatalf("Len = %d, want 10", m.Len())
	}
	var got []int
	for k, v := range m.All() {
		if k[0] != v {
			t.Errorf("key %v has value %d", k, v)
		}
		got = append(got, v)
	}
	want := []int{90, 91, 92, 93, 94, 95, 96, 97, 98, 99}
	if !slices.Equal(got, want) {
		t.Errorf("order = %v, want %v", got, want)
	}
	if v, ok := m.Get([]int{95}); !ok || v != 95 {
		t.Errorf("Get after compaction = %d, %v", v, ok)
	}
	m.Clear()
	if m.Len() != 0 || m.Has([]int{95}) {
		t.Error("Clear left entries")
	}
}

func TestHashMapOperations(t *testing.T) {
	m := HashMapOf(Entry[*tagKey, string]{&tagKey{"ab"}, "x"}, Entry[*tagKey, string]{&tagKey{"abc"}, "y"})
	m.Put(&tagKey{"zz"}, "z") // equal to "ab" by the custom Equals: replaces the value
	if m.Len() != 2 {
		t.Fatalf("Len = %d, want 2", m.Len())
	}
	if v, _ := m.Get(&tagKey{"qq"}); v != "z" {
		t.Errorf("Get = %q, want z", v)
	}
	if p := m.Lookup(&tagKey{"qqqq"}); p != nil {
		t.Errorf("Lookup of a missing key = %v, want nil", *p)
	}
	if p := m.Lookup(&tagKey{"abc"}); p == nil || *p != "y" {
		t.Error("Lookup of a present key failed")
	}
	if got := m.GetOrDefault(&tagKey{"q"}, "d"); got != "d" {
		t.Errorf("GetOrDefault = %q", got)
	}
	if got := len(m.Keys().m.entries); got != 2 {
		t.Errorf("Keys has %d entries", got)
	}
	if got := m.Values(); !slices.Equal(got, []string{"z", "y"}) {
		t.Errorf("Values = %v", got)
	}
	if got := m.Entries(); len(got) != 2 || got[0].Value != "z" {
		t.Errorf("Entries = %v", got)
	}
	defer func() {
		if recover() == nil {
			t.Error("GetValue of a missing key did not panic")
		}
	}()
	m.GetValue(&tagKey{"nope!"})
}

func TestHashMapEqualsHashString(t *testing.T) {
	a := HashMapOf(Entry[[]int, string]{[]int{1}, "a"}, Entry[[]int, string]{[]int{2}, "b"})
	b := HashMapOf(Entry[[]int, string]{[]int{2}, "b"}, Entry[[]int, string]{[]int{1}, "a"})
	c := HashMapOf(Entry[[]int, string]{[]int{2}, "b"}, Entry[[]int, string]{[]int{1}, "x"})
	if !Equals(a, b) || Equals(a, c) {
		t.Error("Equals of maps is wrong")
	}
	if a.HashCode() != b.HashCode() {
		t.Error("equal maps hash differently")
	}
	if got, want := ToString(a), "{[1]=a, [2]=b}"; got != want {
		t.Errorf("String = %q, want %q", got, want)
	}
	s1, s2 := HashSetOf([]int{1}, []int{2}), HashSetOf([]int{2}, []int{1})
	if !Equals(s1, s2) || s1.HashCode() != s2.HashCode() || Equals(s1, HashSetOf([]int{1})) {
		t.Error("Equals / HashCode of sets is wrong")
	}
	if !Equals(HashSetOf[[]int](), HashSetOf[[]int]()) {
		t.Error("empty sets differ")
	}
}

type countingKey struct{ hashes *int }

func (k *countingKey) Equals(other any) bool { return k == other }
func (k *countingKey) HashCode() int         { *k.hashes++; return 1 }

// TestHashSetAddHashesOnce: a hashCode of the program may have an effect, and the JVM calls it once for each add (P-867).
func TestHashSetAddHashesOnce(t *testing.T) {
	n := 0
	a, b := &countingKey{&n}, &countingKey{&n}
	s := HashSetOf(a)
	if n != 1 {
		t.Errorf("HashSetOf: %d", n)
	}
	if n = 0; !s.Add(b) || s.Add(a) || n != 2 || s.Len() != 2 {
		t.Errorf("Add: %d, size %d", n, s.Len())
	}
}
