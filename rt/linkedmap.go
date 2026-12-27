package rt

import (
	"iter"
	"reflect"
)

// LinkedMap and LinkedSet are Kotlin's LinkedHashMap and LinkedHashSet (P-506, ADR-0060) with keys that Go compares as Kotlin does (`Int`, `String`, an enum, a
// class without equals): the entries in insertion order (orderedEntries) and a Go map from a key to the index of its entry. Keys that Kotlin compares by an equals
// of their own are in a HashMap / HashSet, which has the same methods. A put of a key that is there keeps its place; a key that was removed and put again
// is the last one. The zero value is an empty map. Not safe for concurrent use, like a Go map.

// LinkedMap is a `LinkedHashMap<K, V>`.
type LinkedMap[K comparable, V any] struct {
	orderedEntries[K, V]
	index map[K]int
}

// LinkedMapOf is `linkedMapOf(a to b, ...)` and `LinkedHashMap()`: a later pair with the same key replaces the value.
func LinkedMapOf[K comparable, V any](pairs ...Entry[K, V]) *LinkedMap[K, V] {
	m := &LinkedMap[K, V]{}
	for _, p := range pairs {
		m.Put(p.Key, p.Value)
	}
	return m
}

// find is the index in entries of the entry of key, or -1.
func (m *LinkedMap[K, V]) find(key K) int {
	if i, ok := m.index[key]; ok {
		return i
	}
	return -1
}

// Has is `m.containsKey(key)`.
func (m *LinkedMap[K, V]) Has(key K) bool {
	_, ok := m.index[key]
	return ok
}

// Get is the value of key and whether it is there.
func (m *LinkedMap[K, V]) Get(key K) (V, bool) { return m.at(m.find(key)) }

// GetRef is `m[key]` of a value that is a Go nil when null (a class reference, an interface): the value, or the zero value (nil) when the key is missing.
func (m *LinkedMap[K, V]) GetRef(key K) V {
	v, _ := m.Get(key)
	return v
}

// Lookup is `m[key]` of a value type: the box of the value, or nil (null) when the key is missing.
func (m *LinkedMap[K, V]) Lookup(key K) *V { return m.lookupAt(m.find(key)) }

// GetOrDefault is `m.getOrDefault(key, def)`.
func (m *LinkedMap[K, V]) GetOrDefault(key K, def V) V {
	if v, ok := m.Get(key); ok {
		return v
	}
	return def
}

// GetValue is `m.getValue(key)`: a missing key throws NoSuchElementException.
func (m *LinkedMap[K, V]) GetValue(key K) V { return m.getValueAt(m.find(key), key) }

// Put is `m[key] = value` and `m.put(key, value)`.
func (m *LinkedMap[K, V]) Put(key K, value V) {
	if i, ok := m.index[key]; ok {
		m.entries[i].val = value
		return
	}
	if m.index == nil {
		m.index = map[K]int{}
	}
	m.index[key] = m.add(key, value)
}

// Remove is `m.remove(key)`: it reports whether the key was there.
func (m *LinkedMap[K, V]) Remove(key K) bool {
	i, ok := m.index[key]
	if !ok {
		return false
	}
	delete(m.index, key)
	if m.drop(i) {
		for i := range m.entries {
			m.index[m.entries[i].key] = i
		}
	}
	return true
}

// Clear is `m.clear()`.
func (m *LinkedMap[K, V]) Clear() {
	m.reset()
	m.index = nil
}

func (m *LinkedMap[K, V]) isSet() bool { return false }

func (m *LinkedMap[K, V]) lookup(key any) (any, bool) {
	k, ok := unbox(unOpt(key)).(K)
	if !ok {
		return nil, false
	}
	return m.Get(k)
}

func (m *LinkedMap[K, V]) equalsMap(o reflect.Value) bool { return goMapEquals(m, o) }

// Equals is `m == other`: the same keys with equal values in any order, also of a map of another kind.
func (m *LinkedMap[K, V]) Equals(other any) bool {
	if o, ok := other.(*LinkedMap[K, V]); ok && (m == nil || o == nil || m == o) {
		return m == o
	}
	return m != nil && mapEqualsAny(m, &m.orderedEntries, other)
}

// LinkedSet is a `LinkedHashSet<E>`.
type LinkedSet[E comparable] struct {
	m LinkedMap[E, struct{}]
}

// LinkedSetOf is `linkedSetOf(a, b)` and `LinkedHashSet()`.
func LinkedSetOf[E comparable](elements ...E) *LinkedSet[E] {
	s := &LinkedSet[E]{}
	for _, e := range elements {
		s.Add(e)
	}
	return s
}

// Len is `s.size`.
func (s *LinkedSet[E]) Len() int { return s.m.n }

// Has is `x in s` and `s.contains(x)`.
func (s *LinkedSet[E]) Has(e E) bool { return s.m.Has(e) }

// Add is `s.add(e)`: true when the element was not there.
func (s *LinkedSet[E]) Add(e E) bool {
	n := s.m.n
	s.m.Put(e, struct{}{})
	return s.m.n > n
}

// Remove is `s.remove(e)`: true when the element was there.
func (s *LinkedSet[E]) Remove(e E) bool { return s.m.Remove(e) }

// Clear is `s.clear()`.
func (s *LinkedSet[E]) Clear() { s.m.Clear() }

// All is the loop `for (x in s)`, in insertion order.
func (s *LinkedSet[E]) All() iter.Seq[E] { return s.m.keys() }

// Iterator is `s.iterator()`, also of the set as an Iterable value.
func (s *LinkedSet[E]) Iterator() Iterator[E] { return keyIterator(&s.m) }

// Cursor is Iterator with Remove, which removes the element that Next returned last.
func (s *LinkedSet[E]) Cursor() MutableIterator[E] { return keyIterator(&s.m) }

// String is the text Kotlin prints, `[a, b]`.
func (s *LinkedSet[E]) String() string { return elementsString(s.All()) }

func (s *LinkedSet[E]) isSet() bool { return true }

func (s *LinkedSet[E]) lookup(key any) (any, bool) { return s.m.lookup(key) }

func (s *LinkedSet[E]) anyEntries() iter.Seq2[any, any] { return s.m.anyEntries() }

func (s *LinkedSet[E]) equalsMap(o reflect.Value) bool { return goMapEquals(s, o) }

// Equals is `s == other`: the same elements in any order, also of a set of another kind.
func (s *LinkedSet[E]) Equals(other any) bool {
	if o, ok := other.(*LinkedSet[E]); ok && (s == nil || o == nil || s == o) {
		return s == o
	}
	return s != nil && elementsEqual(s, s.All(), other)
}

// HashCode is Kotlin's `Set.hashCode()`.
func (s *LinkedSet[E]) HashCode() int { return elementsHash(s.All()) }
