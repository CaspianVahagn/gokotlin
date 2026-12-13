package rt

import (
	"errors"
	"io"
	"runtime"
	"strings"
	"testing"
)

func str(s string) *string { return &s }

// appEx is what the code generated for `class AppEx(m: String) : Exception(m)` looks like.
type appEx struct{ ExceptionBase }

func (*appEx) Kind() string { return "AppEx" }

func newAppEx(m string) *appEx {
	a := &appEx{}
	InitThrowable(&a.ThrowableBase, a, &m, nil)
	return a
}

func TestMessageAndCause(t *testing.T) {
	cause := NewRuntimeException(str("y"), nil)
	e := NewIllegalStateException(str("x"), cause)
	if m := e.Message(); m == nil || *m != "x" {
		t.Fatalf("message = %v", m)
	}
	if c := e.Cause(); c == nil || *c.Message() != "y" {
		t.Fatalf("cause = %v", c)
	}
	if NewIllegalStateException(nil, nil).Message() != nil {
		t.Fatal("a null message must stay nil")
	}
	if NewIllegalStateException(nil, nil).Cause() != nil {
		t.Fatal("a null cause must be a nil interface")
	}
}

func TestErrorText(t *testing.T) {
	tests := []struct {
		name string
		e    Throwable
		want string
	}{
		{"message", NewIllegalStateException(str("x"), nil), "IllegalStateException: x"},
		{"no message", NewIllegalStateException(nil, nil), "IllegalStateException"},
		{"throwable", NewThrowable(str("m"), nil), "Throwable: m"},
		{"user subclass", newAppEx("boom"), "AppEx: boom"},
		{"go error", NewGoError(io.EOF), "GoError: EOF"},
		{"cause as message", NewException(CauseMessage(NewError(str("c"), nil)), nil), "Exception: Error: c"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			if got := tt.e.Error(); got != tt.want {
				t.Fatalf("Error() = %q, want %q", got, tt.want)
			}
		})
	}
}

func TestIsChecks(t *testing.T) {
	tests := []struct {
		name string
		x    any
		is   map[string]bool
	}{
		{"user subclass of Exception", newAppEx("m"), map[string]bool{"Throwable": true, "Exception": true, "RuntimeException": false, "Error": false}},
		{"IllegalState", NewIllegalStateException(nil, nil), map[string]bool{"Throwable": true, "Exception": true, "RuntimeException": true, "IllegalState": true, "IllegalArgument": false}},
		{"Error", NewError(nil, nil), map[string]bool{"Throwable": true, "Exception": false, "RuntimeException": false}},
		{"GoError", NewGoError(io.EOF), map[string]bool{"Throwable": true, "Exception": true, "RuntimeException": false, "GoError": true}},
		{"plain string", "x", map[string]bool{"Throwable": false}},
		{"nil", nil, map[string]bool{"Throwable": false}},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			got := map[string]bool{
				"Throwable": Is[Throwable](tt.x), "Exception": Is[Exception](tt.x), "RuntimeException": Is[RuntimeException](tt.x), "Error": Is[Error](tt.x),
				"IllegalState": Is[IllegalStateException](tt.x), "IllegalArgument": Is[IllegalArgumentException](tt.x), "GoError": Is[GoError](tt.x),
			}
			for k, want := range tt.is {
				if got[k] != want {
					t.Errorf("is %s = %v, want %v", k, got[k], want)
				}
			}
		})
	}
}

func TestSatisfiesErrorAndUnwrap(t *testing.T) {
	cause := NewIllegalArgumentException(str("y"), nil)
	var err error = NewRuntimeException(str("x"), cause)
	if got := errors.Unwrap(err); got != error(cause) {
		t.Fatalf("Unwrap = %v, want the cause", got)
	}
	if !errors.Is(err, cause) {
		t.Fatal("errors.Is does not reach the cause")
	}
	var target IllegalArgumentException
	if !errors.As(err, &target) {
		t.Fatal("errors.As does not find the IllegalArgumentException")
	}
	// the typed-nil trap: no cause is a nil error, not a nil Throwable inside an error
	if got := errors.Unwrap(NewRuntimeException(str("x"), nil)); got != nil {
		t.Fatalf("Unwrap without a cause = %#v, want nil", got)
	}
	if got := errors.Unwrap(NewGoError(io.EOF)); got != io.EOF {
		t.Fatalf("GoError.Unwrap = %v, want io.EOF", got)
	}
}

//go:noinline
func construct() Throwable { return NewIllegalStateException(str("x"), nil) }

//go:noinline
func throw(e Throwable) (recovered any) {
	defer func() { recovered = recover() }()
	panic(e)
}

func frames(stack []uintptr) string {
	var names []string
	fs := runtime.CallersFrames(stack)
	for {
		f, more := fs.Next()
		names = append(names, f.Function)
		if !more {
			break
		}
	}
	return strings.Join(names, "\n")
}

func TestStackIsCapturedAtConstruction(t *testing.T) {
	e := construct()
	got := throw(e).(Throwable)
	text := frames(got.Stack())
	if !strings.Contains(text, "rt.construct") {
		t.Fatalf("stack does not name the constructing function:\n%s", text)
	}
	if strings.Contains(text, "rt.throw") {
		t.Fatalf("stack names the throwing function, it must be captured at construction:\n%s", text)
	}
	// the printed trace keeps the frames of the program only (S4-06): the frames of this test binary are not printed
	if st := StackTraceToString(e); st != "IllegalStateException: x" {
		t.Fatalf("StackTraceToString = %q", st)
	}
}

func TestStackTraceToStringShowsCauses(t *testing.T) {
	e := NewRuntimeException(str("outer"), NewIllegalStateException(str("inner"), nil))
	if st := StackTraceToString(e); !strings.Contains(st, "\nCaused by: IllegalStateException: inner") {
		t.Fatalf("no cause in %q", st)
	}
}

func TestToThrowable(t *testing.T) {
	own := NewIllegalStateException(str("x"), nil)
	if ToThrowable(own) != Throwable(own) {
		t.Fatal("a Throwable must stay as it is")
	}
	if _, ok := ToThrowable(io.EOF).(GoError); !ok {
		t.Fatal("an error must become a GoError")
	}
	if got := ToThrowable("boom").Error(); got != "RuntimeException: boom" {
		t.Fatalf("other value = %q", got)
	}
}

// an override of message in a subclass is what Error() prints
type loud struct{ ExceptionBase }

func (*loud) Kind() string     { return "Loud" }
func (*loud) Message() *string { return str("overridden") }

func TestOverriddenMessageIsUsed(t *testing.T) {
	l := &loud{}
	InitThrowable(&l.ThrowableBase, l, str("ignored"), nil)
	if got := l.Error(); got != "Loud: overridden" {
		t.Fatalf("Error() = %q", got)
	}
}

func TestNotImplementedError(t *testing.T) {
	tests := []struct {
		name    string
		e       Throwable
		text    string
		isError bool
		isExc   bool
	}{
		{"default message", NewNotImplementedErrorDefault(), "NotImplementedError: An operation is not implemented.", true, false},
		{"reason", NewNotImplementedError(str("An operation is not implemented: later"), nil), "NotImplementedError: An operation is not implemented: later", true, false},
		{"no message", NewNotImplementedError(nil, nil), "NotImplementedError", true, false},
		{"cause", NewNotImplementedErrorCause(NewIllegalStateException(str("c"), nil)), "NotImplementedError: IllegalStateException: c", true, false},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			if got := tt.e.Error(); got != tt.text {
				t.Errorf("Error() = %q, want %q", got, tt.text)
			}
			if got := Is[Error](tt.e); got != tt.isError {
				t.Errorf("is Error = %v, want %v", got, tt.isError)
			}
			if got := Is[Exception](tt.e); got != tt.isExc {
				t.Errorf("is Exception = %v, want %v", got, tt.isExc)
			}
		})
	}
}

func TestLateinitFailed(t *testing.T) {
	defer func() {
		r := recover()
		e, ok := r.(UninitializedPropertyAccessException)
		if !ok {
			t.Fatalf("LateinitFailed panicked with %T, want UninitializedPropertyAccessException", r)
		}
		if got, want := e.Error(), "UninitializedPropertyAccessException: lateinit property name has not been initialized"; got != want {
			t.Errorf("Error() = %q, want %q", got, want)
		}
		var re RuntimeException = e
		_ = re
	}()
	LateinitFailed("name")
}

func TestNoWhenBranchMatchedException(t *testing.T) {
	cases := []struct {
		name string
		e    NoWhenBranchMatchedException
		text string
	}{
		{"no message (the panic of a `when`)", NewNoWhenBranchMatchedException(nil, nil), "NoWhenBranchMatchedException"},
		{"message", NewNoWhenBranchMatchedException(str("m"), nil), "NoWhenBranchMatchedException: m"},
		{"cause", NewNoWhenBranchMatchedExceptionCause(NewIllegalStateException(str("c"), nil)), "NoWhenBranchMatchedException: IllegalStateException: c"},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			if got := c.e.Error(); got != c.text {
				t.Errorf("Error() = %q, want %q", got, c.text)
			}
			if !Is[RuntimeException](c.e) || Is[IllegalStateException](c.e) {
				t.Errorf("NoWhenBranchMatchedException must be a RuntimeException and nothing more")
			}
			if ToThrowable(c.e) != Throwable(c.e) {
				t.Errorf("ToThrowable must keep it")
			}
		})
	}
}

func TestGoErrorEquals(t *testing.T) {
	e1, e2 := errors.New("x"), errors.New("x")
	for _, tc := range []struct {
		name string
		a, b GoError
		want bool
	}{
		{"two wrappers of one error", NewGoError(e1), NewGoError(e1), true},
		{"two errors with one text", NewGoError(e1), NewGoError(e2), false},
		{"the same wrapper", WrapError(e1), WrapError(e1), true},
	} {
		if got := Equals(tc.a, tc.b); got != tc.want {
			t.Errorf("%s: Equals = %v, want %v", tc.name, got, tc.want)
		}
	}
	if NewGoError(e1).(Hasher).HashCode() != NewGoError(e1).(Hasher).HashCode() {
		t.Errorf("equal errors must hash equally")
	}
	if NewGoError(e1).(*GoErrorBase).Equals(Ptr(1)) {
		t.Errorf("a GoError is not equal to a number")
	}
}
