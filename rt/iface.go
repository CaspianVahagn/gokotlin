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
