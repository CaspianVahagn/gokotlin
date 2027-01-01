package rt

// The copies that stand for Kotlin's read-only view of a map (P-764): a `MutableMap<K, MutableList<V>>` that goes where a `Map<K, List<V>>` is expected. The Go
// map types differ, so the map is new; the lists share their elements with the ones of m. The compiler makes the copy only of a map that nothing changes any more,
// so nobody can tell it from the view.

// MapOfLists is the map m of mutable lists as a map of read-only ones: the slice behind each box. A nil map stays nil.
func MapOfLists[K comparable, V any](m map[K]*[]V) map[K][]V {
	return MapValues(m, func(p *[]V) []V { return *p })
}

// MapValues is the map m with every value converted by f. A nil map stays nil.
func MapValues[K comparable, V, W any](m map[K]V, f func(V) W) map[K]W {
	if m == nil {
		return nil
	}
	out := make(map[K]W, len(m))
	for k, v := range m {
		out[k] = f(v)
	}
	return out
}

// HashMapOfLists is MapOfLists of a HashMap.
func HashMapOfLists[K, V any](m *HashMap[K, *[]V]) *HashMap[K, []V] {
	return HashMapValues(m, func(p *[]V) []V { return *p })
}

// HashMapValues is MapValues of a HashMap: the entries keep their order. No hashCode or equals of a key is asked.
func HashMapValues[K, V, W any](m *HashMap[K, V], f func(V) W) *HashMap[K, W] {
	if m == nil {
		return nil
	}
	out := &HashMap[K, W]{}
	out.entries = make([]orderedEntry[K, W], len(m.entries))
	out.head, out.n, out.last = m.head, m.n, m.last
	for i, e := range m.entries {
		c := orderedEntry[K, W]{key: e.key, seq: e.seq}
		if e.seq > 0 {
			c.val = f(e.val)
		}
		out.entries[i] = c
	}
	if m.buckets == nil { // no key has been hashed yet
		return out
	}
	out.buckets = make(map[int][]int, len(m.buckets))
	for h, b := range m.buckets {
		out.buckets[h] = b[:len(b):len(b)]
	}
	return out
}
