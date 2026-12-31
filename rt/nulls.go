package rt

import "reflect"

// Nulls says where a nil slice or map is Kotlin's null inside a value whose static type nests nullable collections (`List<List<Int>?>`,
// `Map<String, IntArray?>`; ADR-0019, P-346): bit 0 stands for the value itself (`List<Int>?`), bit 1 for its elements or map values, bit 2 for
// theirs, and so on. Where a bit is clear a nil slice or map at that depth is the empty collection: a Go value that Kotlin types non-null (a nil
// `[]string` in the `[][]string` of a `List<List<String>>`). Equals, HashCode and ListIndexOf cannot tell the two apart from the Go value (both are a
// nil `[]int`), so the generated code passes the depths that its static type makes nullable, written as a binary literal (`0b10`). It is used where the static
// type has a collection below its top: every other comparison stays Equals / EqualsNull, which read a nil slice or map inside the value as null, as ToString
// prints it (P-481): the value came from an `Any` or a type parameter, and every collection a Kotlin program makes is non-nil.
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
func isNullAt(v any, n Nulls) bool {
	if v = unOpt(v); v == nil {
		return true
	}
	switch rv := reflect.ValueOf(v); rv.Kind() {
	case reflect.Pointer:
		return rv.IsNil()
	case reflect.Func:
		return rv.IsNil() && !isValueClass(v)
	case reflect.Slice, reflect.Map:
		return n.self() && rv.IsNil() && !isValueClass(v)
	}
	return false
}

// EqualsNulls is Kotlin's `a == b` of two values that hold nullable collections at the depths that na and nb name (P-346): `listOf(null, listOf(1)) ==
// listOf(emptyList(), listOf(1))` of a `List<List<Int>?>` is false, null being equal only to null, while a nil element of a `List<List<Int>>` (a Go value)
// is the empty list. Values that are no collections compare as in Equals.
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
		return an && bn || equalsForNull && !an && callEqualsNil(a)
	}
	if _, ok := a.(Equaler); ok {
		return Equals(a, b)
	}
	ca, ok := collectionOf(a)
	if !ok {
		return Equals(a, b)
	}
	cb, ok := collectionOf(b)
	if !ok {
		return Equals(a, b)
	}
	return collectionEquals(ca, cb, na.elements(), nb.elements())
}

// HashCodeNulls is Kotlin's hashCode of a value that holds nullable collections at the depths that n names (P-346): a null element hashes as 0, as
// Kotlin's null does, an empty list as 1 where its bit is clear.
func HashCodeNulls(v any, n Nulls) int {
	v = unOpt(v)
	if isNullAt(v, n) {
		return 0
	}
	if _, ok := v.(Hasher); ok {
		return HashCode(v)
	}
	if rv, ok := collectionOf(v); ok {
		return collectionHash(rv, n.elements())
	}
	return HashCode(v)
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
