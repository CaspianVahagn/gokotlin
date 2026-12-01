package rt

import "sync"

// Lazy is Kotlin's Lazy<T> (S3-16): the value that the initialiser computes on the first Get, and that every later Get returns. The first Get
// holds the lock while it runs the initialiser (Kotlin's default synchronized mode: concurrent readers wait for one computation). When the
// initialiser panics the value stays unset, so the next Get runs it again, as Kotlin does when its initialiser throws. (sync.Once would not do
// that: it counts a panicking call as done.)
//
// The lock is the default of Kotlin's `lazy(initializer)` (LazyThreadSafetyMode.SYNCHRONIZED); a Lazy made by NewLazyUnsynchronized has none
// (LazyThreadSafetyMode.NONE, S3-24). PUBLICATION is the locked one too: a stronger guarantee than Kotlin's.
type Lazy[T any] struct {
	mu             sync.Mutex
	unsynchronized bool // no lock (NONE); the zero value is the locked Lazy
	init           func() T
	value          T
	done           bool
}

// LazyThreadSafetyMode is Kotlin's `kotlin.LazyThreadSafetyMode` (S3-28): an enum of the stdlib, so a Go named int with Kotlin's ordinals
// (SYNCHRONIZED, PUBLICATION, NONE), as a user enum is (S3-04). The entries are the constants below, named as the entries of a user enum.
type LazyThreadSafetyMode int

const (
	LazyThreadSafetyModeSynchronized LazyThreadSafetyMode = iota
	LazyThreadSafetyModePublication
	LazyThreadSafetyModeNone
)

var lazyThreadSafetyModeNames = [...]string{"SYNCHRONIZED", "PUBLICATION", "NONE"}

// String is the name of the mode: `println(LazyThreadSafetyMode.NONE)` prints `NONE`, as Kotlin does (fmt uses it).
func (m LazyThreadSafetyMode) String() string { return lazyThreadSafetyModeNames[m] }

// NewLazy is `lazy(initializer)`.
func NewLazy[T any](init func() T) *Lazy[T] { return &Lazy[T]{init: init} }

// NewLazyUnsynchronized is `lazy(LazyThreadSafetyMode.NONE, initializer)`: the same value and retry rule as NewLazy, without the lock, so
// concurrent first reads race (Kotlin's contract for NONE: the caller guarantees one thread reads it).
func NewLazyUnsynchronized[T any](init func() T) *Lazy[T] {
	return &Lazy[T]{init: init, unsynchronized: true}
}

// Get is the value of the Lazy: computed by the initialiser on the first call, then the same value.
func (l *Lazy[T]) Get() T {
	if !l.unsynchronized {
		l.mu.Lock()
		defer l.mu.Unlock()
	}
	if !l.done {
		l.value = l.init()
		l.done = true
		l.init = nil // the initialiser and what it captured are not kept after the value exists
	}
	return l.value
}
