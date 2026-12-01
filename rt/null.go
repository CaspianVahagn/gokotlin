package rt

import "fmt"

// A nullable value type of Kotlin (`Int?`, `String?`, an enum?) is a Go pointer to a box that nobody writes after it was made, so copying the
// pointer copies the value. A nullable class reference or interface is the Go value itself with nil as null (nothing here).

// Ptr is the box of v: the value of `v` where Kotlin expects `T?`.
func Ptr[T any](v T) *T { return &v }

// NPE aborts with Kotlin's NullPointerException. The exception class itself arrives with the exception hierarchy (S4-01); until then this is a Go panic
// that carries its name.
func NPE() { panic("NullPointerException") }

// Deref is `x!!` of a nullable value type: the value, or NullPointerException when there is none.
func Deref[T any](p *T) T {
	if p == nil {
		NPE()
	}
	return *p
}

// NotNil is `x!!` of a class reference or an interface value: x itself, or NullPointerException when it is nil.
func NotNil[T comparable](x T) T {
	var zero T
	if x == zero {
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
