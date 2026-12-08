package rt

import (
	"fmt"
	"reflect"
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

// EqPtr is `a == b` of two nullable values: equal when both are null or both hold equal values (never a comparison of addresses).
func EqPtr[T comparable](a, b *T) bool {
	if a == nil || b == nil {
		return a == b
	}
	return *a == *b
}

// EqVal is `a == v` of a nullable value and a value.
func EqVal[T comparable](a *T, v T) bool { return a != nil && *a == v }

// Str is what Kotlin prints for a nullable value: the value, or null.
func Str[T any](p *T) string {
	if p == nil {
		return "null"
	}
	return fmt.Sprint(*p)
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
// Kotlin's null. A type argument that is not nilable (`Int`) never makes a `T?`, so the answer is false there.
func IsNil[T any](x T) bool { return isNilValue(any(x)) }

// Erase is a value of the type parameter T as an `Any?` (Q113, ADR-0021): what a member of a star-projected `Box<*>` returns for its `T`. A nil
// pointer or interface (also a typed nil) is nil, the pointer of a nullable value type (`Int?`) is its value.
func Erase[T any](x T) any {
	v := any(x)
	if isNilValue(v) {
		return nil
	}
	if rv := reflect.ValueOf(v); rv.Kind() == reflect.Pointer && isScalarKind(rv.Elem().Kind()) {
		return rv.Elem().Interface()
	}
	return v
}

// LookupOpt is `m[k]` of a Map in a generic declaration, where its `V?` is an Opt (Q112): null when the key is missing.
func LookupOpt[K comparable, V any](m map[K]V, k K) Opt[V] {
	v, ok := m[k]
	return Opt[V]{v: v, ok: ok}
}
