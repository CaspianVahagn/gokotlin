package rt

// UninitializedBase is the failure of an open class whose base struct was used before it was initialised: a Go type that embeds `shapes.AnimalBase` without
// calling `shapes.SetAnimalSelf(&x.AnimalBase, x)` and `shapes.InitAnimal(&x.AnimalBase, ...)` has no `self` to dispatch virtual calls to (P-41, ADR-0030 #8).
// [class] is the Kotlin class, [base] its Go struct, [setter] the exported function that links the base (empty when the class does not export it).
// The generated code panics with the result, so the failure is an exception that names the class, not a nil dereference.
func UninitializedBase(class, base, setter string) Throwable {
	msg := class + ": the embedded " + base + " is not initialised: a type that embeds it must be linked and initialised before use"
	if setter != "" {
		msg += " (call " + setter + "(&x." + base + ", x) first, then the Init function of the class)"
	}
	return NewIllegalStateException(Ptr(msg), nil)
}
