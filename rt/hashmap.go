package rt

import (
	"iter"
	"reflect"
)

// HashMap and HashSet are the Kotlin `Map` / `MutableMap` and `Set` / `MutableSet` whose keys a Go map cannot compare: a `List`, a class with its own
// `equals` / `hashCode`, a data class with a List / Double / nullable field, a Double (P-25, ADR-0043). The keys are found by `HashCode` and compared
// with `Equals` (the dynamic helpers of this package, so a class of the program decides itself and a List compares by its elements).
//
// The entries are kept in insertion order (orderedEntries), the buckets map a hash to the indexes of its entries. It is a `LinkedHashMap` / `LinkedHashSet` of
// such keys as well (P-506); the compiler does not promise the order for a plain `Map`, so a program should not depend on it there. Not safe for concurrent
// use, like a Go map.

// HashMap is a `Map<K, V>` / `MutableMap<K, V>` with keys compared by Equals / HashCode.
//
// The buckets are nil as long as no key was asked for its hash: in an empty map, and in the `mapOf(k to v)` of one entry (HashMapOfOne), whose key is only compared, as on the JVM
// (P-869: a hashCode of the program may have an effect).
type HashMap[K, V any] struct {
	orderedEntries[K, V]
	buckets map[int][]int
}

// HashMapOf is `mapOf(a to b, ...)`, `mutableMapOf(...)`, `emptyMap()` and `HashMap()` of such keys: a later pair with an equal key replaces the value.
func HashMapOf[K, V any](pairs ...Entry[K, V]) *HashMap[K, V] {
	m := &HashMap[K, V]{}
	if len(pairs) > 0 {
		m.buckets = make(map[int][]int, len(pairs))
	}
	for _, p := range pairs {
		m.Put(p.Key, p.Value)
	}
	return m
}

// HashMapOfOne is `mapOf(a to b)`: a read-only map that does not ask its key for the hash.
func HashMapOfOne[K, V any](pair Entry[K, V]) *HashMap[K, V] {
	m := &HashMap[K, V]{}
	m.add(pair.Key, pair.Value)
	return m
}

// ReadOnlyHashMap is the new map that `pairs.toMap()` and `map.toMap()` fill: nobody changes the result, and on the JVM the key of a map of one entry is not asked for its hash (P-876).
func ReadOnlyHashMap[K, V any]() *HashMap[K, V] {
	m := &HashMap[K, V]{}
	m.readOnly = true
	return m
}

// Clone is `HashMap(original)`: a new map with the entries of m, in their order.
func (m *HashMap[K, V]) Clone() *HashMap[K, V] {
	c := &HashMap[K, V]{buckets: make(map[int][]int, m.n)}
	for k, v := range m.All() {
		c.Put(k, v)
	}
	return c
}

// find is the index in entries of the live entry of key, or -1.
func (m *HashMap[K, V]) find(key K) int {
	if m.buckets == nil {
		return m.findOnly(key)
	}
	for _, i := range m.buckets[HashCode(key)] { // findHashed, without the call: every read comes here
		if Equals(key, m.entries[i].key) {
			return i
		}
	}
	return -1
}

// findOnly is find in a map without buckets, which has one entry at most.
func (m *HashMap[K, V]) findOnly(key any) int {
	if m.n == 0 || !Equals(key, m.entries[m.head].key) {
		return -1
	}
	return m.head
}

// findHashed is find for a key with the hash h. The key that is looked up is the receiver of equals, as on the JVM.
func (m *HashMap[K, V]) findHashed(key K, h int) int {
	for _, i := range m.buckets[h] {
		if Equals(key, m.entries[i].key) {
			return i
		}
	}
	return -1
}

// Has is `m.containsKey(key)`.
func (m *HashMap[K, V]) Has(key K) bool { return m.find(key) >= 0 }

// Get is the value of key and whether it is there.
func (m *HashMap[K, V]) Get(key K) (V, bool) { return m.at(m.find(key)) }

// GetRef is `m[key]` of a value that is a Go nil when null (a class reference, an interface): the value, or the zero value (nil) when the key is missing.
func (m *HashMap[K, V]) GetRef(key K) V {
	v, _ := m.Get(key)
	return v
}

// Lookup is `m[key]` of a value type: the box of the value, or nil (null) when the key is missing.
func (m *HashMap[K, V]) Lookup(key K) *V { return m.lookupAt(m.find(key)) }

// GetOrDefault is `m.getOrDefault(key, def)`.
func (m *HashMap[K, V]) GetOrDefault(key K, def V) V {
	if v, ok := m.Get(key); ok {
		return v
	}
	return def
}

// GetValue is `m.getValue(key)`: a missing key throws NoSuchElementException, as for a Go map (GetValue of this package).
func (m *HashMap[K, V]) GetValue(key K) V { return m.getValueAt(m.find(key), key) }

// Put is `m[key] = value` and `m.put(key, value)`: an equal key keeps its place and its (first) key object, Kotlin's behaviour.
func (m *HashMap[K, V]) Put(key K, value V) {
	if m.buckets == nil && m.first(key, value) {
		return
	}
	h := HashCode(key)
	if i := m.findHashed(key, h); i >= 0 {
		m.entries[i].val = value
		return
	}
	m.insert(key, value, h)
}

// first is for a map without buckets: it adds the entry to an empty map of ReadOnlyHashMap, without asking the key for its hash, and reports that; else it makes the buckets.
func (m *HashMap[K, V]) first(key K, value V) bool {
	if m.readOnly && m.n == 0 {
		m.add(key, value)
		return true
	}
	m.hashOnly()
	return false
}

// Swap is `m.put(key, value)` where the result is read, for a value type: the box of the value that the key had, nil (null) without one. The key is asked for its hash once, as on the
// JVM; a Lookup before the Put asked twice (P-876).
func (m *HashMap[K, V]) Swap(key K, value V) *V {
	i, h := m.place(key)
	if i < 0 {
		m.insert(key, value, h)
		return nil
	}
	old := m.lookupAt(i)
	m.entries[i].val = value
	return old
}

// SwapRef is Swap for a value that is a Go nil when null, as GetRef is Lookup.
func (m *HashMap[K, V]) SwapRef(key K, value V) (old V) {
	i, h := m.place(key)
	if i < 0 {
		m.insert(key, value, h)
		return old
	}
	old, m.entries[i].val = m.entries[i].val, value
	return old
}

// place is the index of the entry of key, or -1, and the hash of key, for a method that changes the map.
func (m *HashMap[K, V]) place(key K) (i, h int) {
	if m.buckets == nil {
		m.hashOnly()
	}
	h = HashCode(key)
	return m.findHashed(key, h), h
}

// insert adds the entry of a key that is not there, whose hash is h, to a map with buckets.
func (m *HashMap[K, V]) insert(key K, value V, h int) {
	m.buckets[h] = append(m.buckets[h], m.add(key, value))
}

// hashOnly makes the buckets of a map that has none, with its entry if there is one: a read-only map that is changed after all (through a cast).
func (m *HashMap[K, V]) hashOnly() {
	m.buckets = map[int][]int{}
	if m.n > 0 {
		m.buckets[HashCode(m.entries[m.head].key)] = []int{m.head}
	}
}

// Remove is `m.remove(key)`: it reports whether the key was there. The key is asked for its hash once, the other keys are not (P-869).
func (m *HashMap[K, V]) Remove(key K) bool {
	if m.buckets == nil {
		m.hashOnly()
	}
	h := HashCode(key) // place, without the call
	i := m.findHashed(key, h)
	if i < 0 {
		return false
	}
	m.removeAt(i, h)
	return true
}

// Take is `m.remove(key)` where the result is read, for a value type: the box of the value that the key had, nil (null) without one (P-876).
func (m *HashMap[K, V]) Take(key K) *V {
	i, h := m.place(key)
	if i < 0 {
		return nil
	}
	old := m.lookupAt(i)
	m.removeAt(i, h)
	return old
}

// TakeRef is Take for a value that is a Go nil when null, as GetRef is Lookup.
func (m *HashMap[K, V]) TakeRef(key K) (old V) {
	i, h := m.place(key)
	if i >= 0 {
		old = m.entries[i].val
		m.removeAt(i, h)
	}
	return old
}

// removeAt removes the entry at i, whose key has the hash h.
func (m *HashMap[K, V]) removeAt(i, h int) {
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
	if m.kill(i) {
		m.move(m.compact(true))
	}
}

// move makes the buckets of entries that moved: the one at i is at to[i] now.
func (m *HashMap[K, V]) move(to []int) {
	buckets, moved := make(map[int][]int, m.n), make([]int, 0, m.n)
	for h, b := range m.buckets {
		from := len(moved)
		for _, i := range b {
			moved = append(moved, to[i])
		}
		buckets[h] = moved[from:len(moved):len(moved)]
	}
	m.buckets = buckets
}

// Clear is `m.clear()`.
func (m *HashMap[K, V]) Clear() {
	m.reset()
	m.buckets = map[int][]int{}
}

// All is the loop `for ((k, v) in m)`, in insertion order.
func (m *HashMap[K, V]) All() iter.Seq2[K, V] {
	if m == nil {
		return func(func(K, V) bool) {}
	}
	return m.orderedEntries.All()
}

// Keys is `m.keys` of a map that is no LinkedHashMap in Kotlin: a new set (a copy, not a view; KeyView is the view). No key is asked for its hash.
func (m *HashMap[K, V]) Keys() *HashSet[K] {
	s := &HashSet[K]{}
	if m != nil {
		s.m = *HashMapValues(m, func(V) struct{} { return struct{}{} })
	}
	return s
}

// GroupOf is the list of key in the map that `groupBy` fills, a new one when the key has none. The key is asked for its hash as often as by Kotlin's `getOrPut`, once for a key that is
// there (P-876). The pointer is good until groups changes.
func GroupOf[K, T any](groups *HashMap[K, []T], key K) *[]T {
	i := groups.find(key)
	if i < 0 {
		groups.Put(key, nil)
		i = len(groups.entries) - 1
	}
	return &groups.entries[i].val
}

// AppendTo is the step of `groupBy { .. }`: element goes to the end of the list of key.
func AppendTo[K, T any](groups *HashMap[K, []T], key K, element T) {
	group := GroupOf(groups, key)
	*group = append(*group, element)
}

// hashedMap is a *HashMap, a *HashSet, a *LinkedMap, a *LinkedSet or the keys of a map, of any type arguments, as an equality with a map of another Go type sees it (P-481).
type hashedMap interface {
	Len() int
	isSet() bool
	// lookup is the value of the key and whether it is there (Unit's struct{} of a set).
	lookup(key any) (any, bool)
	// equalsMap reports whether the Go map m has the same keys with equal values.
	equalsMap(m reflect.Value) bool
	// anyEntries are the keys and their values (Unit's struct{} of a set), in order.
	anyEntries() iter.Seq2[any, any]
}

func (m *HashMap[K, V]) isSet() bool { return false }

func (m *HashMap[K, V]) lookup(key any) (any, bool) {
	if m.buckets == nil {
		return m.valueAt(m.findOnly(key))
	}
	for _, i := range m.buckets[HashCode(key)] {
		if Equals(key, m.entries[i].key) {
			return m.entries[i].val, true
		}
	}
	return nil, false
}

// valueAt is at as an any.
func (m *HashMap[K, V]) valueAt(i int) (any, bool) {
	if i < 0 {
		return nil, false
	}
	return m.entries[i].val, true
}

func (m *HashMap[K, V]) equalsMap(o reflect.Value) bool { return goMapEquals(m, o) }

// goMapEquals is the equality of a hashed map or set and the Go map o.
func goMapEquals(h hashedMap, o reflect.Value) bool {
	if o.Kind() != reflect.Map || isSetType(o.Type()) != h.isSet() || o.Len() != h.Len() {
		return false
	}
	if equalsForNull {
		return Equals(h, hashedCopy(o))
	}
	for _, k := range o.MapKeys() {
		if v, ok := h.lookup(keyValue(k)); !ok || !EqualsNulls(v, o.MapIndex(k).Interface(), NullsAll, NullsAll) {
			return false
		}
	}
	return true
}

// hashedCopy is the Go map o as a HashMap, or a HashSet when it is a set: the comparisons of a program with equalsForNull, where the side that is asked counts (P-712), are
// written once, for hashed maps.
func hashedCopy(o reflect.Value) hashedMap {
	if isSetType(o.Type()) {
		s := HashSetOf[any]()
		for _, k := range o.MapKeys() {
			s.Add(keyValue(k))
		}
		return s
	}
	m := HashMapOf[any, any]()
	for _, k := range o.MapKeys() {
		m.Put(keyValue(k), o.MapIndex(k).Interface())
	}
	return m
}

// Equals is `m == other`: the same keys (by Equals) with equal values, also of a map of other type arguments or of a Go map (P-481).
func (m *HashMap[K, V]) Equals(other any) bool {
	if o, ok := other.(*HashMap[K, V]); ok && (m == nil || o == nil || m == o) {
		return m == o
	}
	return m != nil && mapEqualsAny(m, &m.orderedEntries, other)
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

// HashSetOfOne is `setOf(a)`: a read-only set that does not ask its element for the hash (HashMapOfOne).
func HashSetOfOne[E any](element E) *HashSet[E] {
	s := &HashSet[E]{}
	s.m.add(element, struct{}{})
	return s
}

// ReadOnlyHashSet is the new set that `xs.toSet()` fills, and `setOf(*xs)`: nobody changes the result, and on the JVM the only element of such a set is not asked for its hash (P-876).
func ReadOnlyHashSet[E any](elements ...E) *HashSet[E] {
	s := &HashSet[E]{}
	s.m.readOnly = true
	for _, e := range elements {
		s.Add(e)
	}
	return s
}

// Len is `s.size`.
func (s *HashSet[E]) Len() int { return s.m.n }

// Has is `x in s` and `s.contains(x)`.
func (s *HashSet[E]) Has(e E) bool { return s.m.Has(e) }

// Add is `s.add(e)`: true when the element was not there. It asks the element for its hash once, as the JVM does (P-867: a hashCode of the program may have an effect).
func (s *HashSet[E]) Add(e E) bool {
	if s.m.buckets == nil && s.m.first(e, struct{}{}) {
		return true
	}
	h := HashCode(e)
	if s.m.findHashed(e, h) >= 0 {
		return false
	}
	s.m.insert(e, struct{}{}, h)
	return true
}

// Remove is `s.remove(e)`: true when the element was there.
func (s *HashSet[E]) Remove(e E) bool { return s.m.Remove(e) }

// Clear is `s.clear()`.
func (s *HashSet[E]) Clear() { s.m.Clear() }

// All is the loop `for (x in s)`, in insertion order.
func (s *HashSet[E]) All() iter.Seq[E] {
	if s == nil {
		return func(func(E) bool) {}
	}
	return s.m.keys()
}

// String is the text Kotlin prints, `[a, b]`.
func (s *HashSet[E]) String() string { return elementsString(s.All()) }

func (s *HashSet[E]) isSet() bool { return true }

func (s *HashSet[E]) lookup(key any) (any, bool) { return s.m.lookup(key) }

func (s *HashSet[E]) anyEntries() iter.Seq2[any, any] { return s.m.anyEntries() }

func (s *HashSet[E]) equalsMap(o reflect.Value) bool { return goMapEquals(s, o) }

// Equals is `s == other`: the same elements, also of a set of another element type or of a Go map (P-481).
func (s *HashSet[E]) Equals(other any) bool {
	if o, ok := other.(*HashSet[E]); ok && (s == nil || o == nil || s == o) {
		return s == o
	}
	return s != nil && elementsEqual(s, s.All(), other)
}

// HashCode is Kotlin's `Set.hashCode()`: the sum of the hashes of the elements.
func (s *HashSet[E]) HashCode() int { return elementsHash(s.All()) }

// Iterator is `s.iterator()`, also of the set as an Iterable value (P-497), in insertion order.
func (s *HashSet[E]) Iterator() Iterator[E] { return keyIterator(&s.m) }

// Cursor is Iterator of a set that can be changed: Remove removes the element that Next returned last.
func (s *HashSet[E]) Cursor() MutableIterator[E] { return keyIterator(&s.m) }
