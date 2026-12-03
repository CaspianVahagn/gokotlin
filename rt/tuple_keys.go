package rt

// PairKey and TripleKey are the Go map keys of a Kotlin `Pair` / `Triple` whose components are comparable (Int, String, Char, Boolean, enums, value classes;
// P-18, ADR-0024). A `Pair` is a pointer, which Go compares by address; the key is the struct of the components, which Go compares by value as Kotlin's
// data class `equals` does. The generated code converts at every key operation (`rt.KeyOfPair(p)`) and when it reads keys back (`k.AsValue()`).

// PairKey is the key of a `Pair<A, B>`.
type PairKey[A, B comparable] struct {
	First  A
	Second B
}

// KeyOfPair is the key of the pair p.
func KeyOfPair[A, B comparable](p *Pair[A, B]) PairKey[A, B] {
	return PairKey[A, B]{First: p.First, Second: p.Second}
}

// AsValue is the pair of the key (a new one).
func (k PairKey[A, B]) AsValue() *Pair[A, B] { return &Pair[A, B]{First: k.First, Second: k.Second} }

// String is the text of the pair, `(1, 2)`.
func (k PairKey[A, B]) String() string { return k.AsValue().String() }

// HashCode is the hash of the pair.
func (k PairKey[A, B]) HashCode() int { return k.AsValue().HashCode() }

// TripleKey is the key of a `Triple<A, B, C>`.
type TripleKey[A, B, C comparable] struct {
	First  A
	Second B
	Third  C
}

// KeyOfTriple is the key of the triple t.
func KeyOfTriple[A, B, C comparable](t *Triple[A, B, C]) TripleKey[A, B, C] {
	return TripleKey[A, B, C]{First: t.First, Second: t.Second, Third: t.Third}
}

// AsValue is the triple of the key (a new one).
func (k TripleKey[A, B, C]) AsValue() *Triple[A, B, C] {
	return &Triple[A, B, C]{First: k.First, Second: k.Second, Third: k.Third}
}

// String is the text of the triple, `(1, 2, 3)`.
func (k TripleKey[A, B, C]) String() string { return k.AsValue().String() }

// HashCode is the hash of the triple.
func (k TripleKey[A, B, C]) HashCode() int { return k.AsValue().HashCode() }
