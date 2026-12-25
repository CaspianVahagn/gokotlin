package rt

import (
	"fmt"
	"runtime"
	"strings"
)

// ToThrowable is the exception for a recovered panic value (S4-02, S4-03; the table of docs/spec/05-exceptions.md): a Throwable is itself; a Go
// runtime error is the Kotlin exception of its kind (see runtimeErrorException); any other error is a GoError; any other value is a
// RuntimeException with the text of the value (`panic(42)` is `RuntimeException: 42`). The stack is the one of the panic site, folded (fromPanic).
func ToThrowable(v any) Throwable {
	switch x := v.(type) {
	case Throwable:
		return x
	case runtime.Error:
		return fromPanic(runtimeErrorException(x))
	case error:
		return fromPanic(NewGoError(x))
	case *flowAbort:
		return x.throwable()
	default:
		m := fmt.Sprint(v)
		return fromPanic(NewRuntimeException(&m, nil))
	}
}

// fromPanic sets the trace of an exception that was made from a recovered panic (P-299): the stack starts at the panicking function, the throw site, as on
// the JVM, not at the deferred function that recovered; and the closure frames of a function fold into one.
func fromPanic(t Throwable) Throwable {
	if b, ok := t.(interface{ base() *ThrowableBase }); ok {
		b := b.base()
		b.stack = panicSite(b.stack)
		b.folded = true
	}
	return t
}

// runtimeErrorException is the Kotlin exception of a Go runtime error: an index out of range is an IndexOutOfBoundsException, a nil pointer dereference
// a NullPointerException, an integer division by zero an ArithmeticException (`/ by zero`), a `make` of a negative size an IllegalArgumentException, a failed type assertion a ClassCastException. Any other
// runtime error (a fatal one is not recovered at all, see docs/dialect.md) is a GoError.
//
// A type assertion of a nil interface (`interface conversion: text.BlockReader is nil, not *text.blockReaderImpl`) is the NullPointerException of a nil
// dereference, with that message: it is a null where Kotlin had a non-null value, and the direct call `x.(*K).M()` of a closed-world build (P-401,
// ADR-0057) must fail as the interface call `x.M()` of a dev build did (Q991).
//
// The Go runtime has no typed error for these, so the kind is told by the text of the error, which is the only place that reads it: the messages of
// Go 1.27 are pinned by convert_test.go. A Go version that changes a message makes the test fail there, not here.
func runtimeErrorException(e runtime.Error) Throwable {
	text := strings.TrimPrefix(e.Error(), "runtime error: ")
	switch {
	case strings.HasPrefix(text, "index out of range"):
		m := indexOutOfBoundsMessage(text)
		return NewIndexOutOfBoundsException(&m, nil)
	case strings.HasPrefix(text, "slice bounds out of range"):
		return NewIndexOutOfBoundsException(&text, nil)
	case strings.HasPrefix(text, "makeslice: "):
		// a negative array size or list capacity: Kotlin's NegativeArraySizeException / IllegalArgumentException, both RuntimeExceptions
		return NewIllegalArgumentException(&text, nil)
	case text == nilDereference:
		return NewNullPointerException(&text, nil)
	case text == "integer divide by zero":
		m := "/ by zero"
		return NewArithmeticException(&m, nil)
	case strings.HasPrefix(text, "interface conversion: ") && strings.Contains(text, " is nil, not "):
		m := nilDereference
		return NewNullPointerException(&m, nil)
	case strings.HasPrefix(text, "interface conversion"):
		return NewClassCastException(&text, nil)
	}
	return NewGoError(e)
}

// nilDereference is Go's text of a nil pointer dereference, the message of its NullPointerException.
const nilDereference = "invalid memory address or nil pointer dereference"

// indexOutOfBoundsMessage is the text of Kotlin's IndexOutOfBoundsException for Go's `index out of range [10] with length 3`:
// `Index 10 out of bounds for length 3`. Any other text is kept as it is.
func indexOutOfBoundsMessage(text string) string {
	rest, ok := strings.CutPrefix(text, "index out of range [")
	if !ok {
		return text
	}
	idx, after, ok := strings.Cut(rest, "]")
	if !ok {
		return text
	}
	n, ok := strings.CutPrefix(after, " with length ")
	if !ok {
		return text
	}
	return "Index " + idx + " out of bounds for length " + n
}
