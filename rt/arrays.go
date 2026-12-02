package rt

// Resize is Kotlin's `copyOf(newSize)` of a primitive array: a new slice of n elements, the first min(len(a), n) copied, the rest the zero value.
func Resize[T any](a []T, n int) []T {
	out := make([]T, n)
	copy(out, a)
	return out
}
