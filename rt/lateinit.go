package rt

// Lateinit is a `lateinit var` that is not a member of a class: a top-level property or a local variable (P-21, Q193). A member of a class has its
// accessors (`Name()` / `SetName(v)`, P-09); a package or local variable has no accessor to put the check into, so the variable itself is the
// holder, and its reads and writes are `x.Get("x")` and `x.Set(v)`. The zero value is the unset state.
type Lateinit[T any] struct {
	v   T
	set bool
}

// Get is the read of the variable [name]: the value, or `UninitializedPropertyAccessException` while it is unset.
func (l *Lateinit[T]) Get(name string) T {
	if !l.set {
		LateinitFailed(name)
	}
	return l.v
}

// Set is the write of the variable; from then on it is initialised.
func (l *Lateinit[T]) Set(v T) {
	l.v = v
	l.set = true
}

// IsSet is `::x.isInitialized`.
func (l *Lateinit[T]) IsSet() bool { return l.set }
