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
