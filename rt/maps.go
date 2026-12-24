package rt

import (
	"cmp"
	"slices"
)

// HasKey reports whether m holds key: Kotlin's Map.containsKey and Set.contains (a Go map has no expression for it).
func HasKey[K comparable, V any](m map[K]V, key K) bool {
	_, ok := m[key]
	return ok
}

// GetOrDefault is Kotlin's Map.getOrDefault: the value of key, or def when the key is absent.
func GetOrDefault[K comparable, V any](m map[K]V, key K, def V) V {
	if v, ok := m[key]; ok {
		return v
	}
	return def
}

// GetValue is Kotlin's Map.getValue: the value of key; an absent key throws NoSuchElementException, "Key <key> is missing in the map." (P-10, Q63).
func GetValue[K comparable, V any](m map[K]V, key K) V {
	v, ok := m[key]
	if !ok {
		msg := "Key " + ToString(key) + " is missing in the map."
		panic(NewNoSuchElementException(&msg, nil))
	}
	return v
}

// Keys is Kotlin's `map.keys`: a new set of the keys (a copy, not a view; the order of a Go map is random).
func Keys[K comparable, V any](m map[K]V) map[K]struct{} {
	out := make(map[K]struct{}, len(m))
	for k := range m {
		out[k] = struct{}{}
	}
	return out
}

// Values is Kotlin's `map.values`: a new list of the values, in the random order of a Go map.
func Values[K comparable, V any](m map[K]V) []V {
	out := make([]V, 0, len(m))
	for _, v := range m {
		out = append(out, v)
	}
	return out
}

// Entries is Kotlin's `map.entries`: a new list of the entries, in the random order of a Go map, never nil (ADR-0019). Kotlin has a Set here; an Entry
// holds a value of any type, so it cannot be a Go map key.
func Entries[K comparable, V any](m map[K]V) EntrySet[K, V] {
	out := make([]Entry[K, V], 0, len(m))
	for k, v := range m {
		out = append(out, Entry[K, V]{Key: k, Value: v})
	}
	return out
}

// EntriesBy is Entries for a map whose keys are stored in another form than Kotlin's, the key struct of a data class (P-18, ADR-0024): key makes the Kotlin value
// of each stored key (`PKey.AsValue`).
func EntriesBy[K comparable, V, E any](m map[K]V, key func(K) E) EntrySet[E, V] {
	out := make([]Entry[E, V], 0, len(m))
	for k, v := range m {
		out = append(out, Entry[E, V]{Key: key(k), Value: v})
	}
	return out
}

// SortedKeys is `set.sorted()` (and `map.keys.sorted()`) of keys of a Go ordered type: the keys in order, never a nil slice (ADR-0019).
func SortedKeys[K cmp.Ordered, V any](m map[K]V) []K {
	out := make([]K, 0, len(m))
	for k := range m {
		out = append(out, k)
	}
	slices.Sort(out)
	return out
}

// SortedKeysFunc is SortedKeys for keys without a Go order (an enum or a value class): the order of Compare.
func SortedKeysFunc[K comparable, V any](m map[K]V) []K {
	out := make([]K, 0, len(m))
	for k := range m {
		out = append(out, k)
	}
	slices.SortStableFunc(out, Compare[K])
	return out
}
