package rt

import (
	"iter"
	"reflect"
)

// LinkedView is `keys`, `values` or `entries` of a LinkedHashMap (P-506): the map itself seen as a collection, so a later change of the map is seen in it
// and Remove changes the map.
type LinkedView[E any] interface {
	Iterable[E]
	Cursor() MutableIterator[E]
	All() iter.Seq[E]
	Len() int
	Has(e E) bool
	Add(e E) bool
	Remove(e E) bool
	Clear()
}

// orderedTable is a LinkedMap or a HashMap.
type orderedTable[K, V any] interface {
	store() *orderedEntries[K, V]
	Get(key K) (V, bool)
	Remove(key K) bool
	Clear()
	lookup(key any) (any, bool)
}

// KeyView is `m.keys`.
func (m *LinkedMap[K, V]) KeyView() LinkedView[K] {
	return keyView[K, V]{tableView[K, V, K]{m, entryKey[K, V]}}
}

// ValueView is `m.values`.
func (m *LinkedMap[K, V]) ValueView() LinkedView[V] {
	return valueView[K, V]{tableView[K, V, V]{m, entryValue[K, V]}}
}

// EntryView is `m.entries`. An entry is a copy of the key and the value.
func (m *LinkedMap[K, V]) EntryView() LinkedView[Entry[K, V]] {
	return entryView[K, V]{tableView[K, V, Entry[K, V]]{m, wholeEntry[K, V]}}
}

// KeyView is `m.keys` of a LinkedHashMap.
func (m *HashMap[K, V]) KeyView() LinkedView[K] {
	return keyView[K, V]{tableView[K, V, K]{m, entryKey[K, V]}}
}

// ValueView is `m.values` of a LinkedHashMap.
func (m *HashMap[K, V]) ValueView() LinkedView[V] {
	return valueView[K, V]{tableView[K, V, V]{m, entryValue[K, V]}}
}

// EntryView is `m.entries` of a LinkedHashMap.
func (m *HashMap[K, V]) EntryView() LinkedView[Entry[K, V]] {
	return entryView[K, V]{tableView[K, V, Entry[K, V]]{m, wholeEntry[K, V]}}
}

func entryKey[K, V any](k K, _ V) K             { return k }
func entryValue[K, V any](_ K, v V) V           { return v }
func wholeEntry[K, V any](k K, v V) Entry[K, V] { return Entry[K, V]{Key: k, Value: v} }
func keyIterator[E any](m orderedTable[E, struct{}]) *tableIterator[E, struct{}, E] {
	return &tableIterator[E, struct{}, E]{m: m, element: entryKey[E, struct{}], walk: m.store().walk()}
}

// tableView is what the three views share; element is what they show of an entry.
type tableView[K, V, E any] struct {
	m       orderedTable[K, V]
	element func(K, V) E
}

func (v tableView[K, V, E]) Len() int { return v.m.store().n }

func (v tableView[K, V, E]) Clear() { v.m.Clear() }

// Add is `add`, which Kotlin's views do not support.
func (v tableView[K, V, E]) Add(E) bool { panic(NewUnsupportedOperationException(nil, nil)) }

func (v tableView[K, V, E]) All() iter.Seq[E] {
	return func(yield func(E) bool) {
		for k, x := range v.m.store().All() {
			if !yield(v.element(k, x)) {
				return
			}
		}
	}
}

func (v tableView[K, V, E]) Iterator() Iterator[E] { return v.Cursor() }

func (v tableView[K, V, E]) Cursor() MutableIterator[E] {
	return &tableIterator[K, V, E]{m: v.m, element: v.element, walk: v.m.store().walk()}
}

func (v tableView[K, V, E]) String() string { return elementsString(v.All()) }

type keyView[K, V any] struct{ tableView[K, V, K] }

func (v keyView[K, V]) Has(key K) bool {
	_, ok := v.m.Get(key)
	return ok
}

func (v keyView[K, V]) Remove(key K) bool { return v.m.Remove(key) }

func (v keyView[K, V]) isSet() bool { return true }

func (v keyView[K, V]) lookup(key any) (any, bool) {
	_, ok := v.m.lookup(key)
	return struct{}{}, ok
}

func (v keyView[K, V]) anyEntries() iter.Seq2[any, any] { return v.m.store().anyEntries() }

func (v keyView[K, V]) equalsMap(o reflect.Value) bool { return goMapEquals(v, o) }

// Equals is Kotlin's `==` of two sets.
func (v keyView[K, V]) Equals(other any) bool { return elementsEqual(v, v.All(), other) }

func (v keyView[K, V]) HashCode() int { return elementsHash(v.All()) }

type valueView[K, V any] struct{ tableView[K, V, V] }

func (v valueView[K, V]) Has(value V) bool {
	for x := range v.All() {
		if EqualsNull(value, x) {
			return true
		}
	}
	return false
}

// Remove removes the first entry with the value.
func (v valueView[K, V]) Remove(value V) bool {
	for k, x := range v.m.store().All() {
		if EqualsNull(value, x) {
			return v.m.Remove(k)
		}
	}
	return false
}

// Equals is the identity: Kotlin's `values` is no set and no list.
func (v valueView[K, V]) Equals(other any) bool {
	o, ok := other.(valueView[K, V])
	return ok && o.m == v.m
}

func (v valueView[K, V]) HashCode() int { return HashCode(v.m.store()) }

type entryView[K, V any] struct{ tableView[K, V, Entry[K, V]] }

func (v entryView[K, V]) Has(e Entry[K, V]) bool {
	x, ok := v.m.Get(e.Key)
	return ok && EqualsNull(x, e.Value)
}

func (v entryView[K, V]) Remove(e Entry[K, V]) bool {
	x, ok := v.m.Get(e.Key)
	return ok && EqualsNull(e.Value, x) && v.m.Remove(e.Key)
}

// Equals is Kotlin's `==` of two sets of entries, also of the entries of a Go map.
func (v entryView[K, V]) Equals(other any) bool { return v.m.store().Entries().Equals(other) }

func (v entryView[K, V]) hashed() *HashMap[any, any] { return v.m.store().Entries().hashed() }

func (v entryView[K, V]) size() int { return v.Len() }

func (v entryView[K, V]) whole() *HashMap[any, struct{}] { return v.m.store().Entries().whole() }

func (v entryView[K, V]) HashCode() int { return elementsHash(v.All()) }

// tableIterator walks the entries that were there when it was made, but for those removed before it reaches them.
type tableIterator[K, V, E any] struct {
	m        orderedTable[K, V]
	element  func(K, V) E
	walk     orderedWalk
	key      K // of the element returned last
	returned bool
}

func (it *tableIterator[K, V, E]) HasNext() bool {
	w := it.walk
	return it.m.store().next(&w) >= 0
}

func (it *tableIterator[K, V, E]) Next() E {
	o := it.m.store()
	i := o.next(&it.walk)
	if i < 0 {
		panic(NewNoSuchElementException(nil, nil))
	}
	e := &o.entries[i]
	it.key, it.returned = e.key, true
	return it.element(e.key, e.val)
}

// Remove removes the element that Next returned last.
func (it *tableIterator[K, V, E]) Remove() {
	if !it.returned {
		panic(NewIllegalStateException(nil, nil))
	}
	it.returned = false
	it.m.Remove(it.key)
}

// Cursor is `m.iterator()` of a LinkedHashMap.
func (m *LinkedMap[K, V]) Cursor() MutableIterator[Entry[K, V]] { return m.EntryView().Cursor() }

// Cursor is `m.iterator()` of a LinkedHashMap.
func (m *HashMap[K, V]) Cursor() MutableIterator[Entry[K, V]] { return m.EntryView().Cursor() }
