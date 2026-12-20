package rt

import "reflect"

// Nulls says where a nil slice or map is Kotlin's null inside a value whose static type nests nullable collections (`List<List<Int>?>`,
// `Map<String, IntArray?>`; ADR-0019, P-346): bit 0 stands for the value itself (`List<Int>?`), bit 1 for its elements or map values, bit 2 for
// theirs, and so on. Where a bit is clear a nil slice or map at that depth is the empty collection: a Go value that Kotlin types non-null (a nil
// `[]string` in the `[][]string` of a `List<List<String>>`). Equals, HashCode and ListIndexOf cannot tell the two apart from the Go value (both are a
// nil `[]int`), so the generated code passes the depths that its static type makes nullable, written as a binary literal (`0b10`). It is used only
// where some bit above bit 0 is set: every other comparison stays Equals / EqualsNull.
type Nulls uint64

// NullsAll says that a nil slice or map is null at every depth: the Nulls of a value whose static type is a type parameter (`fun <T> same(a: T, b: T) =
// a == b`, P-405, Q822), which may be instantiated by a nullable collection (`same<List<Int>?>(null, emptyList())` is false) and in which, as in
// IsNil, only null is nil: every collection a program creates is non-nil. `NullsAll &^ 0b1` is the same below the top (`List<T>`).
const NullsAll = ^Nulls(0)

// self reports whether a nil slice or map is null at the top of the value.
func (n Nulls) self() bool { return n&1 != 0 }

// elements is the Nulls of the elements (or map values) of the value. The top bit stays (P-416): NullsAll and `NullsAll &^ 0b1` say "every depth from
// here on", at any depth, so that NullsAll is a fixed point (the text of ToString below a static type).
func (n Nulls) elements() Nulls { return n>>1 | n&(1<<63) }

// isNullAt reports whether v is Kotlin's null where n describes it: the nil interface or a nil pointer always, a nil slice or map where bit 0 says so.
func isNullAt(v any, n Nulls) bool { return isNilValue(v) || (n.self() && isNilCollection(v)) }

// EqualsNulls is Kotlin's `a == b` of two values that hold nullable collections at the depths that na and nb name (P-346): `listOf(null, listOf(1)) ==
// listOf(emptyList(), listOf(1))` of a `List<List<Int>?>` is false, null being equal only to null, while a nil element of a `List<List<Int>>` (a Go value)
// is the empty list as in Equals. Values that are no collections compare as in Equals.
func EqualsNulls(a, b any, na, nb Nulls) bool {
	a, b = unOpt(a), unOpt(b)
	// the common values of generic code (NullsAll, P-405) are never null: Equals of two Ints or two Strings without its reflection
	switch x := a.(type) {
	case int:
		if y, ok := b.(int); ok {
			return x == y
		}
	case string:
		if y, ok := b.(string); ok {
			return x == y
		}
	}
	if an, bn := isNullAt(a, na), isNullAt(b, nb); an || bn {
		return an && bn
	}
	if na.elements() == 0 && nb.elements() == 0 {
		return Equals(a, b)
	}
	if _, ok := a.(Equaler); ok {
		return Equals(a, b)
	}
	ca, ok := collectionOf(a)
	if !ok {
		return Equals(a, b)
	}
	cb, ok := collectionOf(b)
	return ok && collectionEqualsNulls(ca, cb, na.elements(), nb.elements())
}

// collectionEqualsNulls is collectionEquals whose elements (map values) are compared by EqualsNulls with na and nb.
func collectionEqualsNulls(a, b reflect.Value, na, nb Nulls) bool {
	if a.Kind() != b.Kind() || a.Type() != b.Type() || a.Len() != b.Len() {
		return false
	}
	if a.Kind() == reflect.Slice {
		for i := 0; i < a.Len(); i++ {
			if !EqualsNulls(a.Index(i).Interface(), b.Index(i).Interface(), na, nb) {
				return false
			}
		}
		return true
	}
	for _, k := range a.MapKeys() {
		w := b.MapIndex(k)
		if !w.IsValid() || !EqualsNulls(a.MapIndex(k).Interface(), w.Interface(), na, nb) {
			return false
		}
	}
	return true
}

// HashCodeNulls is Kotlin's hashCode of a value that holds nullable collections at the depths that n names (P-346): a null element hashes as 0, as
// Kotlin's null does, an empty list as 1 (HashCode gave a nil element of a `List<List<Int>?>` the hash of the empty list).
func HashCodeNulls(v any, n Nulls) int {
	v = unOpt(v)
	if isNullAt(v, n) {
		return 0
	}
	if n.elements() == 0 {
		return HashCode(v)
	}
	if _, ok := v.(Hasher); ok {
		return HashCode(v)
	}
	rv, ok := collectionOf(v)
	if !ok {
		return HashCode(v)
	}
	e := n.elements()
	switch {
	case rv.Kind() == reflect.Slice:
		h := 1
		for i := 0; i < rv.Len(); i++ {
			h = HashCombine(h, HashCodeNulls(rv.Index(i).Interface(), e))
		}
		return h
	case isSetType(rv.Type()):
		return collectionHash(rv) // the elements of a Set are keys, never collections (Q11)
	}
	h := 0
	for _, k := range rv.MapKeys() {
		h = int(int32(h + (HashCode(k.Interface()) ^ HashCodeNulls(rv.MapIndex(k).Interface(), e))))
	}
	return h
}

// ListIndexOfNulls is ListIndexOf of a list whose elements are nullable collections at the depths that ne names, x being a value described by nx (P-346):
// `xs.indexOf(null)` of a `List<List<Int>?>` finds the nil element, and `xs.indexOf(emptyList())` does not.
func ListIndexOfNulls[E any](xs []E, x any, ne, nx Nulls) int {
	for i := range xs {
		if EqualsNulls(x, xs[i], nx, ne) {
			return i
		}
	}
	return -1
}

// ListLastIndexOfNulls is ListLastIndexOf with the nullable collections of ListIndexOfNulls.
func ListLastIndexOfNulls[E any](xs []E, x any, ne, nx Nulls) int {
	for i := len(xs) - 1; i >= 0; i-- {
		if EqualsNulls(x, xs[i], nx, ne) {
			return i
		}
	}
	return -1
}

// ListContainsNulls is ListContains with the nullable collections of ListIndexOfNulls.
func ListContainsNulls[E any](xs []E, x any, ne, nx Nulls) bool {
	return ListIndexOfNulls(xs, x, ne, nx) >= 0
}
