package rt

import (
	"fmt"
	"os"
)

// Uncaught is deferred by the generated `main` (S4-02): an exception that nothing caught ends the program the way Kotlin ends it, with
// `Exception in thread "main" <Kind>: <message>` and the frames of the exception on the standard error, and exit status 2 (what an uncaught Go panic
// exits with). `recover` works here because Uncaught is itself the deferred function, not a helper that one calls.
//
// Not handled: a panic of another goroutine, and `runtime.Goexit` (recover sees nothing).
func Uncaught() {
	r := recover()
	if r == nil {
		return
	}
	fmt.Fprintln(os.Stderr, uncaughtText(r))
	os.Exit(2)
}

// uncaughtText is what Uncaught prints for the recovered panic value r.
func uncaughtText(r any) string {
	return `Exception in thread "main" ` + StackTraceToString(ToThrowable(r))
}

// RunDeferred runs the blocks of a `defer { }` that the generated function collected in a list (a `defer` inside a `try` block is registered there,
// because Go would run it when the try's closure ends, Q151), last registered first. It is deferred by the function itself. A block that panics
// does not stop the others: they run before the panic goes on, as with Go's own `defer`.
func RunDeferred(list *[]func()) {
	n := len(*list)
	if n == 0 {
		return
	}
	f := (*list)[n-1]
	// the popped slot is cleared: the list's array must not keep the closure (and what it captured) reachable until the function returns (P-357)
	(*list)[n-1] = nil
	*list = (*list)[:n-1]
	defer RunDeferred(list)
	f()
}
