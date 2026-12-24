package rt

import (
	"errors"
	"io"
	"testing"
)

// The conversion table of docs/spec/05-exceptions.md (S4-03): each runtime panic is provoked by the Go runtime itself, recovered, and converted.
// The messages are Go 1.27's (the text matching of runtimeErrorException); the Kotlin kind and message are what the table says.
func TestRuntimePanicConversion(t *testing.T) {
	zero := 0
	var nilPtr *int
	var nilMap map[string]int
	var small []int
	var anyStr any = "s"
	var nilIface io.Reader
	var nilAny any
	tests := []struct {
		name    string
		f       func()
		is      func(Throwable) bool
		message string // the Kotlin message ("" for a null message, checked when wantMsg)
		wantMsg bool
	}{
		{"index out of range", func() { _ = small[10] }, func(t Throwable) bool { return Is[IndexOutOfBoundsException](t) }, "Index 10 out of bounds for length 0", true},
		{"negative size", func() { _ = make([]int, zero-1) }, func(t Throwable) bool { return Is[IllegalArgumentException](t) }, "makeslice: len out of range", true},
		{"slice bounds", func() { _ = small[:zero+5] }, func(t Throwable) bool { return Is[IndexOutOfBoundsException](t) }, "slice bounds out of range [:5] with capacity 0", true},
		{"nil pointer", func() { _ = *nilPtr }, func(t Throwable) bool { return Is[NullPointerException](t) }, "invalid memory address or nil pointer dereference", true},
		{"integer divide by zero", func() { _ = 1 / zero }, func(t Throwable) bool { return Is[ArithmeticException](t) }, "/ by zero", true},
		{"interface conversion", func() { _ = anyStr.(int) }, func(t Throwable) bool { return Is[ClassCastException](t) }, "interface conversion: interface {} is string, not int", true},
		{"interface conversion of a nil interface (P-401)", func() { _ = nilIface.(*errReader) }, func(t Throwable) bool { return Is[NullPointerException](t) }, "invalid memory address or nil pointer dereference", true},
		{"interface conversion of a nil any (P-401)", func() { _ = nilAny.(int) }, func(t Throwable) bool { return Is[NullPointerException](t) }, "invalid memory address or nil pointer dereference", true},
		{"missing method is not nil", func() { _ = anyStr.(io.Reader) }, func(t Throwable) bool { return Is[ClassCastException](t) }, "interface conversion: string is not io.Reader: missing method Read", true},
		{"nil map write is not converted", func() { nilMap["k"] = 1 }, func(t Throwable) bool { return Is[GoError](t) }, "assignment to entry in nil map", true},
		{"other value", func() { panic(42) }, func(t Throwable) bool { return Is[RuntimeException](t) && !Is[GoError](t) }, "42", true},
		{"error value", func() { panic(io.EOF) }, func(t Throwable) bool { return Is[GoError](t) }, "EOF", true},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			r := recovered(tc.f)
			if r == nil {
				t.Fatal("no panic")
			}
			th := ToThrowable(r)
			if !tc.is(th) {
				t.Fatalf("converted to %s (%T), not the expected kind", th.Kind(), th)
			}
			if tc.wantMsg {
				m := th.Message()
				if m == nil || *m != tc.message {
					t.Fatalf("message = %v, want %q", m, tc.message)
				}
			}
		})
	}
}

// A Go error panicked is a GoError whose err is that error, and errors.Is reaches it (S4-03).
func TestGoErrorKeepsTheOriginalError(t *testing.T) {
	r := recovered(func() { panic(io.ErrUnexpectedEOF) })
	g, ok := ToThrowable(r).(GoError)
	if !ok {
		t.Fatalf("not a GoError: %T", ToThrowable(r))
	}
	if g.Err() != io.ErrUnexpectedEOF {
		t.Fatalf("Err() = %v, want the original error", g.Err())
	}
	if !errors.Is(g, io.ErrUnexpectedEOF) {
		t.Fatal("errors.Is does not reach the original error")
	}
	if g.Cause() != nil {
		t.Fatal("a Go error has no cause")
	}
}

// The index message reads Go's text as Kotlin's, and keeps any other text.
func TestIndexOutOfBoundsMessage(t *testing.T) {
	tests := []struct {
		text string
		want string
	}{
		{"index out of range [10] with length 3", "Index 10 out of bounds for length 3"},
		{"index out of range [-1]", "index out of range [-1]"},
		{"index out of range", "index out of range"},
		{"slice bounds out of range", "slice bounds out of range"},
	}
	for _, tc := range tests {
		t.Run(tc.text, func(t *testing.T) {
			if got := indexOutOfBoundsMessage(tc.text); got != tc.want {
				t.Fatalf("got %q, want %q", got, tc.want)
			}
		})
	}
}

// errReader is an io.Reader of the nil-interface row (P-401: the direct call x.(*K).M() of a closed-world build).
type errReader struct{}

func (*errReader) Read([]byte) (int, error) { return 0, io.EOF }
