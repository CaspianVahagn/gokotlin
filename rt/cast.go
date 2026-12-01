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
	v, ok := x.(T)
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
	v, ok := x.(T)
	if !ok {
		return nil
	}
	return &v
}

// Const is the answer of a type test that the static types decide (S3-21, Q110): the operand is evaluated first, as Kotlin evaluates it, and
// the answer is r. A type test of a value whose static type is a user class has no run-time part.
func Const[T any](_ T, r bool) bool { return r }
