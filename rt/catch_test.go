package rt

import (
	"errors"
	"io"
	"testing"
)

// P-246: Catch sees what Must / Check would have thrown, and throws on what the catch clause would not have caught.
func TestCatchIsWhatMustThrows(t *testing.T) {
	ise := NewIllegalStateException(Ptr("from kotlin"), nil)
	todo := NewNotImplementedErrorDefault()
	tests := []struct {
		name   string
		err    error
		catch  func(error) Throwable
		caught bool
		check  func(Throwable) bool
	}{
		{"go error as Exception", io.EOF, func(e error) Throwable { return Catch[Exception](e) }, true, func(th Throwable) bool { g, ok := th.(GoError); return ok && errors.Is(g, io.EOF) }},
		{"go error as GoError", io.EOF, func(e error) Throwable { return Catch[GoError](e) }, true, func(th Throwable) bool { return errors.Is(th, io.EOF) }},
		{"go error as Throwable", io.EOF, func(e error) Throwable { return Catch[Throwable](e) }, true, func(th Throwable) bool { return Is[GoError](th) }},
		{"kotlin exception as Exception is itself", ise, func(e error) Throwable { return Catch[Exception](e) }, true, func(th Throwable) bool { return th == Throwable(ise) }},
		{"kotlin exception is no GoError", ise, func(e error) Throwable { return Catch[GoError](e) }, false, func(th Throwable) bool { return th == Throwable(ise) }},
		{"kotlin Error is no Exception", todo, func(e error) Throwable { return Catch[Exception](e) }, false, func(th Throwable) bool { return th == Throwable(todo) }},
		{"kotlin Error as Throwable", todo, func(e error) Throwable { return Catch[Throwable](e) }, true, func(th Throwable) bool { return th == Throwable(todo) }},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			var got Throwable
			r := catch(func() { got = tt.catch(tt.err) })
			if tt.caught {
				if r.panicked != nil {
					t.Fatalf("panicked with %v, want it caught", r.panicked)
				}
				if !tt.check(got) {
					t.Fatalf("caught %T %v", got, got)
				}
				return
			}
			th, ok := r.panicked.(Throwable)
			if !ok || !tt.check(th) {
				t.Fatalf("panicked with %T %v, want the exception thrown on", r.panicked, r.panicked)
			}
		})
	}
}

// The panic of a Must for the same error is the exception that Catch returns (same kind and message).
func TestCatchAgreesWithMust(t *testing.T) {
	r := catch(func() { Must(0, io.EOF) })
	viaPanic := ToThrowable(r.panicked)
	viaCheck := Catch[Exception](io.EOF)
	if viaPanic.Error() != viaCheck.Error() || Is[GoError](viaPanic) != Is[GoError](viaCheck) {
		t.Fatalf("Must threw %v, Catch gives %v", viaPanic, viaCheck)
	}
}

// The cost table of ADR-0006's P-246 amendment: a `try { val n = atoi(s) } catch (e: Exception) { ... }` as the closure with recover (the form before
// P-246), as the function's own deferred recover and as the error check, on the success path and on the failure path.
var benchSink int

func parse(fail bool) (int, error) {
	if fail {
		return 0, io.EOF
	}
	return 42, nil
}

//go:noinline
func viaRecover(fail bool) int {
	var n int
	func() {
		defer func() {
			if r := recover(); r != nil {
				switch ToThrowable(r).(type) {
				case Exception:
					n = -1
				default:
					panic(r)
				}
			}
		}()
		n = Must(parse(fail))
	}()
	return n
}

// The whole-body shape: the function's own deferred recover and a named result, no closure called at once.
//
//go:noinline
func viaFunctionDefer(fail bool) (n int) {
	defer func() {
		if r := recover(); r != nil {
			switch ToThrowable(r).(type) {
			case Exception:
				n = -1
			default:
				panic(r)
			}
		}
	}()
	return Must(parse(fail))
}

//go:noinline
func viaErrorCheck(fail bool) int {
	n, err := parse(fail)
	if err != nil {
		Catch[Exception](err)
		n = -1
	}
	return n
}

func BenchmarkTryRecoverSuccess(b *testing.B) {
	for b.Loop() {
		benchSink += viaRecover(false)
	}
}

func BenchmarkTryErrorCheckSuccess(b *testing.B) {
	for b.Loop() {
		benchSink += viaErrorCheck(false)
	}
}

func BenchmarkTryFunctionDeferSuccess(b *testing.B) {
	for b.Loop() {
		benchSink += viaFunctionDefer(false)
	}
}

func BenchmarkTryFunctionDeferFailure(b *testing.B) {
	for b.Loop() {
		benchSink += viaFunctionDefer(true)
	}
}

func BenchmarkTryRecoverFailure(b *testing.B) {
	for b.Loop() {
		benchSink += viaRecover(true)
	}
}

func BenchmarkTryErrorCheckFailure(b *testing.B) {
	for b.Loop() {
		benchSink += viaErrorCheck(true)
	}
}
