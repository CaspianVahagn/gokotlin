package rt

import (
	"runtime"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
)

// ClassInit runs the static initialiser of a class once, on its first use (Kotlin's class initialisation, P-09, Q92; P-21): the initialisers and `init`
// blocks of a companion object whose effects the program can see, and the constructor of an object. It differs from sync.Once in what Kotlin and the
// JVM do:
//
//   - the goroutine that is running the initialiser and uses the class again (a property that reads another one, a companion function that the
//     initialiser calls, an object that reads itself) is not blocked; it goes on and sees the half-initialised state. Another goroutine waits until the
//     initialiser is done;
//   - an initialiser that panics with an Exception makes the first use throw `ExceptionInInitializerError` (the exception is its cause); an Error is
//     thrown as it is. The class is then unusable: every later use throws `NoClassDefFoundError` ("Could not initialize class Name"), the initialiser is
//     not run again.
//
// The zero value is ready to use; Name is the Kotlin name of the class, for the message of NoClassDefFoundError. After the initialisation Run costs one
// atomic load.
type ClassInit struct {
	Name  string
	state atomic.Uint32 // initPending, initDone or initFailed
	mu    sync.Mutex
	owner atomic.Uint64 // the goroutine that runs the initialiser, 0 when none does
}

const (
	initPending uint32 = iota
	initDone
	initFailed
)

// Run runs f unless the class is initialised, or this goroutine is the one that is initialising it. It is small enough for Go to inline (P-887): a loop that calls a
// companion function may have two of them in each round, one in front of the arguments and one in the function.
func (c *ClassInit) Run(f func()) {
	if c.state.Load() != initDone {
		c.start(f)
	}
}

// start is Run for a class that is not initialised, as far as the caller has seen.
func (c *ClassInit) start(f func()) {
	if c.state.Load() == initFailed {
		c.noClassDef()
	}
	id := goroutineID()
	if c.owner.Load() == id {
		return
	}
	c.mu.Lock()
	defer c.mu.Unlock()
	switch c.state.Load() {
	case initDone:
		return
	case initFailed:
		c.noClassDef()
	}
	c.owner.Store(id)
	defer c.owner.Store(0)
	c.run(f)
}

// run runs the initialiser; what it panics with is the Kotlin exception of the panic, wrapped as the JVM does.
func (c *ClassInit) run(f func()) {
	defer func() {
		if r := recover(); r != nil {
			c.state.Store(initFailed)
			t := ToThrowable(r)
			if _, isError := t.(Error); isError {
				panic(t)
			}
			panic(NewExceptionInInitializerErrorCause(t))
		}
	}()
	f()
	c.state.Store(initDone)
}

// noClassDef is the use of a class whose initialiser failed.
func (c *ClassInit) noClassDef() {
	panic(NewNoClassDefFoundError(Ptr("Could not initialize class "+c.Name), nil))
}

// goroutineID is the number of the calling goroutine, read from the header of its stack ("goroutine 18 [running]:"). It is only asked while a class is
// being initialised, never on the path of an initialised class.
func goroutineID() uint64 {
	var buf [64]byte
	s := strings.TrimPrefix(string(buf[:runtime.Stack(buf[:], false)]), "goroutine ")
	id, _ := strconv.ParseUint(s[:strings.IndexByte(s, ' ')], 10, 64)
	return id
}
