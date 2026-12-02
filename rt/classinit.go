package rt

import (
	"runtime"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
)

// ClassInit runs the static initialiser of a class once, on its first use (Kotlin's class initialisation, P-09, Q92): the initialisers of the properties of
// a companion object whose effects the program can see. It differs from sync.Once in what Kotlin and the JVM do: the goroutine that is running the
// initialiser and uses the class again (a property that reads another one, a companion function that the initialiser calls) is not blocked; it goes on
// and sees the half-initialised state. Another goroutine waits until the initialiser is done.
//
// The zero value is ready to use. An initialiser that panics leaves the class uninitialised, so the next use runs it again.
type ClassInit struct {
	done  atomic.Bool
	mu    sync.Mutex
	owner atomic.Uint64 // the goroutine that runs the initialiser, 0 when none does
}

// Run runs f unless the class is initialised, or this goroutine is the one that is initialising it.
func (c *ClassInit) Run(f func()) {
	if c.done.Load() {
		return
	}
	id := goroutineID()
	if c.owner.Load() == id {
		return
	}
	c.mu.Lock()
	defer c.mu.Unlock()
	if c.done.Load() {
		return
	}
	c.owner.Store(id)
	defer c.owner.Store(0)
	f()
	c.done.Store(true)
}

// goroutineID is the number of the calling goroutine, read from the header of its stack ("goroutine 18 [running]:"). It is only asked while a class is
// being initialised, never on the path of an initialised class.
func goroutineID() uint64 {
	var buf [64]byte
	s := strings.TrimPrefix(string(buf[:runtime.Stack(buf[:], false)]), "goroutine ")
	id, _ := strconv.ParseUint(s[:strings.IndexByte(s, ' ')], 10, 64)
	return id
}
