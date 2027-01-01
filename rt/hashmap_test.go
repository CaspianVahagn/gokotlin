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

// numberKey is a key with the hash n % 7 that counts how often it was asked.
type numberKey struct {
	n      int
	hashes *int
}

func (k *numberKey) Equals(other any) bool { o, ok := other.(*numberKey); return ok && o.n == k.n }
func (k *numberKey) HashCode() int         { *k.hashes++; return k.n % 7 }

// TestHashOfOne: the only key of `setOf(a)` and `mapOf(a to 1)` is compared, not asked for its hash, until the collection changes (P-869).
func TestHashOfOne(t *testing.T) {
	n := 0
	key := func(i int) *numberKey { return &numberKey{i, &n} }
	one := func() *HashSet[*numberKey] { return HashSetOfOne(key(1)) }
	pair := func() *HashMap[*numberKey, string] {
		return HashMapOfOne(Entry[*numberKey, string]{key(1), "a"})
	}
	tests := []struct {
		name   string
		hashes int
		ok     func() bool
	}{
		{"has", 0, func() bool { return one().Has(key(1)) && !one().Has(key(8)) }},
		{"get", 0, func() bool { return pair().GetValue(key(1)) == "a" && pair().GetOrDefault(key(2), "d") == "d" }},
		{"equals", 0, func() bool { return one().Equals(one()) && pair().Equals(pair()) }},
		{"keys", 0, func() bool { return pair().Keys().Has(key(1)) }},
		{"empty", 0, func() bool { return !HashSetOf[*numberKey]().Has(key(1)) }},
		{"add equal", 2, func() bool { s := one(); return !s.Add(key(1)) && s.Len() == 1 }},
		{"add other", 2, func() bool { s := one(); return s.Add(key(8)) && s.Len() == 2 }},
		{"put equal", 2, func() bool { m := pair(); m.Put(key(1), "b"); return m.Len() == 1 && m.GetRef(key(1)) == "b" }},
		{"remove", 2, func() bool { s := one(); return s.Remove(key(1)) && s.Len() == 0 }},
		{"remove other", 2, func() bool { s := one(); return !s.Remove(key(8)) && s.Len() == 1 }},
		{"put into the copy", 2, func() bool { m := pair(); k := m.Keys(); k.Add(key(2)); return k.Len() == 2 && m.Len() == 1 }},
	}
	for _, tt := range tests {
		n = 0
		ok := tt.ok()
		if !ok {
			t.Errorf("%s: wrong result", tt.name)
		}
		if tt.name == "put equal" {
			tt.hashes++ // the GetRef, of a map with buckets
		}
		if n != tt.hashes {
			t.Errorf("%s: %d hashes, want %d", tt.name, n, tt.hashes)
		}
	}
}

// TestHashMapRemoveHashesOnce: a remove asks its own key only, also when the entries are compacted, and the other keys are found afterwards.
func TestHashMapRemoveHashesOnce(t *testing.T) {
	n := 0
	m, model := HashMapOf[*numberKey, int](), map[int]int{}
	for i := range 90 {
		m.Put(&numberKey{i, &n}, i)
		model[i] = i
	}
	for step := range 400 {
		i := step * 37 % 90
		n = 0
		_, had := model[i]
		if got := m.Remove(&numberKey{i, &n}); got != had || n != 1 {
			t.Fatalf("step %d: Remove(%d) = %v with %d hashes, want %v with 1", step, i, got, n, had)
		}
		delete(model, i)
		if step%5 == 0 {
			m.Put(&numberKey{step % 90, &n}, step)
			model[step%90] = step
		}
		if m.Len() != len(model) {
			t.Fatalf("step %d: Len = %d, want %d", step, m.Len(), len(model))
		}
		for k := range 90 {
			v, ok := m.Get(&numberKey{k, &n})
			if w, has := model[k]; ok != has || v != w {
				t.Fatalf("step %d: Get(%d) = %d, %v, want %d, %v", step, k, v, ok, w, has)
			}
		}
	}
}

// TestHashMapOldValue: Swap, Take and their forms for a reference give the old value and ask the key for its hash once (P-876).
func TestHashMapOldValue(t *testing.T) {
	n := 0
	m, model := HashMapOf[*numberKey, int](), map[int]int{}
	refs := HashMapOf[*numberKey, []int]()
	for step := range 600 {
		i := step * 37 % 41
		key := &numberKey{i, &n}
		old, had := model[i]
		var got *int
		var ref []int
		n = 0
		if step%3 == 2 {
			got, ref = m.Take(key), refs.TakeRef(key)
			delete(model, i)
		} else {
			got, ref = m.Swap(key, step), refs.SwapRef(key, []int{step})
			model[i] = step
		}
		if n != 2 {
			t.Fatalf("step %d: %d hashes of two calls", step, n)
		}
		if (got != nil) != had || had && *got != old || (ref != nil) != had || had && ref[0] != old {
			t.Fatalf("step %d: old value of %d = %v and %v, want %d, %v", step, i, got, ref, old, had)
		}
		if got != nil {
			*got = -1 // a box of its own, not the place in the map
		}
		if m.Len() != len(model) || refs.Len() != len(model) {
			t.Fatalf("step %d: Len = %d and %d, want %d", step, m.Len(), refs.Len(), len(model))
		}
		for k, w := range model {
			if v := m.GetRef(&numberKey{k, &n}); v != w {
				t.Fatalf("step %d: Get(%d) = %d, want %d", step, k, v, w)
			}
		}
	}
}

// TestReadOnlyHash: the first key of the result of `toSet()` and `toMap()` is not asked for its hash, all are with a second one (P-876).
func TestReadOnlyHash(t *testing.T) {
	n := 0
	key := func(i int) *numberKey { return &numberKey{i, &n} }
	tests := []struct {
		name         string
		keys         []int
		size, hashes int
	}{
		{"none", nil, 0, 0},
		{"one", []int{1}, 1, 0},
		{"twice", []int{1, 1}, 1, 2},
		{"two", []int{1, 8}, 2, 2},
		{"more", []int{1, 8, 2, 8}, 3, 4},
	}
	for _, tt := range tests {
		n = 0
		var keys []*numberKey
		for _, k := range tt.keys {
			keys = append(keys, key(k))
		}
		s := ReadOnlyHashSet(keys...)
		if s.Len() != tt.size || n != tt.hashes {
			t.Errorf("%s: a set of %d with %d hashes, want %d with %d", tt.name, s.Len(), n, tt.size, tt.hashes)
		}
		n = 0
		m := ReadOnlyHashMap[*numberKey, int]()
		for i, k := range keys {
			m.Put(k, i)
		}
		if m.Len() != tt.size || n != tt.hashes {
			t.Errorf("%s: a map of %d with %d hashes, want %d with %d", tt.name, m.Len(), n, tt.size, tt.hashes)
		}
		for i, k := range tt.keys {
			if !s.Has(key(k)) || !m.Has(key(k)) || m.GetRef(key(k)) < i {
				t.Errorf("%s: %d is not found", tt.name, k)
			}
		}
		if s.Has(key(15)) || m.Has(key(15)) {
			t.Errorf("%s: 15 is found", tt.name)
		}
	}
}

func TestAppendTo(t *testing.T) {
	n := 0
	groups := HashMapOf[*numberKey, []int]()
	for i := range 9 {
		AppendTo(groups, &numberKey{i % 3, &n}, i)
	}
	if got := ToString(groups.Values()); got != "[[0, 3, 6], [1, 4, 7], [2, 5, 8]]" {
		t.Errorf("groups %s", got)
	}
	if n != 11 { // 9 keys, and a second time the 2 new ones after the first
		t.Errorf("%d hashes", n)
	}
}
