package rt

import (
	"iter"
	"strings"
)

// HashMap and HashSet are the Kotlin `Map` / `MutableMap` and `Set` / `MutableSet` whose keys a Go map cannot compare: a `List`, a class with its own
// `equals` / `hashCode`, a data class with a List / Double / nullable field, a Double (P-25, ADR-0043). The keys are found by `HashCode` and compared
// with `Equals` (the dynamic helpers of this package, so a class of the program decides itself and a List compares by its elements).
//
// The entries are kept in insertion order (a slice, with dead entries marked and dropped when they are more than half), the buckets map a hash to the
// indexes of its entries. Kotlin's LinkedHashMap has this order; the compiler does not promise it for the plain Go map, so a program should not
// depend on it either. Not safe for concurrent use, like a Go map.

type hashEntry[K, V any] struct {
	key  K
	val  V
	live bool
}

// HashMap is a `Map<K, V>` / `MutableMap<K, V>` with keys compared by Equals / HashCode.
type HashMap[K, V any] struct {
	entries []hashEntry[K, V]
	buckets map[int][]int
	n       int
}

// HashMapOf is `mapOf(a to b, ...)`, `mutableMapOf(...)`, `emptyMap()` and `HashMap()` of such keys: a later pair with an equal key replaces the value.
func HashMapOf[K, V any](pairs ...Entry[K, V]) *HashMap[K, V] {
	m := &HashMap[K, V]{buckets: make(map[int][]int, len(pairs))}
	for _, p := range pairs {
		m.Put(p.Key, p.Value)
	}
	return m
}

// find is the index in entries of the live entry of key, or -1.
func (m *HashMap[K, V]) find(key K, h int) int {
	for _, i := range m.buckets[h] {
		if Equals(m.entries[i].key, key) {
			return i
		}
	}
	return -1
}

// Len is `m.size`.
func (m *HashMap[K, V]) Len() int { return m.n }

// Has is `m.containsKey(key)`.
func (m *HashMap[K, V]) Has(key K) bool { return m.find(key, HashCode(key)) >= 0 }

// Get is the value of key and whether it is there.
func (m *HashMap[K, V]) Get(key K) (V, bool) {
	if i := m.find(key, HashCode(key)); i >= 0 {
		return m.entries[i].val, true
	}
	var zero V
	return zero, false
}

// GetRef is `m[key]` of a value that is a Go nil when null (a class reference, an interface): the value, or the zero value (nil) when the key is missing.
func (m *HashMap[K, V]) GetRef(key K) V {
	v, _ := m.Get(key)
	return v
}

// Lookup is `m[key]` of a value type: the box of the value, or nil (null) when the key is missing.
func (m *HashMap[K, V]) Lookup(key K) *V {
	if i := m.find(key, HashCode(key)); i >= 0 {
		v := m.entries[i].val
		return &v
	}
	return nil
}

// GetOrDefault is `m.getOrDefault(key, def)`.
func (m *HashMap[K, V]) GetOrDefault(key K, def V) V {
	if v, ok := m.Get(key); ok {
		return v
	}
	return def
}

// GetValue is `m.getValue(key)`: a missing key throws NoSuchElementException, as for a Go map (GetValue of this package).
func (m *HashMap[K, V]) GetValue(key K) V {
	v, ok := m.Get(key)
	if !ok {
		msg := "Key " + ToString(key) + " is missing in the map."
		panic(NewNoSuchElementException(&msg, nil))
	}
	return v
}

// Put is `m[key] = value` and `m.put(key, value)`: an equal key keeps its place and its (first) key object, Kotlin's behaviour.
func (m *HashMap[K, V]) Put(key K, value V) {
	h := HashCode(key)
	if i := m.find(key, h); i >= 0 {
		m.entries[i].val = value
		return
	}
	if m.buckets == nil {
		m.buckets = map[int][]int{}
	}
	m.buckets[h] = append(m.buckets[h], len(m.entries))
	m.entries = append(m.entries, hashEntry[K, V]{key: key, val: value, live: true})
	m.n++
}

// Remove is `m.remove(key)`: it reports whether the key was there.
func (m *HashMap[K, V]) Remove(key K) bool {
	h := HashCode(key)
	i := m.find(key, h)
	if i < 0 {
		return false
	}
	b := m.buckets[h]
	for j, x := range b {
		if x == i {
			b = append(b[:j:j], b[j+1:]...)
			break
		}
	}
	if len(b) == 0 {
		delete(m.buckets, h)
	} else {
		m.buckets[h] = b
	}
	m.entries[i] = hashEntry[K, V]{}
	m.n--
	if len(m.entries) > 16 && m.n*2 < len(m.entries) {
		m.compact()
	}
	return true
}

// compact drops the dead entries and renumbers the buckets.
func (m *HashMap[K, V]) compact() {
	live := make([]hashEntry[K, V], 0, m.n)
	m.buckets = make(map[int][]int, m.n)
	for _, e := range m.entries {
		if !e.live {
			continue
		}
		h := HashCode(e.key)
		m.buckets[h] = append(m.buckets[h], len(live))
		live = append(live, e)
	}
	m.entries = live
}

// Clear is `m.clear()`.
func (m *HashMap[K, V]) Clear() {
	m.entries = nil
	m.buckets = nil
	m.n = 0
}

// All is the loop `for ((k, v) in m)`, in insertion order.
func (m *HashMap[K, V]) All() iter.Seq2[K, V] {
	return func(yield func(K, V) bool) {
		if m == nil {
			return
		}
		for i := 0; i < len(m.entries); i++ {
			if e := m.entries[i]; e.live && !yield(e.key, e.val) {
				return
			}
		}
	}
}

// Keys is `m.keys`: a new set (a copy, not a view).
func (m *HashMap[K, V]) Keys() *HashSet[K] {
	s := HashSetOf[K]()
	for k := range m.All() {
		s.Add(k)
	}
	return s
}

// Values is `m.values`: a new list of the values, never nil.
func (m *HashMap[K, V]) Values() []V {
	out := make([]V, 0, m.n)
	for _, v := range m.All() {
		out = append(out, v)
	}
	return out
}

// Entries is `m.entries`: a new list of the entries (a Kotlin Set in Kotlin), never nil.
func (m *HashMap[K, V]) Entries() []Entry[K, V] {
	out := make([]Entry[K, V], 0, m.n)
	for k, v := range m.All() {
		out = append(out, Entry[K, V]{Key: k, Value: v})
	}
	return out
}

// String is the text Kotlin prints, `{a=1, b=2}`.
func (m *HashMap[K, V]) String() string {
	var sb strings.Builder
	sb.WriteByte('{')
	first := true
	for k, v := range m.All() {
		if !first {
			sb.WriteString(", ")
		}
		first = false
		sb.WriteString(ToString(k))
		sb.WriteByte('=')
		sb.WriteString(ToString(v))
	}
	sb.WriteByte('}')
	return sb.String()
}

// Equals is `m == other`: the same keys (by Equals) with equal values. A Go map of the same Kotlin type is no HashMap, so it is never equal.
func (m *HashMap[K, V]) Equals(other any) bool {
	o, ok := other.(*HashMap[K, V])
	if !ok || o == nil || m == nil {
		return ok && o == nil && m == nil
	}
	if m == o {
		return true
	}
	if m.n != o.n {
		return false
	}
	for k, v := range m.All() {
		ov, ok := o.Get(k)
		if !ok || !Equals(v, ov) {
			return false
		}
	}
	return true
}

// HashCode is Kotlin's `Map.hashCode()`: the sum of the hashes of the entries, each the xor of the hash of its key and of its value.
func (m *HashMap[K, V]) HashCode() int {
	h := 0
	for k, v := range m.All() {
		h += HashCode(k) ^ HashCode(v)
	}
	return int(int32(h))
}

// HashSet is a `Set<E>` / `MutableSet<E>` with elements compared by Equals / HashCode.
type HashSet[E any] struct {
	m HashMap[E, struct{}]
}

// HashSetOf is `setOf(a, b)`, `mutableSetOf(...)`, `emptySet()` and `HashSet()` of such elements: the first of equal elements is kept.
func HashSetOf[E any](elements ...E) *HashSet[E] {
	s := &HashSet[E]{}
	for _, e := range elements {
		s.Add(e)
	}
	return s
}

// Len is `s.size`.
func (s *HashSet[E]) Len() int { return s.m.n }

// Has is `x in s` and `s.contains(x)`.
func (s *HashSet[E]) Has(e E) bool { return s.m.Has(e) }

// Add is `s.add(e)`: true when the element was not there.
func (s *HashSet[E]) Add(e E) bool {
	if s.m.Has(e) {
		return false
	}
	s.m.Put(e, struct{}{})
	return true
}

// Remove is `s.remove(e)`: true when the element was there.
func (s *HashSet[E]) Remove(e E) bool { return s.m.Remove(e) }

// Clear is `s.clear()`.
func (s *HashSet[E]) Clear() { s.m.Clear() }

// All is the loop `for (x in s)`, in insertion order.
func (s *HashSet[E]) All() iter.Seq[E] {
	return func(yield func(E) bool) {
		if s == nil {
			return
		}
		for k := range s.m.All() {
			if !yield(k) {
				return
			}
		}
	}
}

// String is the text Kotlin prints, `[a, b]`.
func (s *HashSet[E]) String() string {
	var sb strings.Builder
	sb.WriteByte('[')
	first := true
	for e := range s.All() {
		if !first {
			sb.WriteString(", ")
		}
		first = false
		sb.WriteString(ToString(e))
	}
	sb.WriteByte(']')
	return sb.String()
}

// Equals is `s == other`: the same elements.
func (s *HashSet[E]) Equals(other any) bool {
	o, ok := other.(*HashSet[E])
	if !ok || o == nil || s == nil {
		return ok && o == nil && s == nil
	}
	if s == o {
		return true
	}
	if s.m.n != o.m.n {
		return false
	}
	for e := range s.All() {
		if !o.Has(e) {
			return false
		}
	}
	return true
}

// HashCode is Kotlin's `Set.hashCode()`: the sum of the hashes of the elements.
func (s *HashSet[E]) HashCode() int {
	h := 0
	for e := range s.All() {
		h += HashCode(e)
	}
	return int(int32(h))
}
