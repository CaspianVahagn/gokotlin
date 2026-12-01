package rt

import "sync"

// Lazy is Kotlin's Lazy<T> (S3-16): the value that the initialiser computes on the first Get, and that every later Get returns. The first Get
// holds the lock while it runs the initialiser (Kotlin's default synchronized mode: concurrent readers wait for one computation). When the
// initialiser panics the value stays unset, so the next Get runs it again, as Kotlin does when its initialiser throws. (sync.Once would not do
// that: it counts a panicking call as done.)
type Lazy[T any] struct {
	mu    sync.Mutex
	init  func() T
	value T
	done  bool
}

// NewLazy is `lazy(initializer)`.
func NewLazy[T any](init func() T) *Lazy[T] { return &Lazy[T]{init: init} }

// Get is the value of the Lazy: computed by the initialiser on the first call, then the same value.
func (l *Lazy[T]) Get() T {
	l.mu.Lock()
	defer l.mu.Unlock()
	if !l.done {
		l.value = l.init()
		l.done = true
		l.init = nil // the initialiser and what it captured are not kept after the value exists
	}
	return l.value
}
