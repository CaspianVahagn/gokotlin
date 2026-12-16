package rt

import "fmt"

// CCE is Kotlin's ClassCastException for a cast of a value of the Go type from to the type to (S3-08): the exception that a failed `as` panics
// with (S4-02, Q100). Its text is `ClassCastException: <from> cannot be cast to <to>`; `from` is the Go type of the value.
func CCE(from, to string) ClassCastException {
	m := from + " cannot be cast to " + to
	return NewClassCastException(&m, nil)
}

// As is Kotlin's `x as T` for a primitive, a class or an interface of the program (ADR-0005): x when it holds a T. A null x is Kotlin's
// NullPointerException (`null cannot be cast to non-null type`), any other value of another type is a ClassCastException (see CCE).
func As[T any](x any, to string) T {
	v, ok := assert[T](x)
	if !ok {
		if x == nil {
			m := "null cannot be cast to non-null type " + to
			panic(NewNullPointerException(&m, nil))
		}
		panic(CCE(fmt.Sprintf("%T", x), to))
	}
	return v
}

// AsPtrOrNil is Kotlin's `x as? T` for a primitive: the box of x when it holds a T, else nil (the type of `as? Int` is `Int?`, a `*int`).
func AsPtrOrNil[T any](x any) *T {
	v, ok := assert[T](x)
	if !ok {
		return nil
	}
	return &v
}

// Const is the answer of a type test that the static types decide (S3-21, Q110): the operand is evaluated first, as Kotlin evaluates it, and
// the answer is r. A type test of a value whose static type is a user class has no run-time part.
func Const[T any](_ T, r bool) bool { return r }

// IsOrNil is Kotlin's `x is T?`: true for null, else whether x holds a T.
func IsOrNil[T any](x any) bool {
	if x == nil {
		return true
	}
	_, ok := assert[T](x)
	return ok
}

// AsOrNilCast is Kotlin's `x as T?` for a class or an interface of the program: nil for a null x, a ClassCastException for another type.
func AsOrNilCast[T any](x any, to string) T {
	var zero T
	if x == nil {
		return zero
	}
	return As[T](x, to)
}

// AsPtrOrNilCast is Kotlin's `x as Int?` (any primitive): nil for a null x, else the box of x; another type is a ClassCastException.
func AsPtrOrNilCast[T any](x any, to string) *T {
	if x == nil {
		return nil
	}
	v := As[T](x, to)
	return &v
}

// AsList is Kotlin's `x as List<T>` (also `Collection<T>`, P-334): a read-only list in an `any` is the slice `[]T`, a MutableList the box `*[]T`, whose
// slice it is then (the List view of a MutableList is its slice, ADR-0004). As in Kotlin the type arguments are not checked by the compiler, but Go
// tells instantiations apart: a list of another element type is a ClassCastException, null (also a nil box) the NullPointerException of As.
func AsList[T any](x any, to string) []T {
	if p, ok := x.(*[]T); ok {
		if p == nil {
			return As[[]T](nil, to)
		}
		return *p
	}
	return As[[]T](x, to)
}

// AsListOrNil is Kotlin's `x as? List<T>` (P-334): the slice of a list of element type T (see AsList), else nil, which is null for a `List<T>?` (ADR-0019).
func AsListOrNil[T any](x any) []T {
	if p, ok := x.(*[]T); ok {
		if p == nil {
			return nil
		}
		return *p
	}
	v, _ := assert[[]T](x)
	return v
}

// AsListOrNilCast is Kotlin's `x as List<T>?` (P-334): nil for null (also a nil box), else AsList.
func AsListOrNilCast[T any](x any, to string) []T {
	if x == nil {
		return nil
	}
	if p, ok := x.(*[]T); ok && p == nil {
		return nil
	}
	return AsList[T](x, to)
}
