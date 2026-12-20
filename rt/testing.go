package rt

import (
	"fmt"
	"os"
	"path/filepath"
	"runtime"
	"strings"
)

// TB is the part of `*testing.T` that TestRecover needs; rt does not import `testing`, so a program that is not a test binary does not link it.
type TB interface {
	Helper()
	Fatalf(format string, args ...any)
}

// TestRecover is deferred first by every `func TestX(t *testing.T)` that gokotlin generates for a `kotlin.test` `@Test` (P-45, ADR-0031): an exception
// that the test body threw (an `AssertionError` of an assertion, or any other one) fails the test. `recover` works here because TestRecover is itself
// the deferred function. `t.Helper` makes Go report the position of the panic, which the `//line` directives make the Kotlin line of the throw
// (`File.kt:12: expected:<1> but was:<2>`); an exception that is not an assertion also lists its Kotlin frames. A test that stops itself (`t.Skip`,
// `t.FailNow`) ends with `runtime.Goexit`, which is not a panic: `recover` is nil here and nothing is done.
func TestRecover(t TB) {
	r := recover()
	if r == nil {
		return
	}
	t.Helper()
	t.Fatalf("%s", failureText(ToThrowable(r)))
}

// subtestRunner is `*testing.T` as Subtest needs it: `Run` takes a func of the concrete `*testing.T`, so Subtest is generic over the type that has it
// (rt does not import `testing`, see TB).
type subtestRunner[T TB] interface {
	TB
	Run(name string, f func(T)) bool
}

// Subtest runs `t.Run(name, ...)` whose body is f(st) under `defer TestRecover(st)` (P-285, spec 08 §6): an assertion or any other exception in f fails the
// subtest `TestX/name` and the other subtests go on, where a panic in a plain `t.Run` goroutine ends the test binary. It returns what `t.Run` returns.
func Subtest[T subtestRunner[T]](t T, name string, f func(T)) bool {
	return t.Run(name, func(st T) {
		defer TestRecover(st)
		f(st)
	})
}

// failureText is what TestRecover reports for the exception e: the message of an assertion, and for any other exception its text and frames.
func failureText(e Throwable) string {
	if _, ok := e.(AssertionError); ok {
		if m := e.Message(); m != nil {
			return *m
		}
		return "AssertionError"
	}
	var sb strings.Builder
	sb.WriteString("uncaught exception: " + ThrowableText(e))
	for _, f := range kotlinFrames(e.Stack()) {
		sb.WriteString("\n\tat " + f)
	}
	for c := e.Cause(); c != nil; c = c.Cause() {
		sb.WriteString("\nCaused by: " + ThrowableText(c))
		for _, f := range kotlinFrames(c.Stack()) {
			sb.WriteString("\n\tat " + f)
		}
	}
	return sb.String()
}

// kotlinFrames are the frames of stack that lie in a `.kt` file (`File.kt:12`, relative to the working directory when it is below it), innermost first.
func kotlinFrames(stack []uintptr) []string {
	if len(stack) == 0 {
		return nil
	}
	wd, _ := os.Getwd()
	var out []string
	frames := runtime.CallersFrames(stack)
	for {
		f, more := frames.Next()
		if strings.HasSuffix(f.File, ".kt") {
			file := f.File
			if wd != "" {
				if rel, err := filepath.Rel(wd, file); err == nil && !strings.HasPrefix(rel, "..") {
					file = rel
				}
			}
			out = append(out, fmt.Sprintf("%s:%d", filepath.ToSlash(file), f.Line))
		}
		if !more {
			break
		}
	}
	return out
}
