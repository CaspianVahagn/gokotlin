package rt

import (
	"math"
	"math/rand/v2"
	"slices"
	"testing"
)

// orderedMap is what a LinkedMap and a HashMap have in common for these tests.
type orderedMap interface {
	orderedTable[int, int]
	Put(k, v int)
	Has(k int) bool
	Len() int
	String() string
	Equals(other any) bool
	HashCode() int
	KeyView() LinkedView[int]
	ValueView() LinkedView[int]
	EntryView() LinkedView[Entry[int, int]]
	Cursor() MutableIterator[Entry[int, int]]
}

func orderedMaps() map[string]func() orderedMap {
	return map[string]func() orderedMap{
		"LinkedMap":      func() orderedMap { return LinkedMapOf[int, int]() },
		"HashMap":        func() orderedMap { return HashMapOf[int, int]() },
		"zero LinkedMap": func() orderedMap { return &LinkedMap[int, int]{} },
		"zero HashMap":   func() orderedMap { return &HashMap[int, int]{} },
	}
}

func keysOf(m orderedMap) []int { return slices.Collect(m.KeyView().All()) }

func wantKeys(t *testing.T, m orderedMap, want ...int) {
	t.Helper()
	if got := keysOf(m); !slices.Equal(got, want) {
		t.Fatalf("keys %v, want %v", got, want)
	}
	if m.Len() != len(want) {
		t.Fatalf("size %d, want %d", m.Len(), len(want))
	}
}

func TestOrderedMapOrder(t *testing.T) {
	for name, make := range orderedMaps() {
		t.Run(name, func(t *testing.T) {
			m := make()
			for _, k := range []int{26, 1, 13} {
				m.Put(k, k)
			}
			m.Put(26, 0) // keeps its place
			wantKeys(t, m, 26, 1, 13)
			if !m.Remove(26) || m.Remove(26) {
				t.Fatal("Remove")
			}
			m.Put(26, 5) // the last one now
			wantKeys(t, m, 1, 13, 26)
			if got := m.String(); got != "{1=1, 13=13, 26=5}" {
				t.Fatal(got)
			}
			m.Clear()
			wantKeys(t, m)
			m.Put(2, 2)
			m.Put(1, 1)
			wantKeys(t, m, 2, 1)
		})
	}
}

// Random changes against a slice as the model: the order, the lookups and the walk of an iterator that removes on the way, also when the entries move.
func TestOrderedMapModel(t *testing.T) {
	for name, make := range orderedMaps() {
		t.Run(name, func(t *testing.T) {
			r := rand.New(rand.NewPCG(1, 2))
			m := make()
			var model []Entry[int, int]
			at := func(k int) int { return slices.IndexFunc(model, func(e Entry[int, int]) bool { return e.Key == k }) }
			for step := range 20000 {
				k := r.IntN(120)
				switch op := r.IntN(100); {
				case op < 50:
					if i := at(k); i >= 0 {
						model[i].Value = step
					} else {
						model = append(model, Entry[int, int]{k, step})
					}
					m.Put(k, step)
				case op < 98:
					i := at(k)
					if m.Remove(k) != (i >= 0) {
						t.Fatal("Remove", k)
					}
					if i >= 0 {
						model = slices.Delete(model, i, i+1)
					}
				default: // an iterator that removes every entry but some
					it := m.Cursor()
					var seen []int
					for it.HasNext() {
						e := it.Next()
						seen = append(seen, e.Key)
						if e.Key%5 != 0 {
							it.Remove()
						}
					}
					var want []int
					for _, e := range model {
						want = append(want, e.Key)
					}
					if !slices.Equal(seen, want) {
						t.Fatalf("walk %v, want %v", seen, want)
					}
					model = slices.DeleteFunc(model, func(e Entry[int, int]) bool { return e.Key%5 != 0 })
				}
				v, ok := m.Get(k)
				if i := at(k); ok != (i >= 0) || ok && v != model[i].Value {
					t.Fatal("Get", k, v, ok)
				}
				if step%50 == 0 {
					if got := slices.Collect(m.EntryView().All()); !slices.Equal(got, model) {
						t.Fatalf("step %d: %v, want %v", step, got, model)
					}
				}
			}
		})
	}
}

// A walk that changes its own map ends, gives no entry twice and none that was removed before it came there.
func TestOrderedMapChangedWhileWalking(t *testing.T) {
	for name, make := range orderedMaps() {
		t.Run(name, func(t *testing.T) {
			m := make()
			for i := range 100 {
				m.Put(i, i)
			}
			var seen []int
			for k := range m.KeyView().All() {
				seen = append(seen, k)
				m.Put(k+1000, 0) // behind the end of the walk
				for d := k - 3; d <= k+1; d++ {
					if d != k {
						m.Remove(d)
					}
				}
			}
			if len(seen) != 50 || !slices.IsSorted(seen) || seen[1] != 2 {
				t.Fatal(seen)
			}
			m.Clear()
			m.Put(1, 1)
			for range m.KeyView().All() {
				m.Clear()
				m.Put(2, 2)
			}
			wantKeys(t, m, 2)
		})
	}
}

func TestLinkedViews(t *testing.T) {
	for name, make := range orderedMaps() {
		t.Run(name, func(t *testing.T) {
			m := make()
			keys, values, entries := m.KeyView(), m.ValueView(), m.EntryView()
			m.Put(3, 30)
			m.Put(1, 10)
			m.Put(2, 10)
			for _, c := range []struct{ got, want string }{
				{ToString(keys), "[3, 1, 2]"}, {ToString(values), "[30, 10, 10]"}, {ToString(entries), "[3=30, 1=10, 2=10]"},
			} {
				if c.got != c.want {
					t.Errorf("%s, want %s", c.got, c.want)
				}
			}
			if !keys.Has(1) || keys.Has(9) || !values.Has(30) || values.Has(3) || !entries.Has(Entry[int, int]{3, 30}) || entries.Has(Entry[int, int]{3, 3}) {
				t.Error("Has")
			}
			if !values.Remove(10) || values.Remove(99) || entries.Remove(Entry[int, int]{3, 1}) || !entries.Remove(Entry[int, int]{3, 30}) {
				t.Error("Remove")
			}
			wantKeys(t, m, 2)
			if !Equals(keys, map[int]struct{}{2: {}}) || !Equals(map[int]struct{}{2: {}}, keys) || !Equals(keys, LinkedSetOf(2)) || Equals(keys, LinkedSetOf(3)) {
				t.Error("Equals of keys")
			}
			if Equals(values, m.ValueView()) != true || Equals(values, make().ValueView()) {
				t.Error("Equals of values is the identity of the map")
			}
			if HashCode(keys) != HashCode(LinkedSetOf(2)) {
				t.Error("HashCode")
			}
			if _, ok := panicOf(func() { keys.Add(1) }).(UnsupportedOperationException); !ok {
				t.Error("Add")
			}
			it := keys.Cursor()
			if _, ok := panicOf(it.Remove).(IllegalStateException); !ok {
				t.Error("Remove before Next")
			}
			it.Next()
			it.Remove()
			if _, ok := panicOf(it.Remove).(IllegalStateException); !ok {
				t.Error("Remove twice")
			}
			if _, ok := panicOf(func() { it.Next() }).(NoSuchElementException); !ok {
				t.Error("Next at the end")
			}
			if keys.Len() != 0 || it.HasNext() {
				t.Error("the view is live")
			}
		})
	}
}

func panicOf(f func()) (e any) {
	defer func() { e = recover() }()
	f()
	return nil
}

func TestLinkedEquality(t *testing.T) {
	linked := LinkedMapOf(Entry[string, int]{"b", 2}, Entry[string, int]{"a", 1})
	var none *LinkedMap[string, int]
	for _, c := range []struct {
		name  string
		other any
		want  bool
	}{
		{"itself", linked, true},
		{"other order", LinkedMapOf(Entry[string, int]{"a", 1}, Entry[string, int]{"b", 2}), true},
		{"a Go map", map[string]int{"a": 1, "b": 2}, true},
		{"a hashed map", HashMapOf(Entry[string, int]{"a", 1}, Entry[string, int]{"b", 2}), true},
		{"other value types", map[string]any{"a": 1, "b": 2}, true},
		{"another value", map[string]int{"a": 1, "b": 3}, false},
		{"another key", map[string]int{"a": 1, "c": 2}, false},
		{"fewer", map[string]int{"a": 1}, false},
		{"a set", LinkedSetOf("a", "b"), false},
		{"no map", "x", false},
		{"null", nil, false},
		{"a null map", none, false},
	} {
		if got := Equals(linked, c.other); got != c.want {
			t.Errorf("%s: %v", c.name, got)
		}
		if got := Equals(c.other, linked); got != c.want {
			t.Errorf("%s, swapped: %v", c.name, got)
		}
	}
	if !Equals(none, nil) || !EqualsRef(none, none) || EqualsRef(none, linked) || EqualsRef(linked, none) {
		t.Error("null")
	}
	if HashCode(linked) != HashCode(map[string]int{"a": 1, "b": 2}) {
		t.Error("HashCode")
	}
}

func TestLinkedSet(t *testing.T) {
	for name, make := range map[string]func(...int) interface {
		LinkedView[int]
		String() string
		Equals(any) bool
	}{
		"LinkedSet": func(e ...int) interface {
			LinkedView[int]
			String() string
			Equals(any) bool
		} {
			return LinkedSetOf(e...)
		},
		"HashSet": func(e ...int) interface {
			LinkedView[int]
			String() string
			Equals(any) bool
		} {
			return HashSetOf(e...)
		},
	} {
		t.Run(name, func(t *testing.T) {
			s := make(5, 3, 5, 9)
			if s.String() != "[5, 3, 9]" || s.Add(3) || !s.Add(1) || !s.Remove(5) || s.Remove(5) || !s.Add(5) || s.String() != "[3, 9, 1, 5]" {
				t.Error(s.String())
			}
			if !Equals(s, map[int]struct{}{1: {}, 3: {}, 5: {}, 9: {}}) || !Equals(s, make(9, 5, 3, 1)) || Equals(s, make(9, 5, 3)) || Equals(s, map[int]int{}) {
				t.Error("Equals")
			}
			it := s.Cursor()
			for it.HasNext() {
				if it.Next() != 9 {
					it.Remove()
				}
			}
			if s.Len() != 1 || !s.Has(9) {
				t.Error(s.String())
			}
		})
	}
}

// The keys that Go's == compares otherwise than Kotlin's equals are in a HashMap: NaN is one key, -0.0 and 0.0 are two, null is a key.
func TestLinkedKeysOfTheirOwnEquals(t *testing.T) {
	d := HashSetOf(math.NaN(), 0, math.Copysign(0, -1), math.NaN())
	if d.String() != "[NaN, 0.0, -0.0]" {
		t.Error(d.String())
	}
	n := HashMapOf(Entry[*string, int]{Ptr("b"), 1}, Entry[*string, int]{nil, 2}, Entry[*string, int]{Ptr("b"), 3})
	if n.String() != "{b=3, null=2}" || n.GetRef(nil) != 2 || !n.Remove(Ptr("b")) {
		t.Error(n.String())
	}
	if got := LinkedMapOf(Entry[string, []int]{"a", nil}, Entry[string, []int]{"b", []int{}}).String(); got != "{a=null, b=[]}" {
		t.Error(got)
	}
}

func benchmarkKeys(n int) []int {
	keys := make([]int, n)
	for i := range keys {
		keys[i] = i * 7919 % (n * 8)
	}
	return keys
}

// The experiment E5 of ADR-0060: `map[K]V`, LinkedMap and HashMap with 1000 Int keys.
func BenchmarkLinkedMap(b *testing.B) {
	keys := benchmarkKeys(1000)
	gm, lm, hm := map[int]int{}, LinkedMapOf[int, int](), HashMapOf[int, int]()
	for i, k := range keys {
		gm[k] = i
		lm.Put(k, i)
		hm.Put(k, i)
	}
	sum := 0
	b.Run("get/map", func(b *testing.B) {
		for i := 0; b.Loop(); i++ {
			sum += gm[keys[i%len(keys)]]
		}
	})
	b.Run("get/linked", func(b *testing.B) {
		for i := 0; b.Loop(); i++ {
			sum += lm.GetRef(keys[i%len(keys)])
		}
	})
	b.Run("get/hash", func(b *testing.B) {
		for i := 0; b.Loop(); i++ {
			sum += hm.GetRef(keys[i%len(keys)])
		}
	})
	b.Run("build/map", func(b *testing.B) {
		b.ReportAllocs()
		for b.Loop() {
			m := map[int]int{}
			for i, k := range keys {
				m[k] = i
			}
		}
	})
	b.Run("build/linked", func(b *testing.B) {
		b.ReportAllocs()
		for b.Loop() {
			m := LinkedMapOf[int, int]()
			for i, k := range keys {
				m.Put(k, i)
			}
		}
	})
	b.Run("build/hash", func(b *testing.B) {
		b.ReportAllocs()
		for b.Loop() {
			m := HashMapOf[int, int]()
			for i, k := range keys {
				m.Put(k, i)
			}
		}
	})
	b.Run("walk/map", func(b *testing.B) {
		for b.Loop() {
			for _, v := range gm {
				sum += v
			}
		}
	})
	b.Run("walk/linked", func(b *testing.B) {
		for b.Loop() {
			for _, v := range lm.All() {
				sum += v
			}
		}
	})
	b.Run("queue/map", func(b *testing.B) { // put a new key, remove an old one
		for i := 0; b.Loop(); i++ {
			gm[-i] = i
			delete(gm, -i+500)
		}
	})
	b.Run("queue/linked", func(b *testing.B) {
		for i := 0; b.Loop(); i++ {
			lm.Put(-i, i)
			lm.Remove(-i + 500)
		}
	})
	_ = sum
}
