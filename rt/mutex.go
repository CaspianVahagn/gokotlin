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
