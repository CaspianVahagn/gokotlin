package rt

import "fmt"

// CCE is the message of Kotlin's ClassCastException for a cast of a value of the Go type from to the type to (S3-08). S4-01 turns the panic
// that carries it into a catchable exception; until then it is a plain Go panic with that text.
func CCE(from, to string) string {
	return "ClassCastException: " + from + " cannot be cast to " + to
}

// As is Kotlin's `x as T` for a primitive, a class or an interface of the program (ADR-0005): x when it holds a T. A null x is Kotlin's
// NullPointerException (`null cannot be cast to non-null type`), any other value of another type is a ClassCastException (see CCE).
func As[T any](x any, to string) T {
	v, ok := x.(T)
	if !ok {
		if x == nil {
			panic("NullPointerException: null cannot be cast to non-null type " + to)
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
