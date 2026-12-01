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
