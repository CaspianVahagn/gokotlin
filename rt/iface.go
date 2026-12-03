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
func Is[T any](x any) bool {
	_, ok := x.(T)
	return ok
}

// AsOrNil is Kotlin's `x as? T`: x when it holds a T, else the zero value of T (nil for a class reference or an interface).
func AsOrNil[T any](x any) T {
	v, _ := x.(T)
	return v
}

// AnyOrNil is a nullable value type (`Int?`, a `*int` box) given to `Any` / `Any?` (Q103): the value itself, nil for null, so that `x is Int` holds for it.
func AnyOrNil[T any](p *T) any {
	if p == nil {
		return nil
	}
	return *p
}
