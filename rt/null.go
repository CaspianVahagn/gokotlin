package rt

import (
	"fmt"
	"reflect"
	"strconv"
)

// A nullable value type of Kotlin (`Int?`, `String?`, an enum?) is a Go pointer to a box that nobody writes after it was made, so copying the
// pointer copies the value. A nullable class reference or interface is the Go value itself with nil as null (nothing here).

// Ptr is the box of v: the value of `v` where Kotlin expects `T?`.
func Ptr[T any](v T) *T { return &v }

// NPE aborts with Kotlin's NullPointerException (S4-02, Q97): a panic with the exception, which a `catch (e: NullPointerException)` handles.
func NPE() { panic(NewNullPointerException(nil, nil)) }

// Deref is `x!!` of a nullable value type: the value, or NullPointerException when there is none.
func Deref[T any](p *T) T {
	if p == nil {
		NPE()
	}
	return *p
}

// NotNil is `x!!` of a class reference, an interface value or a value of a type parameter: x itself, or NullPointerException when it is nil.
// A typed nil pointer is null too (the convention of Equals).
func NotNil[T any](x T) T {
	if isNilValue(any(x)) || isNilCollection(any(x)) {
		NPE()
	}
	return x
}

// NotNilIface is NotNil of a value whose Go type is an interface of the program's own code (a Kotlin interface or open class, P-371): x itself, or
// NullPointerException when it is the nil interface. Kotlin code only ever makes null as the untyped nil (a nullable class reference is converted by
// IfaceOrNil), so there is no typed nil pointer to look for, and the compare is all it costs: no reflection, and the operand does not escape. An interface
// value from Go (`error`, `io.Reader`) keeps NotNil, which treats a typed nil pointer as null.
func NotNilIface[T any](x T) T {
	if any(x) == nil {
		NPE()
	}
	return x
}

// NotNilSlice is NotNil of a value whose Go type is a slice (`ByteArray?`, `List<T>?`, P-331): x itself, or NullPointerException when it is nil (Kotlin's
// null; an empty slice that is not nil is a value). Unlike NotNil it does not convert x to an `any`, which allocates a copy of the slice header.
func NotNilSlice[S ~[]E, E any](x S) S {
	if x == nil {
		NPE()
	}
	return x
}

// NotNilMap is NotNil of a value whose Go type is a map (`Map<K, V>?`, `Set<E>?`, P-331): x itself, or NullPointerException when it is nil.
func NotNilMap[M ~map[K]V, K comparable, V any](x M) M {
	if x == nil {
		NPE()
	}
	return x
}

// NotNilPtr is NotNil of a value whose Go type is a pointer (a class reference, `MutableList<T>?` as `*[]T`, P-331): x itself, or NullPointerException
// when it is nil. It needs no reflection, so x does not escape through it.
func NotNilPtr[T any](x *T) *T {
	if x == nil {
		NPE()
	}
	return x
}

// NonNil is the value of a Go call (or package variable) whose binding stub declares a non-null result although Go may return nil there (P-160,
// ADR-0048: the `T` of `(T, error)`, a `bind.nonNull` symbol, a functional-option constructor): x itself, or a NullPointerException that names the Go
// declaration [what] when x is a nil pointer, interface, func or channel. The check sits at the call, so a nil never travels on to a later dereference.
// A nil slice or map is a value (an empty list), never reported; a slice whose elements the binding declares non-null (P-236: `List<DirEntry>` of
// `os.ReadDir`) is checked element by element.
func NonNil[T any](x T, what string) T {
	v := any(x)
	if isNilResult(v) {
		nilResult(what)
	}
	if hasNilElement(v) {
		nilElement(what)
	}
	return x
}

// NonNilResults is NonNil for the values of a Go call with several results that a destructuring assigns directly (`ctx, cancel := context.WithCancel(bg)`):
// each of xs is checked, the first nil one is reported.
func NonNilResults(what string, xs ...any) {
	for _, x := range xs {
		if isNilResult(x) {
			nilResult(what)
		}
		if hasNilElement(x) {
			nilElement(what)
		}
	}
}

func nilElement(what string) {
	msg := what + " returned a nil element where its binding declares non-null elements"
	panic(NewNullPointerException(&msg, nil))
}

// hasNilElement: v is a slice of pointers, interfaces, funcs, channels or unsafe pointers with a nil element (P-236), a typed nil in an interface
// element included (as isNilResult). Other slices, and every other value, have none: a slice of values needs no loop.
func hasNilElement(v any) bool {
	rv := reflect.ValueOf(v)
	if rv.Kind() != reflect.Slice {
		return false
	}
	switch rv.Type().Elem().Kind() {
	case reflect.Pointer, reflect.Func, reflect.Chan, reflect.Interface, reflect.UnsafePointer:
		for i := range rv.Len() {
			if isNilResult(rv.Index(i).Interface()) {
				return true
			}
		}
	}
	return false
}

func nilResult(what string) {
	msg := what + " returned nil where its binding declares a non-null result"
	panic(NewNullPointerException(&msg, nil))
}

// isNilResult: the nil interface, or a nil pointer, func, channel or unsafe pointer inside an interface value.
func isNilResult(v any) bool {
	if v == nil {
		return true
	}
	switch rv := reflect.ValueOf(v); rv.Kind() {
	case reflect.Pointer, reflect.Func, reflect.Chan, reflect.Interface, reflect.UnsafePointer:
		return rv.IsNil()
	}
	return false
}

// EqPtr is `a == b` of two nullable values: equal when both are null or both hold equal values (never a comparison of addresses).
func EqPtr[T comparable](a, b *T) bool {
	if a == nil || b == nil {
		return a == b
	}
	return *a == *b
}

// EqPtrDouble is EqPtr of two `Double?` as Kotlin's equals compares them, in the `equals` of a data class (P-475) and for a type parameter (P-650): EqDouble, NaN
// equals NaN and 0.0 is not -0.0, which is what their hashes say. `a == b` of two operands declared `Double?` is IEEE (EqPtr).
func EqPtrDouble(a, b *float64) bool {
	if a == nil || b == nil {
		return a == b
	}
	return EqDouble(*a, *b)
}

// EqPtrFloat is EqPtrDouble of two `Float?`.
func EqPtrFloat(a, b *float32) bool {
	if a == nil || b == nil {
		return a == b
	}
	return EqFloat(*a, *b)
}

// EqVal is `a == v` of a nullable value and a value.
func EqVal[T comparable](a *T, v T) bool { return a != nil && *a == v }

// EqValDouble is EqVal of a `Double?` and a Double as Kotlin's equals compares them (EqPtrDouble).
func EqValDouble(a *float64, v float64) bool { return a != nil && EqDouble(*a, v) }

// EqValFloat is EqValDouble of a `Float?` and a Float.
func EqValFloat(a *float32, v float32) bool { return a != nil && EqFloat(*a, v) }

// EqPtrEquals is EqPtr of a value whose Go == is not Kotlin's equals (P-327): a value class over an interface or a pointer (a struct of one field, whose ==
// compares the interface by identity) or over a slice, a map or a function (which Go cannot compare). The values compare with their Equals method.
func EqPtrEquals[T Equaler](a, b *T) bool {
	if a == nil || b == nil {
		return a == b
	}
	return (*a).Equals(*b)
}

// EqValEquals is EqVal of such a value (EqPtrEquals): a nullable value and a value, compared with Equals.
func EqValEquals[T Equaler](a *T, v T) bool { return a != nil && (*a).Equals(v) }

// Str is what Kotlin prints for a nullable value: the value, or null.
func Str[T any](p *T) string {
	if p == nil {
		return "null"
	}
	return fmt.Sprint(*p)
}

// StrPtr is Str for a nullable Go struct pointer (`*fs.PathError`): null, or what fmt prints for the pointer (its Error or String method, P-360).
func StrPtr[T any](p *T) string {
	if p == nil {
		return "null"
	}
	return fmt.Sprint(p)
}

// StrAny is what Kotlin prints for a nullable Go interface value (`fs.FS?`, `io.Reader?`): null for a nil interface, else what fmt prints for the value (P-360).
func StrAny(v any) string {
	if v == nil {
		return "null"
	}
	return fmt.Sprint(v)
}

// StrDouble is Str for a Double (Kotlin's formatting, `5.0`).
func StrDouble(p *float64) string {
	if p == nil {
		return "null"
	}
	return FormatDouble(*p)
}

// StrFloat is Str for a Float.
func StrFloat(p *float32) string {
	if p == nil {
		return "null"
	}
	return FormatFloat(*p)
}

// StrChar is Str for a Char (a rune prints as its character, not as a number).
func StrChar(p *rune) string {
	if p == nil {
		return "null"
	}
	return string(*p)
}

// The Str of the other value types with a direct conversion (P-356): fmt.Sprint would box *p into an interface (one allocation per use, two for a
// string); these convert the value in place, so p does not escape and an int above 255 costs only its result string.

// StrInt is Str for an Int.
func StrInt(p *int) string {
	if p == nil {
		return "null"
	}
	return strconv.Itoa(*p)
}

// StrLong is Str for a Long.
func StrLong(p *int64) string {
	if p == nil {
		return "null"
	}
	return strconv.FormatInt(*p, 10)
}

// StrShort is Str for a Short.
func StrShort(p *int16) string {
	if p == nil {
		return "null"
	}
	return strconv.FormatInt(int64(*p), 10)
}

// StrByte is Str for a Byte.
func StrByte(p *int8) string {
	if p == nil {
		return "null"
	}
	return strconv.FormatInt(int64(*p), 10)
}

// StrUInt is Str for a UInt (its unsigned number).
func StrUInt(p *uint) string {
	if p == nil {
		return "null"
	}
	return strconv.FormatUint(uint64(*p), 10)
}

// StrULong is Str for a ULong.
func StrULong(p *uint64) string {
	if p == nil {
		return "null"
	}
	return strconv.FormatUint(*p, 10)
}

// StrUShort is Str for a UShort.
func StrUShort(p *uint16) string {
	if p == nil {
		return "null"
	}
	return strconv.FormatUint(uint64(*p), 10)
}

// StrUByte is Str for a UByte.
func StrUByte(p *uint8) string {
	if p == nil {
		return "null"
	}
	return strconv.FormatUint(uint64(*p), 10)
}

// StrBool is Str for a Boolean.
func StrBool(p *bool) string {
	if p == nil {
		return "null"
	}
	return strconv.FormatBool(*p)
}

// StrString is Str for a String: the string itself, or null.
func StrString(p *string) string {
	if p == nil {
		return "null"
	}
	return *p
}

// Lookup is `m[k]` of a Map whose values are value types: the box of the value, or nil (null) when the key is missing.
func Lookup[K comparable, V any](m map[K]V, k K) *V {
	v, ok := m[k]
	if !ok {
		return nil
	}
	return &v
}

// Zero is the zero value of T: `null` where a generic function of Kotlin returns a `T?` and T is instantiated by a nullable type (a Go pointer, an
// interface), ADR-0003.
func Zero[T any]() T {
	var zero T
	return zero
}

// IsNil is `x == null` of a value whose type is a type parameter (ADR-0003): true for the nil interface and for a nil pointer, which both are
// Kotlin's null, and for a nil slice or map, the null of a `T` instantiated by a nullable collection or array (`List<Int>?`, ADR-0019, P-343), as in
// NotNil. A type argument that is not nilable (`Int`) never makes a `T?`, so the answer is false there.
func IsNil[T any](x T) bool { return isNullCollection(any(x)) }

// Erase is a value of the type parameter T as an `Any?` (Q113, ADR-0021): what a member of a star-projected `Box<*>` returns for its `T`, and the
// operand of a type test or cast of a `T` (P-218). A nil pointer or interface (also a typed nil) is nil, the pointer of a nullable value type (`Int?`,
// also `Ids?` of a value class over a list, P-228) is its value, an Opt (the `U?` of a generic declaration given as a `T`) its value or nil. A nil slice or
// map is nil too: the null of a `T` instantiated by a nullable collection or array (`List<Int>?`, ADR-0019, P-343), but not that of a value class (`Ids(null)`, P-864).
func Erase[T any](x T) any {
	v := any(x)
	if o, ok := v.(optValue); ok {
		return o.optAny()
	}
	if isNilValue(v) {
		return nil
	}
	switch rv := reflect.ValueOf(v); rv.Kind() {
	case reflect.Pointer:
		e := rv.Type().Elem()
		if k := e.Kind(); isScalarKind(k) || isCollectionValueClass(e, k) {
			return rv.Elem().Interface()
		}
	case reflect.Slice, reflect.Map:
		if rv.IsNil() && !isValueClass(v) {
			return nil
		}
	}
	return v
}

// LookupOpt is `m[k]` of a Map in a generic declaration, where its `V?` is an Opt (Q112): null when the key is missing.
func LookupOpt[K comparable, V any](m map[K]V, k K) Opt[V] {
	v, ok := m[k]
	return Opt[V]{v: v, ok: ok}
}
