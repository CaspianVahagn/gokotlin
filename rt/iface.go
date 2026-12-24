package rt

// IfaceOrNil converts a class reference (a Go pointer, nil for Kotlin's null) to the interface type I. A nil pointer stored in an interface
// is a non-nil interface in Go, so `var s Shape = (*Circle)(nil)` would make `s != null` true; this returns the nil interface instead.
func IfaceOrNil[I any, P comparable](p P) I {
	var zero P
	if p == zero {
		var none I
		return none
	}
	return any(p).(I)
}

// Is reports whether x holds a value of the type T: Kotlin's `x is T` for a class or interface of the program (ADR-0002). A nil interface is
// of no type.
//
// It is the plain `x.(T)` and is inlined (P-369), see [As]; a target that is a type parameter or ByteArray is [IsView].
func Is[T any](x any) bool {
	_, ok := x.(T)
	return ok
}

// IsView is [Is] for a target that may be the ByteArray (see [AsView]).
func IsView[T any](x any) bool {
	_, ok := assert[T](x)
	return ok
}

// AsOrNil is Kotlin's `x as? T`: x when it holds a T, else the zero value of T (nil for a class reference or an interface).
//
// It is the plain `x.(T)` and is inlined (P-369), see [As]; a target that is a type parameter or ByteArray is [AsOrNilView].
func AsOrNil[T any](x any) T {
	v, _ := x.(T)
	return v
}

// AsOrNilView is [AsOrNil] for a target that may be the ByteArray (see [AsView]).
func AsOrNilView[T any](x any) T {
	v, _ := assert[T](x)
	return v
}

// IsGo is Kotlin's `x is I` for an interface I of a Go binding stub when x may hold a GoError (its static type is `Any`, `Throwable` or `Exception`; P-409,
// Q841): x itself first (a Kotlin exception class may implement a Go interface), then the Go error that a GoError wraps, so a caught `net.Error` is one.
// It does not look through wrapped errors (`%w`); that is `errors.As`.
//
// It is inlined at the call site (cost 80, the inliner's budget; the .escape pin of golden `go_iface_test_caught_error`): the assertion on x, then the call
// [isGoErrorOf] only where x is not an I.
func IsGo[I any](x any) bool {
	_, ok := x.(I)
	return ok || isGoErrorOf[I](x)
}

//go:noinline
func isGoErrorOf[I any](x any) bool {
	_, ok := goErrorAs[I](x)
	return ok
}

// IsGoV is [IsGo] with the value that passed: x itself, or the Go error of the GoError x, never the GoError around it. The narrowing `if` of a Kotlin `is`
// binds it (`if v, ok := rt.IsGoV[net.Error](e); ok { v.Timeout() }`), so the smart cast calls the methods of the Go error. It is one call (cost 82, just over the
// inliner's budget), [goErrorAs] a second one only where x is not an I; [AsGo] and [AsGoOrNil] go through it.
func IsGoV[I any](x any) (v I, ok bool) {
	if v, ok = x.(I); !ok {
		v, ok = goErrorAs[I](x)
	}
	return
}

// goErrorAs is the Go error of the GoError x as an I.
func goErrorAs[I any](x any) (v I, ok bool) {
	if g, isGoError := x.(GoError); isGoError {
		v, ok = g.Err().(I)
	}
	return
}

// AsGo is Kotlin's `x as I` (and the smart cast after an `x is I`) of [IsGo]: the value of [IsGoV], else the exception of [As] for x (NullPointerException
// for null, ClassCastException `*rt.GoErrorBase cannot be cast to I` for a GoError whose error is no I).
func AsGo[I any](x any, to string) I {
	v, ok := IsGoV[I](x)
	if !ok {
		CastFail(x, to)
	}
	return v
}

// AsGoOrNil is Kotlin's `x as? I` of [IsGo]: the value of [IsGoV], nil when there is none.
func AsGoOrNil[I any](x any) I {
	v, _ := IsGoV[I](x)
	return v
}

// IsGoOrNil is Kotlin's `x is I?` of [IsGo]: true for null.
func IsGoOrNil[I any](x any) bool {
	return x == nil || IsGo[I](x)
}

// AsGoOrNilCast is Kotlin's `x as I?` of [IsGo] (and the smart cast to `I?` of a value that may be null): nil for null, else [AsGo].
func AsGoOrNilCast[I any](x any, to string) I {
	if x == nil {
		var none I
		return none
	}
	return AsGo[I](x, to)
}

// AnyOrNil is a nullable value type (`Int?`, a `*int` box) given to `Any` / `Any?` (Q103): the value itself, nil for null, so that `x is Int` holds for it.
func AnyOrNil[T any](p *T) any {
	if p == nil {
		return nil
	}
	return *p
}

// FuncOrNil is a nullable function value (`(() -> Unit)?`, a Go func whose nil is null) given to `Any` / `Any?` (P-462): the func as an `any`, the nil interface for
// null, so that `x == null` holds for it. F is a func type, which Go has no constraint for; the test reads the data word of the interface, as funcValue does.
func FuncOrNil[F any](f F) any {
	v := any(f)
	if funcValue(v) == nil {
		return nil
	}
	return v
}

// SliceOrNil is a nullable list or array (`List<T>?`, `IntArray?`, a slice whose nil is null, ADR-0019) given to `Any` / `Any?` (P-343): the slice as an
// `any`, the nil interface for null, so that `x == null` holds for it (a nil slice in an interface is != nil). Only for a nullable static type: a non-null
// list that is a nil slice is an empty list and goes into the `any` as it is.
func SliceOrNil[S ~[]E, E any](s S) any {
	if s == nil {
		return nil
	}
	return s
}

// MapOrNil is SliceOrNil of a nullable map or set (`Map<K, V>?`, `Set<T>?`, a map whose nil is null): the map as an `any`, the nil interface for null.
func MapOrNil[M ~map[K]V, K comparable, V any](m M) any {
	if m == nil {
		return nil
	}
	return m
}

// StructOf is the test of a Go struct type that Kotlin holds as a class (a pointer): an interface value holds a Go struct by value (`tea.KeyPressMsg`) or as a
// pointer, and `x is T` is true for both (P-105, Q446). The result is a pointer to the struct: the pointer itself, or a pointer to a copy of the value.
func StructOf[T any](x any) (*T, bool) {
	switch v := x.(type) {
	case *T:
		return v, v != nil
	case T:
		return &v, true
	}
	return nil, false
}

// StructPtr is the struct of an interface value that already passed [StructOf]: the pointer, nil for any other value.
func StructPtr[T any](x any) *T {
	p, _ := StructOf[T](x)
	return p
}

// IsStruct is Kotlin's `x is T` for a Go struct class T (a value or a pointer in the interface).
func IsStruct[T any](x any) bool {
	_, ok := StructOf[T](x)
	return ok
}

// AsStructOrNil is Kotlin's `x as? T` for a Go struct class T.
func AsStructOrNil[T any](x any) *T { return StructPtr[T](x) }

// AsStruct is Kotlin's `x as T` for a Go struct class T: a ClassCastException (or a NullPointerException for nil) otherwise.
func AsStruct[T any](x any, to string) *T {
	if p, ok := StructOf[T](x); ok {
		return p
	}
	return AsView[*T](x, to)
}

// IsStructOrNil is Kotlin's `x is T?` for a Go struct class T (P-322): true for null, else IsStruct.
func IsStructOrNil[T any](x any) bool {
	return x == nil || IsStruct[T](x)
}

// AsStructOrNilCast is Kotlin's `x as T?` for a Go struct class T (P-322): nil for null, else AsStruct (a ClassCastException for another type).
func AsStructOrNilCast[T any](x any, to string) *T {
	if x == nil {
		return nil
	}
	return AsStruct[T](x, to)
}

// BoxValue is a nullable value of a type that Kotlin holds in a box (`Label?` of a value class, a `*Label`; an `Int?`, a nullable enum) given where Kotlin
// expects an interface I (P-226, Q575): the value itself, which carries the methods of the value class, or the nil interface for null. Storing the box would
// make `n is Label` false and `n as Label` a ClassCastException.
func BoxValue[I any, T any](p *T) I {
	var none I
	if p == nil {
		return none
	}
	return any(*p).(I)
}

// StructValue is a Go struct that Kotlin holds as a pointer, passed where Go expects an empty interface (P-119, Q470): the value, the form in which Go
// code puts a message struct into an interface (`tea.KeyPressMsg`), so that its type switch matches. A nil pointer (Kotlin's null) is the nil interface.
func StructValue[I any, T any](p *T) I { return BoxValue[I](p) }

// WidenStructList is a list of Go structs, held as pointers, as a slice of an empty interface type: every element as StructValue (P-119, Q470).
func WidenStructList[S, T any](xs []*T) []S {
	if xs == nil {
		return nil
	}
	out := make([]S, len(xs))
	for i, x := range xs {
		out[i] = StructValue[S](x)
	}
	return out
}
