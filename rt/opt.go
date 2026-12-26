package rt

// Opt is Kotlin's `T?` inside a generic declaration (Q112, ADR-0021): the value and whether there is one. The zero Opt is null, so `var last: T? = null`
// needs no initialiser and `Cache<Int>` can hold a `T?` although `int` has no nil. Outside of the generic declaration a `T?` is the concrete Go type
// (`*int`, `*Circle`); the generated code converts at the boundary (Some, OptNil, OptBox, Value, Ptr). It is also the `X?` of a value class with several
// properties (a Go struct value) where that is the whole type of a local, parameter, result or property (P-348, ADR-0055 phase 2): a value and a flag
// instead of a box on the heap.
type Opt[T any] struct {
	v  T
	ok bool
}

// optValue is what rt.ToString, rt.Equals, rt.HashCode and rt.IsNil see of an Opt: its value as an `Any?`.
type optValue interface{ optAny() any }

func (o Opt[T]) optAny() any {
	if !o.ok {
		return nil
	}
	return Erase(o.v)
}

// Some is a `T?` that holds v (v is not null).
func Some[T any](v T) Opt[T] { return Opt[T]{v: v, ok: true} }

// None is the null `T?`.
func None[T any]() Opt[T] { return Opt[T]{} }

// OptNil is the `T?` of v where T has a nil (a class, an interface, `Any`, a nullable type argument): null when v is nil, also a typed nil pointer and a
// nil slice or map (a null `List<Int>?`, ADR-0019, P-343).
func OptNil[T any](v T) Opt[T] {
	if isNullCollection(any(v)) {
		return Opt[T]{}
	}
	return Opt[T]{v: v, ok: true}
}

// OptBox is the `T?` of a box `*T` (the Go form of `Int?`): null for nil.
func OptBox[T any](p *T) Opt[T] {
	if p == nil {
		return Opt[T]{}
	}
	return Opt[T]{v: *p, ok: true}
}

// MakeOpt is the `X?` of the Go results `(v, ok)` of a function whose nullable value class result is two results (P-374): null when ok is false, whatever v
// is (a null Opt is always the zero Opt), else v. Kotlin's value of such a call where the uses need the `X?` itself.
func MakeOpt[T any](v T, ok bool) Opt[T] {
	if !ok {
		return Opt[T]{}
	}
	return Opt[T]{v: v, ok: true}
}

// Values is the Opt as the Go results `(v, ok)` of such a function (P-374): `return o.Values()`; v is the zero T when null.
func (o Opt[T]) Values() (T, bool) { return o.v, o.ok }

// Value is the value, the zero T when null: for a type with nil that is Kotlin's null itself (a `T?` read where T is a class or nullable).
func (o Opt[T]) Value() T { return o.v }

// Ptr is the box of the value, nil when null: a `T?` read where T is a value type (`Int?`).
func (o Opt[T]) Ptr() *T {
	if !o.ok {
		return nil
	}
	v := o.v
	return &v
}

// Get is `x!!`: the value, or NullPointerException when null.
func (o Opt[T]) Get() T {
	if !o.ok {
		NPE()
	}
	return o.v
}

// Cast is `x as T` of a `T?` where T is a type parameter with a nullable bound (P-582): the value; null is the nil of a T that has one (`T = String?`), else the
// NullPointerException of Get.
func (o Opt[T]) Cast() T {
	if !o.ok && !hasNull[T]() {
		NPE()
	}
	return o.v
}

// IsNull is `x == null`.
func (o Opt[T]) IsNull() bool { return !o.ok }

// OptValue is BoxValue of an Opt (P-348): a `Segment?` given where Kotlin expects an interface I that the value class implements, the value itself or the
// nil interface for null.
func OptValue[I any, T any](o Opt[T]) I {
	var none I
	if !o.ok {
		return none
	}
	return any(o.v).(I)
}

// WidenOpt is a `T?` as an `S?`, S a supertype of T that is a type parameter of the program too (P-587): null, or the value as an S (Widen).
func WidenOpt[S, T any](o Opt[T]) Opt[S] {
	if !o.ok {
		return Opt[S]{}
	}
	return OptNil(Widen[S](o.v))
}

// EqOptEquals is EqPtrEquals of two Opts (P-348): `a == b` of two `X?` whose X compares with its Equals (a value class whose Go == is not Kotlin's equals).
func EqOptEquals[T Equaler](a, b Opt[T]) bool {
	if !a.ok || !b.ok {
		return a.ok == b.ok
	}
	return a.v.Equals(b.v)
}

// EqOptValEquals is EqValEquals of an Opt (P-348): `a == v` of an `X?` and an X that compares with its Equals.
func EqOptValEquals[T Equaler](a Opt[T], v T) bool { return a.ok && a.v.Equals(v) }

// Any is the `T?` as an `Any?` (what a template, `println` or an `Any?` parameter takes): null, or the value (the box of an `Int?` unwrapped).
func (o Opt[T]) Any() any { return o.optAny() }

// AsOpt is Kotlin's `x as? T` where T is a type parameter of a generic declaration (P-177): the `T?` of x when it holds a T, else null.
// A failed cast is null even for a T without nil (`Int`), where AsOrNil would give the zero value.
func AsOpt[T any](x any) Opt[T] {
	v, ok := assert[T](x)
	if !ok {
		return Opt[T]{}
	}
	return OptNil(v)
}

// AsOptCast is Kotlin's `x as T?` where T is a type parameter of a generic declaration (P-177): null for a null x, the `T?` of x when it
// holds a T, a ClassCastException for another type (see As).
func AsOptCast[T any](x any, to string) Opt[T] {
	if x == nil {
		return Opt[T]{}
	}
	return OptNil(AsView[T](x, to))
}
