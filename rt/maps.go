package rt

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
