package rt

import (
	"fmt"
	"reflect"
)

// CCE is Kotlin's ClassCastException for a cast of a value of the Go type from to the type to (S3-08): the exception that a failed `as` panics
// with (S4-02, Q100). Its text is `ClassCastException: <from> cannot be cast to <to>`; `from` is the Go type of the value.
func CCE(from, to string) ClassCastException {
	m := from + " cannot be cast to " + to
	return NewClassCastException(&m, nil)
}

// As is Kotlin's `x as T` for a primitive, a class or an interface of the program (ADR-0005): x when it holds a T. A null x is Kotlin's
// NullPointerException (`null cannot be cast to non-null type`), any other value of another type is a ClassCastException (see CCE).
//
// It is the plain Go type assertion `x.(T)` and is small enough to be inlined (P-369): at a call with a concrete T the compiler makes the assertion of the
// call site, with its own cache, not the lookup through the dictionary of a generic function. A target that is a type parameter or ByteArray (where a Go
// `[]byte` also stands for the `[]int8`, P-235) is [AsView].
func As[T any](x any, to string) (v T) {
	var ok bool
	if v, ok = x.(T); !ok { // this shape costs 80, the budget of the inliner: a rewrite that is one node longer is a call again (the .escape pin of golden `cast_inline` fails)
		CastFail(x, to)
	}
	return
}

// AsView is [As] for a target that may be the ByteArray (`a as T` of a type parameter whose argument is ByteArray, `x as ByteArray`): a Go `[]byte` in x
// is accepted as the `[]int8` view that it stands for (see assert).
func AsView[T any](x any, to string) T {
	v, ok := assert[T](x)
	if !ok {
		CastFail(x, to)
	}
	return v
}

// AsParam is Kotlin's `x as T` where T is a type parameter with a nullable bound (`fun <T>`), whose argument may be a nullable type (P-582): null is the nil of
// a T that has one, and only the NullPointerException of [As] where T has none (`Int`). A `T : Any` is [AsView]: Kotlin checks null there.
func AsParam[T any](x any, to string) T {
	v, ok := assert[T](x)
	if !ok && (x != nil || !hasNull[T]()) {
		CastFail(x, to)
	}
	return v
}

// hasNull reports whether the Go type T has a nil, which is Kotlin's null: the type argument may be a nullable type.
func hasNull[T any]() bool {
	switch t := reflect.TypeFor[T](); t.Kind() {
	case reflect.Interface, reflect.Pointer:
		return true
	case reflect.Slice, reflect.Map, reflect.Func, reflect.Chan:
		return !t.Implements(reflect.TypeFor[valueClass]()) // the nil of a value class is its value `Ids(null)` (P-864)
	}
	return false
}

// CastFail throws the exception of a failed `x as to`: NullPointerException for null, else ClassCastException. It is a call that is not inlined, so the
// success path of [As] is a type assertion and a compare. The generated code calls it after the comma-ok assertion of a cast to an interface
// (P-377: `v, ok := x.(I); if !ok { rt.CastFail(x, "I") }`), which Go caches per site where the inlined [As] asserts through its dictionary.
//
//go:noinline
func CastFail(x any, to string) {
	if x == nil {
		m := "null cannot be cast to non-null type " + to
		panic(NewNullPointerException(&m, nil))
	}
	panic(CCE(fmt.Sprintf("%T", x), to))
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
	return AsView[T](x, to)
}

// AsPtrOrNilCast is Kotlin's `x as Int?` (any primitive): nil for a null x, else the box of x; another type is a ClassCastException.
func AsPtrOrNilCast[T any](x any, to string) *T {
	if x == nil {
		return nil
	}
	v := AsView[T](x, to)
	return &v
}

// AsList is Kotlin's `x as List<T>` (also `Collection<T>`, P-334): a read-only list in an `any` is the slice `[]T`, a MutableList the box `*[]T`, whose
// slice it is then (the List view of a MutableList is its slice, ADR-0004). As in Kotlin the type arguments are not checked by the compiler, but Go
// tells instantiations apart: a list of another element type is a ClassCastException, null (also a nil box) the NullPointerException of As.
//
// An Iterable that holds a list is the view of it (P-778): the smart cast of a `var q: Iterable<Int>` after `q = xs`, or `q as List<Int>`.
func AsList[T any](x any, to string) []T {
	x = listOf[T](x)
	if p, ok := x.(*[]T); ok {
		if p == nil {
			return AsView[[]T](nil, to)
		}
		return *p
	}
	return AsView[[]T](x, to)
}

// listOf is the list in the Iterable x: the slice of a SliceIterable, what any other view stands for; every other value as it is.
func listOf[T any](x any) any {
	if _, ok := x.(*ArrayDeque[T]); ok {
		return x // no slice in Go
	}
	x = Unview(x)
	if s, ok := x.(SliceIterable[T]); ok {
		return []T(s)
	}
	return x
}

// AsListOrNil is Kotlin's `x as? List<T>` (P-334): the slice of a list of element type T (see AsList), else nil, which is null for a `List<T>?` (ADR-0019).
func AsListOrNil[T any](x any) []T {
	x = listOf[T](x)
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
