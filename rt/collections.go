package rt

import (
	"fmt"
	"reflect"
	"slices"
	"sort"
	"strconv"
	"strings"
)

// Structural toString / equals / hashCode of the collections (P-10, Q169). A Kotlin List is a Go slice, a Set a `map[T]struct{}`, a Map a
// `map[K]V`, and a `MutableList` that more than one holder sees is a `*[]T` (ADR-0004): ToString, Equals and HashCode (which see them as `any`)
// read through that pointer and give the text, the equality and the hash Kotlin gives.

// collectionOf returns the slice or map held by v (through the pointer of a boxed MutableList), or ok == false for any other value. A Go `[]byte` is a
// `List<UByte>`, or the ByteArray that it stands for in an `Any` (P-235): Kotlin gives an array no text and no equality by its elements, so the elements are
// those of the list, unsigned (P-481).
func collectionOf(v any) (reflect.Value, bool) {
	rv := reflect.ValueOf(v)
	if rv.Kind() == reflect.Pointer && !rv.IsNil() && rv.Elem().Kind() == reflect.Slice {
		rv = rv.Elem()
	}
	switch rv.Kind() {
	case reflect.Slice, reflect.Map:
		return rv, true
	}
	return reflect.Value{}, false
}

// isSetType reports whether t is the Go form of a Kotlin Set, `map[T]struct{}`.
func isSetType(t reflect.Type) bool {
	return t.Kind() == reflect.Map && t.Elem().Kind() == reflect.Struct && t.Elem().NumField() == 0
}

// collectionString is `[a, b]` of a List, `[a, b]` of a Set and `{k=v}` of a Map. A map has no insertion order in Go (D14): the entries
// are written in the order of their keys, so that the text of one map is always the same.
func collectionString(rv reflect.Value) string { return collectionStringNulls(rv, NullsAll) }

// collectionStringNulls is collectionString whose elements (map values) are written by elementStringNulls with the Nulls e (P-416): a nil slice or map
// among them is `null` where e says so, else the empty collection. The elements of a Set and the keys of a Map are never collections (Q11).
func collectionStringNulls(rv reflect.Value, e Nulls) string {
	var sb strings.Builder
	switch {
	case rv.Kind() == reflect.Slice:
		sb.WriteByte('[')
		for i := 0; i < rv.Len(); i++ {
			if i > 0 {
				sb.WriteString(", ")
			}
			sb.WriteString(elementStringNulls(rv.Index(i), e))
		}
		sb.WriteByte(']')
	case isSetType(rv.Type()):
		sb.WriteByte('[')
		for i, k := range sortedKeys(rv) {
			if i > 0 {
				sb.WriteString(", ")
			}
			sb.WriteString(elementString(k))
		}
		sb.WriteByte(']')
	default:
		sb.WriteByte('{')
		for i, k := range sortedKeys(rv) {
			if i > 0 {
				sb.WriteString(", ")
			}
			sb.WriteString(elementString(k))
			sb.WriteByte('=')
			sb.WriteString(elementStringNulls(rv.MapIndex(k), e))
		}
		sb.WriteByte('}')
	}
	return sb.String()
}

// elementString is the text of one element: what ToString gives, and `null` for a nil interface, slice or map (the null of a `List<T>?` element, ADR-0019).
func elementString(v reflect.Value) string { return elementStringNulls(v, NullsAll) }

// elementStringNulls is the text of one element described by the Nulls n (P-416): `null` for a nil interface, and for a nil slice or map where bit 0 of n
// is set (a `List<List<Int>?>` element, a type parameter), else the empty collection (a nil `[]string` in the `[][]string` of a `List<List<String>>` that Go
// made, Q1021). NullsAll, what every depth below the static type's own is, is ToString's text.
func elementStringNulls(v reflect.Value, n Nulls) string {
	if v.Kind() == reflect.Interface && v.IsNil() {
		return "null"
	}
	if (v.Kind() == reflect.Slice || v.Kind() == reflect.Map) && v.IsNil() && !isValueClass(v.Interface()) {
		if n.self() {
			return "null"
		}
		return emptyText(v.Type())
	}
	if n == NullsAll {
		return ToString(v.Interface())
	}
	return ToStringNulls(v.Interface(), n)
}

// emptyText is the text of an empty collection of the Go type t: `[]` of a List or Set, `{}` of a Map.
func emptyText(t reflect.Type) string {
	if t.Kind() == reflect.Map && !isSetType(t) {
		return "{}"
	}
	return "[]"
}

// sortedKeys is the keys of the map rv in the order of their values (numbers, strings), or of their text for any other key.
func sortedKeys(rv reflect.Value) []reflect.Value {
	keys := rv.MapKeys()
	sort.SliceStable(keys, func(i, j int) bool {
		a, b := keys[i], keys[j]
		switch a.Kind() {
		case reflect.Int, reflect.Int8, reflect.Int16, reflect.Int32, reflect.Int64:
			return a.Int() < b.Int()
		case reflect.Uint, reflect.Uint8, reflect.Uint16, reflect.Uint32, reflect.Uint64:
			return a.Uint() < b.Uint()
		case reflect.Float32, reflect.Float64:
			return a.Float() < b.Float()
		case reflect.String:
			return a.String() < b.String()
		}
		return ToString(a.Interface()) < ToString(b.Interface())
	})
	return keys
}

// collectionEquals is Kotlin's `==` of two collections: equal size and equal elements (a List in order, a Set and a Map by key). A List is never
// equal to a Set, and a Set never to a Map. The elements decide, not the Go types that the static types of the two sides gave them (P-481): a `[]int`, a
// `[]*int` and a `[]any` of the same numbers are equal, a `[]int` and a `[]int64` are not unless both are empty. na and nb are the [Nulls] of the elements.
func collectionEquals(a, b reflect.Value, na, nb Nulls) bool {
	if a.Kind() != b.Kind() || a.Len() != b.Len() {
		return false
	}
	if a.Kind() == reflect.Slice {
		if a.Type() != b.Type() {
			if bytes, ok := sameBytes(a, b); ok {
				return bytes || a.Len() == 0
			}
			// P-767: a list of entries and the entries of a map, a Set in Kotlin: in the random order of a Go map they would be equal now and then
			if (a.Type().Elem().Kind() == reflect.Struct || b.Type().Elem().Kind() == reflect.Struct) && isEntrySet(a) != isEntrySet(b) {
				return false
			}
		}
		plain := plainElements(a.Type().Elem())
		for i := 0; i < a.Len(); i++ {
			x, y := a.Index(i).Interface(), b.Index(i).Interface()
			if plain && !Equals(x, y) || !plain && !EqualsNulls(x, y, na, nb) {
				return false
			}
		}
		return true
	}
	if a.Type() != b.Type() && isSetType(a.Type()) != isSetType(b.Type()) {
		return false
	}
	if a.Type().Key() == b.Type().Key() {
		return mapEquals(a, func(k reflect.Value) reflect.Value { return b.MapIndex(k) }, na, nb)
	}
	// keys of two Go types: a key of b by its hash, as rt.HashMap finds it
	keys := make(map[int][]reflect.Value, b.Len())
	for _, k := range b.MapKeys() {
		h := HashCode(k.Interface())
		keys[h] = append(keys[h], k)
	}
	return mapEquals(a, func(k reflect.Value) reflect.Value {
		key := keyValue(k)
		for _, o := range keys[HashCode(key)] {
			if Equals(key, keyValue(o)) {
				return b.MapIndex(o)
			}
		}
		return reflect.Value{}
	}, na, nb)
}

// isEntrySet reports whether the slice v is the entries of a map, a Set in Kotlin ([EntrySet]).
func isEntrySet(v reflect.Value) bool {
	_, ok := v.Interface().(interface{ hashed() *HashMap[any, any] })
	return ok
}

// plainElements reports whether the elements of the Go type t compare by Equals: a class or a box, a pointer or a struct, holds no collection that Nulls describe.
func plainElements(t reflect.Type) bool {
	k := t.Kind()
	return k == reflect.Struct || k == reflect.Pointer && t.Elem().Kind() != reflect.Slice
}

// mapEquals reports whether every key of the Go map a has an equal value in another map of the same size, the value that find gives (the zero Value for a missing key).
// In a program with equalsForNull the value decides for a missing key, which reads as null (P-712).
func mapEquals(a reflect.Value, find func(k reflect.Value) reflect.Value, na, nb Nulls) bool {
	for _, k := range a.MapKeys() {
		w := find(k)
		if !w.IsValid() {
			if equalsForNull && equalsMissing(a.MapIndex(k).Interface()) {
				continue
			}
			return false
		}
		if !EqualsNulls(a.MapIndex(k).Interface(), w.Interface(), na, nb) {
			return false
		}
	}
	return true
}

// keyValue is the Kotlin value of the key k of a Go map: a data class, a Pair or a Triple is stored as its key struct (P-18), whose AsValue is the instance.
func keyValue(k reflect.Value) any {
	if k.Kind() == reflect.Struct {
		if m := k.MethodByName("AsValue"); m.IsValid() {
			return m.Call(nil)[0].Interface()
		}
	}
	return k.Interface()
}

// sameBytes compares a `[]byte` with a `[]int8` (ok is false for any other two types): a `List<UByte>` or the ByteArray that an `Any` holds (P-235) with a
// `List<Byte>` or a ByteArray. An unsigned byte equals no signed one, and an array equals only itself, so the two are equal when they are one memory.
func sameBytes(a, b reflect.Value) (same, ok bool) {
	ka, kb := a.Type().Elem().Kind(), b.Type().Elem().Kind()
	if !(ka == reflect.Uint8 && kb == reflect.Int8 || ka == reflect.Int8 && kb == reflect.Uint8) {
		return false, false
	}
	return a.Len() == b.Len() && a.UnsafePointer() == b.UnsafePointer(), true
}

// collectionHash is Kotlin's hashCode of a collection: List `31 * h + hash(e)` from 1, Set the sum of the element hashes, Map the sum of
// `hash(k) xor hash(v)`. n is the [Nulls] of the elements.
func collectionHash(rv reflect.Value, n Nulls) int {
	switch {
	case rv.Kind() == reflect.Slice:
		h := 1
		for i := 0; i < rv.Len(); i++ {
			h = HashCombine(h, HashCodeNulls(rv.Index(i).Interface(), n))
		}
		return h
	case isSetType(rv.Type()):
		h := 0
		for _, k := range rv.MapKeys() {
			h = int(int32(h + HashCode(k.Interface())))
		}
		return h
	}
	h := 0
	for _, k := range rv.MapKeys() {
		h = int(int32(h + (HashCode(k.Interface()) ^ HashCodeNulls(rv.MapIndex(k).Interface(), n))))
	}
	return h
}

// isNilCollection reports whether v is a nil slice or a nil map: Kotlin's `null` of a nullable collection (`List<T>?`, `Map<K, V>?`, ADR-0019).
// Every collection the program makes is non-nil (`[]T{}`, `map[K]V{}`), so a nil one is a null. A value class that holds a null collection is none ([isValueClass]).
func isNilCollection(v any) bool {
	if v == nil {
		return false
	}
	switch rv := reflect.ValueOf(v); rv.Kind() {
	case reflect.Slice, reflect.Map:
		return rv.IsNil() && !isValueClass(v)
	}
	return false
}

// isNullCollection is isNilCollection or a nil pointer (a nil `MutableList<T>?`).
func isNullCollection(v any) bool { return isNilValue(v) || isNilCollection(v) }

// ToStringNull is the text of a value of a nullable collection type: `null` for a nil slice, map or pointer, else ToString.
func ToStringNull(v any) string {
	v = unOpt(v) // the Opt of a `T?` (P-416)
	// the common values of generic code (a `T`, P-416) without ToString's reflection
	switch x := v.(type) {
	case string:
		return x
	case int:
		return strconv.Itoa(x)
	}
	if isNilCollection(v) {
		return "null"
	}
	return ToString(v) // a nil pointer is "null" there
}

// ToStringNulls is Kotlin's text of a value whose static type says at which depths a nil slice or map is null (the Nulls n, as EqualsNulls, P-416): the
// value itself where bit 0 is set, its elements (map values) where bit 1 is, and so on. A value of a type parameter is NullsAll, ToStringNull (`"$t"` of a
// `T` holding a null `List<Int>?` prints `null`, Q1020); the elements of a non-null `List<List<String>>` are `NullsAll &^ 0b11`, a nil one that Go made
// printing `[]` (Q1021). The generated code calls ToString or ToStringNull where n is NullsAll &^ 0b1 or NullsAll, the text below the static type.
func ToStringNulls(v any, n Nulls) string {
	v = unOpt(v)
	if isNullAt(v, n) {
		return "null"
	}
	if n.elements() == NullsAll {
		return ToString(v)
	}
	if _, ok := v.(fmt.Stringer); ok {
		return ToString(v)
	}
	rv, ok := collectionOf(v)
	if !ok {
		return ToString(v)
	}
	return collectionStringNulls(rv, n.elements())
}

// EqualsNull is `a == b` where one side is a nullable collection: null equals only null, otherwise the elements decide.
func EqualsNull(a, b any) bool {
	if an, bn := isNullCollection(a), isNullCollection(b); an || bn {
		return an && bn || equalsForNull && !an && callEqualsNil(a)
	}
	return Equals(a, b)
}

// HashCodeNull is the hash of a nullable collection: 0 for null.
func HashCodeNull(v any) int {
	if isNullCollection(v) {
		return 0
	}
	return HashCode(v)
}

// ListOrNil is a `MutableList<T>?` (a `*[]T`, nil for null) as a `List<T>?`: the slice, or nil.
func ListOrNil[T any](p *[]T) []T {
	if p == nil {
		return nil
	}
	return *p
}

// PtrList is the list xs of values as a list of nullable values (`List<Double>` as `List<Double?>`, P-122): every element is the address of a copy.
// A nil list stays nil.
func PtrList[T any](xs []T) []*T {
	if xs == nil {
		return nil
	}
	out := make([]*T, len(xs))
	for i, x := range xs {
		out[i] = &x
	}
	return out
}

// WidenList is the list xs as a list of the element type S, a supertype of T (Q88, ADR-0021): Kotlin's List<out E> is covariant, a Go slice is not, so
// the read-only view is a copy. A nil list stays nil; a nil element (also a typed nil pointer) is the zero S, which is nil for an interface.
func WidenList[S, T any](xs []T) []S {
	if xs == nil {
		return nil
	}
	out := make([]S, len(xs))
	for i, x := range xs {
		out[i] = Widen[S](x)
	}
	return out
}

// WidenNilList is WidenList of a list whose elements are nullable lists, arrays, maps or sets (`List<List<Int>?>` as `List<Any?>`, P-343): a nil
// element is null there (ADR-0019), so it is the zero S (the nil interface), not an interface that holds the nil slice or map (which is != nil).
func WidenNilList[S, T any](xs []T) []S {
	if xs == nil {
		return nil
	}
	out := make([]S, len(xs))
	for i, x := range xs {
		if !isNilCollection(any(x)) {
			out[i] = Widen[S](x)
		}
	}
	return out
}

// OrEmpty is a slice that Go handed over (a call result, a field, a package variable) where Kotlin's type says it is a non-null array or list, made
// non-nil before it reaches a place where nil reads as null (a `ByteArray?`, a `List<T>?`: ADR-0019, P-340): xs itself, or the empty slice of its type
// for nil (`bytes.TrimSpace` of only spaces). Neither form allocates.
func OrEmpty[S ~[]E, E any](xs S) S {
	if xs == nil {
		return S{}
	}
	return xs
}

// OrEmptyMap is OrEmpty of a Go map that Kotlin types as a non-null `Map` / `MutableMap` (a nil map field of a zero Go struct, `maps.Clone` of
// one): m itself, or a new empty map for nil, which a `Map<K, V>?` reads as empty and not as null.
func OrEmptyMap[M ~map[K]V, K comparable, V any](m M) M {
	if m == nil {
		return M{}
	}
	return m
}

// RangeLen is the number of elements of the progression first, first+step, ... that does not pass last (step < 0 walks down); 0 when it is empty.
// It is the capacity hint of `(a..b).map { }` (P-123) and `count()` of a range value (P-440; a Char range is a rune range).
func RangeLen[T ~int | ~int64 | ~int32](first, last, step T) int {
	if step > 0 {
		if first > last {
			return 0
		}
		return int((last-first)/step) + 1
	}
	if first < last {
		return 0
	}
	return int((first-last)/-step) + 1
}

// UntilFirst is the `first` of Kotlin's `first until end` for an end that is not known to be more than the least T, for which Kotlin makes the empty
// range `1..0` (P-649): there is no end - 1.
func UntilFirst[T ~int | ~int64](first, end T) T {
	if end-1 > end {
		return 1
	}
	return first
}

// UntilLast is the `last` of a range `until end`: end - 1, 0 for the least T, see UntilFirst.
func UntilLast[T ~int | ~int64](end T) T {
	if end-1 > end {
		return 0
	}
	return end - 1
}

// UntilFirstChar is UntilFirst of Chars, whose least value is 0.
func UntilFirstChar(first, end rune) rune {
	if end == 0 {
		return 1
	}
	return first
}

// UntilLastChar is UntilLast of Chars.
func UntilLastChar(end rune) rune {
	if end == 0 {
		return 0
	}
	return end - 1
}

// UntilLen is the number of elements of `first until end step step`, step > 0: 0 for the least end too.
func UntilLen[T ~int | ~int64 | ~int32](first, end, step T) int {
	if first >= end {
		return 0
	}
	return RangeLen(first, end-1, step)
}

// maxRangeCap is the most room that RangeCap reserves: a longer range may be left early (`(1..n).map { if (it > 3) return it }`), and a range of the
// whole Int has more elements than an int counts.
const maxRangeCap = 1 << 16

// RangeCap is the room to reserve for the elements of the progression first, first+step, ...: RangeLen, at most maxRangeCap (P-497).
func RangeCap[T ~int | ~int64 | ~int32](first, last, step T) int {
	if step > 0 && first > last || step < 0 && first < last {
		return 0
	}
	n := RangeLen(first, last, step)
	if n <= 0 || n > maxRangeCap { // n <= 0: last-first is beyond T
		return maxRangeCap
	}
	return n
}

// ProgressionLast is Kotlin's getProgressionLastElement: the last element of the progression first, first+step, ... that does not pass last
// (step < 0 walks down), last itself when the progression is empty. It is `last` of a stepped range value whose bounds are not constants
// (`(0 until n step 3).last`, P-440). The remainders are taken apart, as in Kotlin, so last-first may exceed T. step is never 0.
func ProgressionLast[T ~int | ~int64 | ~int32](first, last, step T) T {
	if step > 0 {
		if first >= last {
			return last
		}
		return last - differenceModulo(last, first, step)
	}
	if first <= last {
		return last
	}
	return last + differenceModulo(first, last, -step)
}

// differenceModulo is (a - b) mod c for c > 0, without computing a - b.
func differenceModulo[T ~int | ~int64 | ~int32](a, b, c T) T {
	return positiveMod(positiveMod(a, c)-positiveMod(b, c), c)
}

func positiveMod[T ~int | ~int64 | ~int32](a, b T) T {
	m := a % b
	if m < 0 {
		m += b
	}
	return m
}

// ListIndexOf is `xs.indexOf(x)` of a list whose elements compare with equals, not with Go's `==` (P-176, GK-043): a class with an equals (a data
// class), an interface, Any, a type parameter, a box of a nullable value, a Double. It is the index of the first element equal to x, or -1. As on the
// JVM, x is the receiver of equals (`x.equals(e)`, null only equal to null), the equality of Kotlin's `x == e` (Equals). x is an `any`: the argument
// of a `List<Message>` may be a `*Log`, which Go would not infer as the element type of the slice.
func ListIndexOf[E any](xs []E, x any) int {
	for i := range xs {
		if Equals(x, xs[i]) {
			return i
		}
	}
	return -1
}

// ListLastIndexOf is `xs.lastIndexOf(x)` of a list whose elements compare with equals (see ListIndexOf): the index of the last equal element, or -1.
func ListLastIndexOf[E any](xs []E, x any) int {
	for i := len(xs) - 1; i >= 0; i-- {
		if Equals(x, xs[i]) {
			return i
		}
	}
	return -1
}

// ListContains is `x in xs` / `xs.contains(x)` of a list whose elements compare with equals (see ListIndexOf).
func ListContains[E any](xs []E, x any) bool {
	return ListIndexOf(xs, x) >= 0
}

// ListIndexOfArray is ListIndexOf of a list of arrays (`List<IntArray>`, P-481): an array is equal to itself only, so the index of the element that is the array x.
func ListIndexOfArray[T any](xs [][]T, x []T) int {
	return slices.IndexFunc(xs, func(e []T) bool { return SameArray(e, x) })
}

// ListLastIndexOfArray is ListLastIndexOf of a list of arrays (see ListIndexOfArray).
func ListLastIndexOfArray[T any](xs [][]T, x []T) int {
	for i := len(xs) - 1; i >= 0; i-- {
		if SameArray(xs[i], x) {
			return i
		}
	}
	return -1
}

// ListContainsArray is ListContains of a list of arrays (see ListIndexOfArray).
func ListContainsArray[T any](xs [][]T, x []T) bool { return ListIndexOfArray(xs, x) >= 0 }

// LastIndex is `xs.lastIndexOf(x)` of a list whose elements compare with Go's `==` (Int, String, an enum, ...): slices.Index from the end, -1
// when no element is x.
func LastIndex[S ~[]E, E comparable](xs S, x E) int {
	for i := len(xs) - 1; i >= 0; i-- {
		if xs[i] == x {
			return i
		}
	}
	return -1
}
