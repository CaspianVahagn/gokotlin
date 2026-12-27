package rt

import (
	"slices"
	"testing"
)

func TestMapOfLists(t *testing.T) {
	if got := MapOfLists[string, int](nil); got != nil {
		t.Errorf("nil map: got %v", got)
	}
	if got := MapOfLists(map[string]*[]int{}); got == nil || len(got) != 0 {
		t.Errorf("empty map: got %v", got)
	}
	m := map[string]*[]int{"a": {1, 2}, "b": {}}
	got := MapOfLists(m)
	if len(got) != 2 || !slices.Equal(got["a"], []int{1, 2}) || got["b"] == nil || len(got["b"]) != 0 {
		t.Errorf("got %v", got)
	}
	if &got["a"][0] != &(*m["a"])[0] {
		t.Error("the elements were copied")
	}
	delete(m, "a")
	if len(got) != 2 {
		t.Error("the copy lost a key")
	}
}

func TestHashMapOfLists(t *testing.T) {
	if got := HashMapOfLists[string, int](nil); got != nil {
		t.Errorf("nil map: got %v", got)
	}
	m := HashMapOf[[]int, *[]string]()
	for i := range 40 {
		m.Put([]int{i}, &[]string{ToString(i)})
	}
	for i := range 30 { // dead entries, moved and not moved ones
		m.Remove([]int{i})
	}
	m.Remove([]int{35})
	got := HashMapOfLists(m)
	want := "{[30]=[30], [31]=[31], [32]=[32], [33]=[33], [34]=[34], [36]=[36], [37]=[37], [38]=[38], [39]=[39]}"
	if got.String() != want || got.Len() != 9 || !got.Equals(m) {
		t.Errorf("got %v (%d)", got, got.Len())
	}
	// the copy and the map do not share an index
	got.Put([]int{35}, []string{"new"})
	got.Remove([]int{30})
	if m.Len() != 9 || m.Has([]int{35}) || !m.Has([]int{30}) || got.Len() != 9 {
		t.Errorf("the map changed: %v, copy %v", m, got)
	}
	m.Put([]int{36}, &[]string{"other"})
	if v := got.GetRef([]int{36}); v[0] != "36" {
		t.Errorf("the copy changed: %v", got)
	}
}

// sameHash collide in one bucket.
type sameHash struct{ n int }

func (s *sameHash) HashCode() int         { return 1 }
func (s *sameHash) Equals(other any) bool { o, ok := other.(*sameHash); return ok && o.n == s.n }

func TestHashMapValuesCollisions(t *testing.T) {
	m := HashMapOf[*sameHash, int]()
	for i := range 4 {
		m.Put(&sameHash{i}, i)
	}
	got := HashMapValues(m, func(n int) string { return ToString(n * 2) })
	m.Put(&sameHash{9}, 9) // both append to the bucket: neither writes into the other's
	got.Put(&sameHash{8}, "8")
	for i := range 4 {
		if v := got.GetRef(&sameHash{i}); v != ToString(i*2) {
			t.Errorf("%d: got %q", i, v)
		}
	}
	if got.Has(&sameHash{9}) || m.Has(&sameHash{8}) || !got.Has(&sameHash{8}) || !m.Has(&sameHash{9}) {
		t.Error("the maps share a bucket")
	}
}
