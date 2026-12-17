package rt

import "sync"

// MutexIsLocked is `Mutex.isLocked` (ADR-0029 section 8, P-32): the Go `sync.Mutex` does not say whether it is held, so the lock is tried. A snapshot:
// a lock that is taken or released by another goroutine at once may answer either way.
func MutexIsLocked(m *sync.Mutex) bool {
	if m.TryLock() {
		m.Unlock()
		return false
	}
	return true
}

// NewMutexLocked is `Mutex(locked)` (P-135, Q267): a mutex that is held from the start when locked is true.
func NewMutexLocked(locked bool) *sync.Mutex {
	m := new(sync.Mutex)
	if locked {
		m.Lock()
	}
	return m
}
