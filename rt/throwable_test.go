package rt

import (
	"errors"
	"fmt"
	"io"
	"reflect"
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
			if got := ThrowableText(tt.e); got != tt.want {
				t.Fatalf("ThrowableText = %q, want %q", got, tt.want)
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

// P-388 (Q776): the Go error itself (`e.err`, an `Any`) against a GoError (`eof`): Go's `==` of the errors, both ways round; a Kotlin exception is no Go error.
func TestGoErrorEqualsRawError(t *testing.T) {
	e1, e2 := errors.New("x"), errors.New("x")
	kotlinErr := NewIllegalStateException(Ptr("x"), nil)
	for _, tc := range []struct {
		name string
		a, b any
		want bool
	}{
		{"raw error and its wrapper", e1, WrapError(e1), true},
		{"wrapper and its raw error", WrapError(e1), e1, true},
		{"raw error and another wrapper with the same text", e1, WrapError(e2), false},
		{"wrapper and another raw error with the same text", WrapError(e1), e2, false},
		{"raw error and null", e1, WrapError(nil), false},
		{"null and a wrapper", nil, WrapError(e1), false},
		{"two raw errors", e1, e1, true},
		{"two raw errors with one text", e1, e2, false},
		{"Kotlin exception and a wrapper", kotlinErr, WrapError(e1), false},
		{"wrapper and a Kotlin exception", WrapError(e1), kotlinErr, false},
		{"wrapper of a Kotlin exception and the exception", WrapError(kotlinErr), kotlinErr, false},
		{"Kotlin exception and itself", kotlinErr, kotlinErr, true},
		{"raw error and a string", e1, "x", false},
	} {
		if got := Equals(tc.a, tc.b); got != tc.want {
			t.Errorf("%s: Equals = %v, want %v", tc.name, got, tc.want)
		}
	}
}

func TestTraceFrames(t *testing.T) {
	f := func(fn string, line int) frame { return frame{fn, "x.kt", line} }
	tests := []struct {
		name string
		fs   []frame
		fold bool
		want []string
	}{
		{"throw keeps every frame", []frame{f("main.main.func1", 4), f("main.main", 3)}, false, []string{"main.main:4", "main.main:3"}},
		{"closure folds into its function", []frame{f("main.Pick", 1), f("main.main.func1", 4), f("main.main", 3)}, true, []string{"main.Pick:1", "main.main:4"}},
		{"nested closures fold", []frame{f("main.F.func1.2", 7), f("main.F.func1", 6), f("main.F", 5), f("main.G", 9)}, true, []string{"main.F:7", "main.G:9"}},
		{"plain recursion is kept", []frame{f("main.R", 2), f("main.R", 2), f("main.main", 8)}, true, []string{"main.R:2", "main.R:2", "main.main:8"}},
		{"other function between is kept", []frame{f("main.A.func1", 1), f("main.B", 2), f("main.A", 3)}, true, []string{"main.A:1", "main.B:2", "main.A:3"}},
		{"runtime frames are dropped", []frame{{"runtime.panicIndex", "panic.go", 1}, f("main.Pick", 1)}, true, []string{"main.Pick:1"}},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			var got []string
			for _, tf := range traceFrames(tt.fs, tt.fold) {
				got = append(got, fmt.Sprintf("%s:%d", tf.name, tf.line))
			}
			if !reflect.DeepEqual(got, tt.want) {
				t.Errorf("got %v, want %v", got, tt.want)
			}
		})
	}
}

func TestDropThroughGopanic(t *testing.T) {
	tests := []struct {
		name string
		fns  []string
		want int
	}{
		{"recover closure then gopanic", []string{"main.main.func2", "runtime.gopanic", "runtime.goPanicIndex", "main.Pick"}, 2},
		{"no panic (a throw)", []string{"main.Helper", "main.main"}, 0},
		{"empty", nil, 0},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			var fs []frame
			for _, fn := range tt.fns {
				fs = append(fs, frame{fn: fn})
			}
			if got := dropThroughGopanic(fs); got != tt.want {
				t.Errorf("got %d, want %d", got, tt.want)
			}
		})
	}
}

func panickingIndex(s []int, i int) int { return s[i] }

func TestConvertedPanicStartsAtPanicSite(t *testing.T) {
	var got Throwable
	func() {
		defer func() { got = ToThrowable(recover()) }()
		panickingIndex([]int{1}, 3)
	}()
	for _, pc := range got.Stack() {
		fr, _ := runtime.CallersFrames([]uintptr{pc}).Next()
		if strings.Contains(fr.Function, "TestConvertedPanicStartsAtPanicSite.func") && !strings.Contains(fr.Function, "func1") {
			t.Errorf("the recover closure %s is in the stack", fr.Function)
		}
		if fr.Function == "runtime.gopanic" {
			t.Errorf("runtime.gopanic is in the stack")
		}
	}
	if len(got.Stack()) == 0 {
		t.Fatal("empty stack")
	}
	fr, _ := runtime.CallersFrames(got.Stack()[:1]).Next()
	if !strings.Contains(fr.Function, "panickingIndex") && !strings.Contains(fr.Function, "runtime.") {
		t.Errorf("first frame %s", fr.Function)
	}
}

func derefNil(p *int) int { return *p }

func TestConvertedNilDerefStartsAtPanicSite(t *testing.T) {
	var got Throwable
	func() {
		defer func() { got = ToThrowable(recover()) }()
		derefNil(nil)
	}()
	if _, ok := got.(NullPointerException); !ok {
		t.Fatalf("got %T", got)
	}
	text := StackTraceToString(got)
	lines := strings.Split(text, "\n")
	if len(lines) < 1 || !strings.Contains(text, "NullPointerException") {
		t.Fatalf("trace %q", text)
	}
	for _, l := range lines {
		if strings.Contains(l, "gopanic") {
			t.Errorf("gopanic in %q", text)
		}
	}
}

// P-413 (Q1015): Error() of the GoError wrapper is the Go text, Kotlin's toString (String, ThrowableText, stack traces) keeps `GoError: ...`.
func TestGoErrorTexts(t *testing.T) {
	boom := errors.New("disk gone")
	wrapped := fmt.Errorf("read: %w", boom)
	tests := []struct {
		name string
		err  error
	}{
		{"sentinel", io.EOF},
		{"plain", boom},
		{"wrapping", wrapped},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			g := NewGoError(tc.err)
			if got := g.Error(); got != tc.err.Error() {
				t.Errorf("Error() = %q, want %q", got, tc.err.Error())
			}
			if got, want := g.(fmt.Stringer).String(), "GoError: "+tc.err.Error(); got != want {
				t.Errorf("String() = %q, want %q", got, want)
			}
			if got, want := ThrowableText(g), "GoError: "+tc.err.Error(); got != want {
				t.Errorf("ThrowableText = %q, want %q", got, want)
			}
			if got, want := ToString(g), "GoError: "+tc.err.Error(); got != want {
				t.Errorf("ToString = %q, want %q", got, want)
			}
			if got := fmt.Sprintf("%v|%s", g, g); got != tc.err.Error()+"|"+tc.err.Error() {
				t.Errorf("Sprintf = %q", got)
			}
			if g.Unwrap() != tc.err || !errors.Is(g, tc.err) {
				t.Errorf("Unwrap/errors.Is lost the wrapped error")
			}
			if m := g.Message(); m == nil || *m != tc.err.Error() {
				t.Errorf("Message() = %v, want %q", m, tc.err.Error())
			}
			if tr := StackTraceToString(g); !strings.HasPrefix(tr, "GoError: "+tc.err.Error()+"\n") && tr != "GoError: "+tc.err.Error() {
				t.Errorf("trace starts %q", tr)
			}
			if got := ThrowableText(NewException(Ptr("x"), g)); got != "Exception: x" {
				t.Errorf("cause text = %q", got)
			}
			if m := CauseMessage(g); *m != "GoError: "+tc.err.Error() {
				t.Errorf("CauseMessage = %q", *m)
			}
		})
	}
	// every other exception: Error() is the Kotlin text, as before
	e := NewIllegalStateException(Ptr("bad"), nil)
	if e.Error() != "IllegalStateException: bad" || ThrowableText(e) != e.Error() {
		t.Errorf("Error() = %q", e.Error())
	}
}
