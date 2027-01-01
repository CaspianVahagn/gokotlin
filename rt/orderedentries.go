package rt

import (
	"cmp"
	"iter"
	"slices"
	"strings"
)

// orderedEntries is what LinkedMap and HashMap share (P-506, ADR-0060): the entries in insertion order. A removed entry stays as a dead one until there are more
// dead than live entries. Every entry has a number, counted up from 1, that never changes: a walk remembers the number of the entry it was at, so it goes on
// at the right place after the entries were moved, gives no entry twice and ends at the entry that was the last one when it began. A walk that changes its
// own map therefore ends (Kotlin throws ConcurrentModificationException there).
type orderedEntries[K, V any] struct {
	entries []orderedEntry[K, V]
	head    int    // every entry before it is dead: the first one is found at once, also when the front is removed again and again
	n       int    // the number of live entries
	last    int    // the number of the entry added last
	moves   uint32 // how often the entries moved
	// readOnly is of a HashMap only: the first key is asked for its hash when there is a second one, not before (ReadOnlyHashMap). Here it needs no more memory.
	readOnly bool
}

type orderedEntry[K, V any] struct {
	key K
	val V
	seq int // the number of the entry, negative when it is dead
}

func (o *orderedEntries[K, V]) store() *orderedEntries[K, V] { return o }

// Len is `m.size`.
func (o *orderedEntries[K, V]) Len() int { return o.n }

// at is the value of the entry at i, the zero value and false for -1.
func (o *orderedEntries[K, V]) at(i int) (v V, ok bool) {
	if i < 0 {
		return v, false
	}
	return o.entries[i].val, true
}

// lookupAt is the box of the value at i, nil for -1.
func (o *orderedEntries[K, V]) lookupAt(i int) *V {
	if i < 0 {
		return nil
	}
	v := o.entries[i].val
	return &v
}

// getValueAt is the value at i of the entry of key; NoSuchElementException for -1.
func (o *orderedEntries[K, V]) getValueAt(i int, key K) V {
	if i < 0 {
		msg := "Key " + ToString(key) + " is missing in the map."
		panic(NewNoSuchElementException(&msg, nil))
	}
	return o.entries[i].val
}

// add appends an entry and returns its index.
func (o *orderedEntries[K, V]) add(key K, value V) int {
	o.last++
	o.n++
	o.entries = append(o.entries, orderedEntry[K, V]{key: key, val: value, seq: o.last})
	return len(o.entries) - 1
}

// drop marks the entry at i as dead and lets go of its key and value. It reports whether the entries were moved: the index has to be made again.
func (o *orderedEntries[K, V]) drop(i int) bool {
	if !o.kill(i) {
		return false
	}
	o.compact(false)
	return true
}

// kill is drop without moving the entries. It reports whether it is time for compact.
func (o *orderedEntries[K, V]) kill(i int) bool {
	o.entries[i] = orderedEntry[K, V]{seq: -o.entries[i].seq}
	o.n--
	for o.head < len(o.entries) && o.entries[o.head].seq < 0 {
		o.head++
	}
	return len(o.entries) > 16 && o.n*2 < len(o.entries)
}

// compact moves the live entries together. If places is true the result says where the entry at i went, for a live one.
func (o *orderedEntries[K, V]) compact(places bool) (to []int) {
	if places {
		to = make([]int, len(o.entries))
	}
	live := make([]orderedEntry[K, V], 0, o.n+o.n/2)
	for i := o.head; i < len(o.entries); i++ {
		if e := &o.entries[i]; e.seq > 0 {
			if places {
				to[i] = len(live)
			}
			live = append(live, *e)
		}
	}
	o.entries, o.head = live, 0
	o.moves++
	return to
}

// reset removes every entry.
func (o *orderedEntries[K, V]) reset() {
	o.entries, o.head, o.n = nil, 0, 0
	o.moves++
}

// orderedWalk is the place of a walk: the index of the next entry, the number of the last one it gave, the number at which it ends.
type orderedWalk struct {
	i, seq, end int
	moves       uint32
}

func (o *orderedEntries[K, V]) walk() orderedWalk {
	return orderedWalk{i: o.head, end: o.last, moves: o.moves}
}

// next moves w to the next live entry and returns its index, -1 at the end.
func (o *orderedEntries[K, V]) next(w *orderedWalk) int {
	if w.moves != o.moves {
		w.i, _ = slices.BinarySearchFunc(o.entries, w.seq+1, func(e orderedEntry[K, V], seq int) int { return cmp.Compare(max(e.seq, -e.seq), seq) })
		w.moves = o.moves
	}
	for ; w.i < len(o.entries); w.i++ {
		if seq := o.entries[w.i].seq; seq > w.end {
			return -1
		} else if seq > 0 {
			w.i++
			w.seq = seq
			return w.i - 1
		}
	}
	return -1
}

// All is the loop `for ((k, v) in m)`, in insertion order.
func (o *orderedEntries[K, V]) All() iter.Seq2[K, V] {
	return func(yield func(K, V) bool) {
		w := o.walk()
		for i := o.next(&w); i >= 0; i = o.next(&w) {
			if e := &o.entries[i]; !yield(e.key, e.val) {
				return
			}
		}
	}
}

// keys is All without the values.
func (o *orderedEntries[K, V]) keys() iter.Seq[K] {
	return func(yield func(K) bool) {
		w := o.walk()
		for i := o.next(&w); i >= 0; i = o.next(&w) {
			if !yield(o.entries[i].key) {
				return
			}
		}
	}
}

// anyEntries is All with keys and values of type any.
func (o *orderedEntries[K, V]) anyEntries() iter.Seq2[any, any] {
	return func(yield func(any, any) bool) {
		for k, v := range o.All() {
			if !yield(k, v) {
				return
			}
		}
	}
}

// Values is `m.values` of a map that is no LinkedHashMap in Kotlin: a new list, never nil.
func (o *orderedEntries[K, V]) Values() []V {
	out := make([]V, 0, o.n)
	for _, v := range o.All() {
		out = append(out, v)
	}
	return out
}

// Entries is `m.entries` of a map that is no LinkedHashMap in Kotlin: a new list (a Set in Kotlin), never nil.
func (o *orderedEntries[K, V]) Entries() EntrySet[K, V] {
	out := make([]Entry[K, V], 0, o.n)
	for k, v := range o.All() {
		out = append(out, Entry[K, V]{Key: k, Value: v})
	}
	return out
}

// String is the text Kotlin prints, `{a=1, b=2}`.
func (o *orderedEntries[K, V]) String() string {
	var sb strings.Builder
	sb.WriteByte('{')
	for k, v := range o.All() {
		if sb.Len() > 1 {
			sb.WriteString(", ")
		}
		sb.WriteString(ToString(k))
		sb.WriteByte('=')
		sb.WriteString(ToStringNull(v))
	}
	sb.WriteByte('}')
	return sb.String()
}

// HashCode is Kotlin's `Map.hashCode()`: the sum of the hashes of the entries, each the xor of the hash of its key and of its value.
func (o *orderedEntries[K, V]) HashCode() int {
	h := 0
	for k, v := range o.All() {
		h += HashCode(k) ^ HashCodeNull(v)
	}
	return HashInt(h)
}

// elementsString is the text of a set or a view, `[a, b]`.
func elementsString[E any](all iter.Seq[E]) string {
	var sb strings.Builder
	sb.WriteByte('[')
	for e := range all {
		if sb.Len() > 1 {
			sb.WriteString(", ")
		}
		sb.WriteString(ToString(e))
	}
	sb.WriteByte(']')
	return sb.String()
}

// elementsHash is the hash of a set: the sum of the hashes of the elements.
func elementsHash[E any](all iter.Seq[E]) int {
	h := 0
	for e := range all {
		h += HashCode(e)
	}
	return HashInt(h)
}

// mapEqualsAny is `m == other` of a map m that is not nil: the same keys with equal values in any order, also of a map of other type arguments or of a Go
// map (P-481).
func mapEqualsAny[K, V any](m hashedMap, o *orderedEntries[K, V], other any) bool {
	h, ok := other.(hashedMap)
	if !ok {
		rv, isMap := collectionOf(other)
		return isMap && m.equalsMap(rv)
	}
	if isNilValue(other) || h.isSet() || m.Len() != h.Len() {
		return false
	}
	for k, v := range o.All() {
		w, ok := h.lookup(k)
		if !ok {
			if equalsForNull && equalsMissing(v) {
				continue
			}
			return false
		}
		if !EqualsNulls(v, w, NullsAll, NullsAll) {
			return false
		}
	}
	return true
}

// elementsEqual is `s == other` of a set s with the elements all: a set of the same elements, also one of another element type or a Go map (P-481).
func elementsEqual[E any](s hashedMap, all iter.Seq[E], other any) bool {
	o, ok := other.(hashedMap)
	if !ok {
		rv, isMap := collectionOf(other)
		return isMap && s.equalsMap(rv)
	}
	if isNilValue(other) || !o.isSet() || s.Len() != o.Len() {
		return false
	}
	if equalsForNull { // the elements of other are asked, as on the JVM (P-712)
		for e := range o.anyEntries() {
			if _, ok := s.lookup(e); !ok {
				return false
			}
		}
		return true
	}
	for e := range all {
		if _, ok := o.lookup(e); !ok {
			return false
		}
	}
	return true
}
