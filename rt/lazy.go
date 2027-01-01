package rt

import (
	"sync"
	"sync/atomic"
)

// Lazy is Kotlin's Lazy<T> (S3-16): the value that the initialiser computes on the first Get, and that every later Get returns. The first Get
// holds the lock while it runs the initialiser (Kotlin's default synchronized mode: concurrent readers wait for one computation). When the
// initialiser panics the value stays unset, so the next Get runs it again, as Kotlin does when its initialiser throws. (sync.Once would not do
// that: it counts a panicking call as done.)
//
// The lock is the default of Kotlin's `lazy(initializer)` (LazyThreadSafetyMode.SYNCHRONIZED); a Lazy made by NewLazyUnsynchronized has none
// (LazyThreadSafetyMode.NONE, S3-24). PUBLICATION is the locked one too: a stronger guarantee than Kotlin's.
//
// done is 1 once value is set and never goes back (only sync/atomic touches it), so whoever sees it reads the value without the lock; asking for the state or the text never waits for
// an initialiser that runs, and never starts one (P-874). The debugger view of the IntelliJ plugin reads done and value by name (GoktValues.kt): done is a plain number
// and no atomic.Bool, whose own field would be one level deeper than the debugger loads.
type Lazy[T any] struct {
	mu             sync.Mutex
	done           uint32
	unsynchronized bool // no lock (NONE); the zero value is the locked Lazy
	init           func() T
	value          T
	source         lazySource // of a Lazy made by NewLazyView, else nil
}

// lazySource is a *Lazy of any type argument: its state and its text.
type lazySource interface {
	IsInitialized() bool
	String() string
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

// LazyOf is `lazyOf(value)`: a Lazy that has its value already (P-878).
func LazyOf[T any](value T) *Lazy[T] { return &Lazy[T]{done: 1, value: value} }

// NewLazyView is the Lazy source as one of a wider type (P-859): init converts the value of source. Kotlin has one object there, so the state and the
// text are those of source (P-874).
func NewLazyView[T any](source lazySource, init func() T) *Lazy[T] {
	return &Lazy[T]{init: init, source: source}
}

// Get is the value of the Lazy: computed by the initialiser on the first call, then the same value.
func (l *Lazy[T]) Get() T {
	if l.isDone() {
		return l.value
	}
	return l.compute()
}

func (l *Lazy[T]) isDone() bool { return atomic.LoadUint32(&l.done) == 1 }

// compute is the Get of a Lazy that had no value yet.
func (l *Lazy[T]) compute() T {
	if !l.unsynchronized {
		l.mu.Lock()
		defer l.mu.Unlock()
	}
	if !l.isDone() {
		l.value = l.init()
		l.init = nil // the initialiser and what it captured are not kept after the value exists
		atomic.StoreUint32(&l.done, 1)
	}
	return l.value
}

// IsInitialized is Kotlin's `isInitialized()`: whether the value is computed.
func (l *Lazy[T]) IsInitialized() bool {
	return l.isDone() || l.source != nil && l.source.IsInitialized()
}

// String is Kotlin's `toString`: the text of the value once it is computed.
func (l *Lazy[T]) String() string {
	switch {
	case l.source != nil:
		return l.source.String()
	case l.isDone():
		return ToString(component(l.value))
	}
	return "Lazy value not initialized yet."
}
