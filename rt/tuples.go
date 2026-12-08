package rt

// Pair and Triple are Kotlin's kotlin.Pair and kotlin.Triple (S2-08, ADR-0007): immutable tuples that the generated code uses through a pointer
// (`*rt.Pair[int, string]`, like a final class, D11; a nullable Pair is the nil pointer). `Pair(a, b)` is the literal `&rt.Pair[A, B]{...}`, a read
// of `first` the field `First`, and `val (a, b) = p` reads the fields.

// Pair is `Pair<A, B>`.
type Pair[A, B any] struct {
	First  A
	Second B
}

// Triple is `Triple<A, B, C>`.
type Triple[A, B, C any] struct {
	First  A
	Second B
	Third  C
}

// Entry is `Map.Entry<K, V>`: the value that the lambda of `Map.filter` / `mapValues` receives. It is a plain struct passed by value, so the loop
// that visits the entries allocates nothing.
type Entry[K, V any] struct {
	Key   K
	Value V
}

// String is the text of `toString()`: `(1, 2)`, each component printed as Kotlin prints it (`null`, `5.0`, ...).
func (p *Pair[A, B]) String() string {
	return "(" + ToString(p.First) + ", " + ToString(p.Second) + ")"
}

// Equals is `equals` of a data class (D20): the other is a Pair too and every component is Equals to its counterpart.
func (p *Pair[A, B]) Equals(other any) bool {
	o, ok := other.(*Pair[A, B])
	if !ok || o == nil {
		return false
	}
	return p == o || Equals(p.First, o.First) && Equals(p.Second, o.Second)
}

// HashCode is Kotlin's `31 * first.hashCode() + second.hashCode()`.
func (p *Pair[A, B]) HashCode() int { return HashCombine(HashAny(p.First), HashAny(p.Second)) }

// String is the text of `toString()`: `(1, 2, 3)`.
func (t *Triple[A, B, C]) String() string {
	return "(" + ToString(t.First) + ", " + ToString(t.Second) + ", " + ToString(t.Third) + ")"
}

// Equals is `equals` of a data class (D20).
func (t *Triple[A, B, C]) Equals(other any) bool {
	o, ok := other.(*Triple[A, B, C])
	if !ok || o == nil {
		return false
	}
	return t == o || Equals(t.First, o.First) && Equals(t.Second, o.Second) && Equals(t.Third, o.Third)
}

// HashCode is Kotlin's hash of a data class of three properties.
func (t *Triple[A, B, C]) HashCode() int {
	return HashCombine(HashCombine(HashAny(t.First), HashAny(t.Second)), HashAny(t.Third))
}

// HashAny is `x.hashCode()` of a value of type Any? that is a Kotlin primitive, a Pair or Triple, or a class with a HashCode method; null is 0. Any
// other value has no hash that is Kotlin's (the identity hash), so it hashes to 0.
func HashAny(v any) int {
	if isNilValue(v) {
		return 0
	}
	switch x := v.(type) {
	case interface{ HashCode() int }:
		return x.HashCode()
	case int:
		return HashInt(x)
	case int64:
		return HashLong(x)
	case rune:
		return HashChar(x)
	case bool:
		return HashBool(x)
	case float64:
		return HashDouble(x)
	case float32:
		return HashFloat(x)
	case string:
		return HashString(x)
	}
	return 0
}

// isPair and isTriple are the marker methods of the tuples: a Go type of an uninstantiated generic type cannot be tested for (`x is Pair<*, *>`
// has no type arguments to name), so IsPair / IsTriple test for the method (S3-27).
func (p *Pair[A, B]) isPair()        {}
func (t *Triple[A, B, C]) isTriple() {}

// IsPair is `x is Pair<*, *>` (S3-27): a *Pair of any type arguments, and not a nil pointer.
func IsPair(v any) bool {
	_, ok := v.(interface{ isPair() })
	return ok && !isNilValue(v)
}

// IsTriple is `x is Triple<*, *, *>` (S3-27): a *Triple of any type arguments, and not a nil pointer.
func IsTriple(v any) bool {
	_, ok := v.(interface{ isTriple() })
	return ok && !isNilValue(v)
}

// Widen is the value v as the type T of a supertype of its static type (S3-27, Q125): a component of a tuple that is copied with WidenPair. A nil
// value (also a typed nil pointer) is the zero T, which is nil for an interface and for a pointer.
func Widen[T any](v any) T {
	var zero T
	if isNilValue(v) {
		return zero
	}
	return v.(T)
}

// WidenPair is the Pair p as a Pair of the type arguments A2 and B2 that are wider than its own (S3-27, Q125): Kotlin's Pair<out A, out B> is
// covariant, Go's generic types are not, so the tuple is copied (it is immutable: the copy is as good as the original).
func WidenPair[A2, B2, A, B any](p *Pair[A, B]) *Pair[A2, B2] {
	if p == nil {
		return nil
	}
	return &Pair[A2, B2]{First: Widen[A2](p.First), Second: Widen[B2](p.Second)}
}

// WidenTriple is WidenPair for Triple.
func WidenTriple[A2, B2, C2, A, B, C any](t *Triple[A, B, C]) *Triple[A2, B2, C2] {
	if t == nil {
		return nil
	}
	return &Triple[A2, B2, C2]{First: Widen[A2](t.First), Second: Widen[B2](t.Second), Third: Widen[C2](t.Third)}
}

// IndexedValue is Kotlin's `IndexedValue<T>` (P-129, Q435): the element `xs.withIndex()` yields to `map { }` / `filter { }`. A struct value, like Entry.
type IndexedValue[T any] struct {
	Index int
	Value T
}

// String is the text of `toString()`: `IndexedValue(index=0, value=a)`.
func (v IndexedValue[T]) String() string {
	return "IndexedValue(index=" + ToString(v.Index) + ", value=" + ToString(v.Value) + ")"
}

// WithIndex is `xs.withIndex()` of a list used as a value: a new list of the index / element pairs, never nil.
func WithIndex[T any](xs []T) []IndexedValue[T] {
	out := make([]IndexedValue[T], len(xs))
	for i, x := range xs {
		out[i] = IndexedValue[T]{Index: i, Value: x}
	}
	return out
}
