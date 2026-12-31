package rt

import (
	"bufio"
	"context"
	"errors"
	"fmt"
	"io"
	"io/fs"
	"os"
	"reflect"
	"strings"
	"testing"
	"testing/fstest"
)

type recoverResult struct {
	panicked any
}

func catch(f func()) (r recoverResult) {
	defer func() { r.panicked = recover() }()
	f()
	return
}

func TestMustThrowsGoErrorThatKeepsTheOriginal(t *testing.T) {
	_, readErr := os.ReadFile("/nonexistent/file")
	r := catch(func() { Must(os.ReadFile("/nonexistent/file")) })
	g, ok := r.panicked.(GoError)
	if !ok {
		t.Fatalf("panic value %T, want GoError", r.panicked)
	}
	if !errors.Is(g, os.ErrNotExist) || !errors.Is(readErr, os.ErrNotExist) {
		t.Fatalf("errors.Is does not reach os.ErrNotExist through %v", g)
	}
	var pe *os.PathError
	if !errors.As(g, &pe) || pe.Op != "open" {
		t.Fatalf("errors.As does not reach *os.PathError: %v", g)
	}
}

func TestMustReturnsValues(t *testing.T) {
	two := func() (int, string, error) { return 1, "a", nil }
	three := func() (int, string, bool, error) { return 1, "a", true, nil }
	if got := Must(func() (int, error) { return 7, nil }()); got != 7 {
		t.Fatalf("Must = %d", got)
	}
	if p := Must2(two()); p.First != 1 || p.Second != "a" {
		t.Fatalf("Must2 = %v", p)
	}
	if q := Must3(three()); q.First != 1 || q.Second != "a" || !q.Third {
		t.Fatalf("Must3 = %v", q)
	}
	Check(nil)
	if r := catch(func() { Check(io.EOF) }); !errors.Is(r.panicked.(error), io.EOF) {
		t.Fatalf("Check(io.EOF) panicked with %v", r.panicked)
	}
	if r := catch(func() { Must2(1, 2, io.EOF) }); r.panicked == nil {
		t.Fatal("Must2 with an error did not panic")
	}
	if r := catch(func() { Must3(1, 2, 3, io.EOF) }); r.panicked == nil {
		t.Fatal("Must3 with an error did not panic")
	}
}

func TestAThrowableReturnedThroughGoIsThrownAgainAsItIs(t *testing.T) {
	m := "boom"
	ex := NewIllegalStateException(&m, nil)
	r := catch(func() { Check(ex) })
	if r.panicked != Throwable(ex) {
		t.Fatalf("panic value %v, want the same exception", r.panicked)
	}
}

func TestResultFormsDoNotPanic(t *testing.T) {
	if r := ResultErr(nil); r.IsFailure() {
		t.Fatal("ResultErr(nil) is a failure")
	}
	if r := ResultErr(io.EOF); !r.IsFailure() || !errors.Is(r.Exception(), io.EOF) {
		t.Fatalf("ResultErr(io.EOF) = %v", r)
	}
	if r := ResultOf(5, nil); r.IsFailure() || r.Value() != 5 {
		t.Fatalf("ResultOf = %v", r)
	}
	if r := ResultOf("x", io.EOF); !r.IsFailure() {
		t.Fatal("ResultOf with an error is a success")
	}
	if r := ResultOf2(1, 2, nil); r.IsFailure() || r.Value().Second != 2 {
		t.Fatalf("ResultOf2 = %v", r)
	}
	if r := ResultOf2(1, 2, io.EOF); !r.IsFailure() {
		t.Fatal("ResultOf2 with an error is a success")
	}
	if r := ResultOf3(1, 2, 3, nil); r.IsFailure() || r.Value().Third != 3 {
		t.Fatalf("ResultOf3 = %v", r)
	}
	if r := ResultOf3(1, 2, 3, io.EOF); !r.IsFailure() {
		t.Fatal("ResultOf3 with an error is a success")
	}
}

func TestResultOfBytesAndPtr(t *testing.T) {
	if r := ResultOfBytes([]byte{1, 255}, nil); r.IsFailure() || r.Value()[1] != -1 {
		t.Fatalf("ResultOfBytes = %v", r)
	}
	if r := ResultOfBytes(nil, io.EOF); !r.IsFailure() {
		t.Fatal("ResultOfBytes with an error is a success")
	}
	type point struct{ x int }
	if r := ResultOfPtr(point{3}, nil); r.IsFailure() || r.Value().x != 3 {
		t.Fatalf("ResultOfPtr = %v", r)
	}
	if r := ResultOfPtr(point{}, io.EOF); !r.IsFailure() {
		t.Fatal("ResultOfPtr with an error is a success")
	}
}

func TestErrorOfThrowable(t *testing.T) {
	m := "boom"
	kotlin := NewIllegalStateException(&m, nil)
	var nilException Exception
	tests := []struct {
		name string
		in   Throwable
		want error
		text string
	}{
		{"go error", WrapError(io.EOF), io.EOF, "EOF"},
		{"go error typed as exception", Exception(WrapError(io.ErrUnexpectedEOF)), io.ErrUnexpectedEOF, "unexpected EOF"},
		{"kotlin exception", kotlin, kotlin, "IllegalStateException: boom"},
		{"null", nil, nil, "<nil>"},
		{"nil exception interface", nilException, nil, "<nil>"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			got := ErrorOfThrowable(tt.in)
			if got != tt.want {
				t.Fatalf("ErrorOfThrowable = %#v, want %#v", got, tt.want)
			}
			if s := fmt.Sprintf("%v", got); s != tt.text {
				t.Fatalf("%%v = %q, want %q", s, tt.text)
			}
		})
	}
	if w := fmt.Errorf("read: %w", ErrorOfThrowable(WrapError(io.EOF))); errors.Unwrap(w) != io.EOF || w.Error() != "read: EOF" {
		t.Fatalf("%%w of ErrorOfThrowable = %v", w)
	}
}

func TestWrapErrorAndBytes(t *testing.T) {
	if WrapError(nil) != nil {
		t.Fatal("WrapError(nil) is not nil")
	}
	g := WrapError(io.EOF)
	if g.Err() != io.EOF || WrapError(g) != g {
		t.Fatalf("WrapError = %v", g)
	}
	if ErrorOf(nil) != nil || ErrorOf(g) != io.EOF {
		t.Fatalf("ErrorOf = %v", ErrorOf(g))
	}
	if !errors.Is(WrapError(os.ErrNotExist), os.ErrNotExist) || !errors.Is(ErrorOf(WrapError(io.EOF)), io.EOF) {
		t.Fatal("errors.Is does not see through the wrapper")
	}
	b := []byte{1, 200}
	i := Int8s(b)
	if len(i) != 2 || i[0] != 1 || i[1] != -56 {
		t.Fatalf("Int8s = %v", i)
	}
	if back := Bytes(i); string(back) != string(b) {
		t.Fatalf("Bytes = %v", back)
	}
	if Int8s(nil) != nil || Bytes(nil) != nil {
		t.Fatal("nil slices stay nil")
	}
	if got := DecodeToString(EncodeToByteArray("héllo")); got != "héllo" {
		t.Fatalf("round trip = %q", got)
	}
	if p := MakePair(1, "a"); p.First != 1 {
		t.Fatalf("MakePair = %v", p)
	}
	if q := MakeTriple(1, "a", true); !q.Third {
		t.Fatalf("MakeTriple = %v", q)
	}
}

func TestTryReturnsTheThrownExceptionAsTheError(t *testing.T) {
	m := "boom"
	ex := NewIllegalStateException(&m, nil)
	if err := TryErr(func() {}); err != nil {
		t.Fatalf("TryErr = %v", err)
	}
	if err := TryErr(func() { panic(ex) }); err != error(ex) {
		t.Fatalf("TryErr = %v, want the exception", err)
	}
	if v, err := Try(func() int { return 3 }); v != 3 || err != nil {
		t.Fatalf("Try = %d, %v", v, err)
	}
	if v, err := Try(func() int { panic(ex) }); v != 0 || err != error(ex) {
		t.Fatalf("Try = %d, %v", v, err)
	}
	if a, b, err := Try2(func() (int, string) { return 1, "x" }); a != 1 || b != "x" || err != nil {
		t.Fatalf("Try2 = %d, %q, %v", a, b, err)
	}
	if a, b, err := Try2(func() (int, string) { panic(ex) }); a != 0 || b != "" || err != error(ex) {
		t.Fatalf("Try2 = %d, %q, %v", a, b, err)
	}
	if a, b, c, err := Try3(func() (int, string, bool) { return 1, "x", true }); a != 1 || b != "x" || !c || err != nil {
		t.Fatalf("Try3 = %d, %q, %v, %v", a, b, c, err)
	}
	if _, _, _, err := Try3(func() (int, string, bool) { panic(ex) }); err != error(ex) {
		t.Fatalf("Try3 = %v", err)
	}
	if a, b, c, d, err := Try4(func() (int, string, bool, bool) { return 1, "x", true, true }); a != 1 || b != "x" || !c || !d || err != nil {
		t.Fatalf("Try4 = %d, %q, %v, %v, %v", a, b, c, d, err)
	}
	if a, _, _, d, err := Try4(func() (int, string, bool, bool) { panic(ex) }); a != 0 || d || err != error(ex) {
		t.Fatalf("Try4 = %d, %v, %v", a, d, err)
	}
	// a panic that is neither an exception nor a runtime error is not Kotlin's: it goes on
	r := catch(func() { _ = TryErr(func() { panic("not kotlin") }) })
	if r.panicked != "not kotlin" {
		t.Fatalf("a foreign panic was swallowed: %v", r.panicked)
	}
}

// P-287: a lambda that Go calls as a func with an `error` result defers Caught: what it returns stays, an exception it throws is the error,
// a runtime error the Kotlin exception of its kind, any other panic goes on.
func TestCaughtTurnsTheThrownExceptionIntoTheResult(t *testing.T) {
	m := "boom"
	ex := NewIllegalStateException(&m, nil)
	sentinel := errors.New("sentinel")
	var nilPtr *struct{ x int }
	lambda := func(body func() error) func() error {
		return func() (result error) {
			defer Caught(&result)
			return body()
		}
	}
	tests := []struct {
		name string
		body func() error
		want func(error) bool
	}{
		{"returns nil", func() error { return nil }, func(err error) bool { return err == nil }},
		{"returns the sentinel itself", func() error { return sentinel }, func(err error) bool { return err == sentinel }},
		{"throws", func() error { panic(ex) }, func(err error) bool { return err == error(ex) }},
		// P-342 (Q796): a thrown GoError is the Go error that it wraps, as in CaughtValue / TryImpl
		{"throws a GoError: its Go error", func() error { panic(NewGoError(fs.SkipDir)) }, func(err error) bool { return err == fs.SkipDir }},
		{"throws a GoError of a wrapped error: that error", func() error { panic(NewGoError(fmt.Errorf("x: %w", sentinel))) }, func(err error) bool {
			_, isGoError := err.(GoError)
			return !isGoError && errors.Is(err, sentinel) && err.Error() == "x: sentinel"
		}},
		{"nil dereference", func() error { _ = nilPtr.x; return nil }, func(err error) bool { _, ok := err.(NullPointerException); return ok }},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if err := lambda(tc.body)(); !tc.want(err) {
				t.Fatalf("result %T %v", err, err)
			}
		})
	}
	r := catch(func() { _ = lambda(func() error { panic("not kotlin") })() })
	if r.panicked != "not kotlin" {
		t.Fatalf("a foreign panic was swallowed: %v", r.panicked)
	}
}

// P-342: fs.WalkDir with a visitor that throws the GoError of fs.SkipDir (`throw skipDir!!`) skips the directory and ends without an error, as the Go
// visitor that returns fs.SkipDir does.
func TestCaughtSkipDirSkipsTheDirectory(t *testing.T) {
	fsys := fstest.MapFS{"a/x.txt": {}, "b/y.txt": {}, "c.txt": {}}
	var seen []string
	err := fs.WalkDir(fsys, ".", func(path string, d fs.DirEntry, err error) (result error) {
		defer Caught(&result)
		if d.IsDir() && path == "a" {
			panic(NewGoError(fs.SkipDir))
		}
		seen = append(seen, path)
		return nil
	})
	if err != nil || strings.Join(seen, " ") != ". b b/y.txt c.txt" {
		t.Fatalf("walked %q, error %v", seen, err)
	}
}

// P-314: a lambda with the results (T, error) returns the value with a nil error; a thrown GoError is the Go error it wraps, another exception itself.
func TestCaughtValueTurnsTheThrownExceptionIntoTheError(t *testing.T) {
	m := "boom"
	ex := NewIllegalStateException(&m, nil)
	sentinel := errors.New("sentinel")
	var nilPtr *struct{ x int }
	lambda := func(body func() int) func() (int, error) {
		return func() (_ int, err error) {
			defer CaughtValue(&err)
			return body(), nil
		}
	}
	tests := []struct {
		name  string
		body  func() int
		value int
		want  func(error) bool
	}{
		{"returns the value", func() int { return 7 }, 7, func(err error) bool { return err == nil }},
		{"throws a GoError: its Go error", func() int { panic(NewGoError(sentinel)) }, 0, func(err error) bool { return err == sentinel }},
		{"throws a Kotlin exception: itself", func() int { panic(ex) }, 0, func(err error) bool { return err == error(ex) }},
		{"nil dereference", func() int { return nilPtr.x }, 0, func(err error) bool { _, ok := err.(NullPointerException); return ok }},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if v, err := lambda(tc.body)(); v != tc.value || !tc.want(err) {
				t.Fatalf("results %v, %T %v", v, err, err)
			}
		})
	}
	r := catch(func() { _, _ = lambda(func() int { panic("not kotlin") })() })
	if r.panicked != "not kotlin" {
		t.Fatalf("a foreign panic was swallowed: %v", r.panicked)
	}
}

// P-329: the wrapper of a Kotlin member that implements a Go method returns a thrown GoError as the Go error that it wraps, so Go's sentinels stay comparable
// with == (io.EOF); a wrapped error stays itself (errors.Is sees through it), a Kotlin exception is itself, a runtime error the Kotlin exception of its kind.
func TestTryImplUnwrapsTheThrownGoError(t *testing.T) {
	m := "boom"
	ex := NewIllegalStateException(&m, nil)
	wrapped := fmt.Errorf("short read: %w", io.EOF)
	var nilPtr *struct{ x int }
	is := func(target error) func(error) bool { return func(err error) bool { return err == target } }
	tests := []struct {
		name  string
		panic func()
		want  func(error) bool
	}{
		{"returns", func() {}, func(err error) bool { return err == nil }},
		{"throws a GoError: its Go error", func() { panic(NewGoError(io.EOF)) }, is(io.EOF)},
		{"throws a GoError around a wrapped error: that error", func() { panic(NewGoError(wrapped)) }, func(err error) bool { return err == wrapped && errors.Is(err, io.EOF) }},
		{"throws the GoError of a read value: its Go error", func() { panic(WrapError(io.ErrUnexpectedEOF)) }, is(io.ErrUnexpectedEOF)},
		{"throws a Kotlin exception: itself", func() { panic(ex) }, is(error(ex))},
		{"nil dereference", func() { _ = nilPtr.x }, func(err error) bool { _, ok := err.(NullPointerException); return ok }},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if err := TryImplErr(tc.panic); !tc.want(err) {
				t.Fatalf("TryImplErr = %T %v", err, err)
			}
			if v, err := TryImpl(func() int { tc.panic(); return 7 }); !tc.want(err) || (err == nil) != (v == 7) {
				t.Fatalf("TryImpl = %d, %T %v", v, err, err)
			}
			if a, b, err := TryImpl2(func() (int, string) { tc.panic(); return 1, "x" }); !tc.want(err) || (err == nil) != (a == 1 && b == "x") {
				t.Fatalf("TryImpl2 = %d, %q, %T %v", a, b, err, err)
			}
			if a, b, c, err := TryImpl3(func() (int, string, bool) { tc.panic(); return 1, "x", true }); !tc.want(err) || (err == nil) != (a == 1 && b == "x" && c) {
				t.Fatalf("TryImpl3 = %d, %q, %v, %T %v", a, b, c, err, err)
			}
		})
	}
	r := catch(func() { _ = TryImplErr(func() { panic("not kotlin") }) })
	if r.panicked != "not kotlin" {
		t.Fatalf("a foreign panic was swallowed: %v", r.panicked)
	}
	// Try (the @Throws wrapper, ADR-0030 #5) keeps the GoError itself: a Kotlin caller of another package throws the same object again
	g := NewGoError(io.EOF)
	if _, err := Try(func() int { panic(g) }); err != error(g) {
		t.Fatalf("Try = %T %v, want the GoError itself", err, err)
	}
}

// eofReader is the shape of the Go method of a Kotlin io.Reader over a string (P-329): the member returns the count and throws the GoError of io.EOF at the end.
type eofReader struct {
	rest []byte
	max  int
}

func (r *eofReader) read(p []byte) int {
	if len(r.rest) == 0 {
		panic(WrapError(io.EOF))
	}
	n := copy(p[:min(len(p), r.max)], r.rest)
	r.rest = r.rest[n:]
	return n
}

func (r *eofReader) Read(p []byte) (int, error) { return TryImpl(func() int { return r.read(p) }) }

// io.ReadAll and bufio.Scanner stop at the io.EOF that the Kotlin reader throws, instead of failing with "EOF".
func TestTryImplEndsAGoReadLoop(t *testing.T) {
	text := "first line\nsecond line\nthird"
	all, err := io.ReadAll(&eofReader{rest: []byte(text), max: 4})
	if err != nil || string(all) != text {
		t.Fatalf("io.ReadAll = %q, %v", all, err)
	}
	sc := bufio.NewScanner(&eofReader{rest: []byte(text), max: 5})
	var lines []string
	for sc.Scan() {
		lines = append(lines, sc.Text())
	}
	if sc.Err() != nil || strings.Join(lines, "|") != "first line|second line|third" {
		t.Fatalf("bufio.Scanner = %q, %v", lines, sc.Err())
	}
}

// A Go runtime error inside a member that Go called is the Kotlin exception of its kind in the error, as in a `try` (Q166).
func TestTryConvertsRuntimeErrors(t *testing.T) {
	var nilPtr *struct{ x int }
	var xs []int
	i := 3
	zero := 0
	var iface any = "s"
	tests := []struct {
		name string
		run  func() error
		want string // the Kotlin class name of the exception
	}{
		{"nil dereference", func() error { return TryErr(func() { _ = nilPtr.x }) }, "NullPointerException"},
		{"index out of range", func() error { return TryErr(func() { _ = xs[i] }) }, "IndexOutOfBoundsException"},
		{"division by zero", func() error { return TryErr(func() { _ = 1 / zero }) }, "ArithmeticException"},
		{"failed assertion", func() error { return TryErr(func() { _ = iface.(int) }) }, "ClassCastException"},
		{"Try", func() error { _, err := Try(func() int { return xs[i] }); return err }, "IndexOutOfBoundsException"},
		{"Try2", func() error { _, _, err := Try2(func() (int, int) { return xs[i], 1 }); return err }, "IndexOutOfBoundsException"},
		{"Try3", func() error { _, _, _, err := Try3(func() (int, int, int) { return xs[i], 1, 2 }); return err }, "IndexOutOfBoundsException"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			err := tc.run()
			th, ok := err.(Throwable)
			if !ok {
				t.Fatalf("err = %T %v, want an exception", err, err)
			}
			if got := reflect.TypeOf(th).Elem().Name(); !strings.Contains(got, tc.want) {
				t.Fatalf("exception %s, want %s", got, tc.want)
			}
		})
	}
}

func TestBytesList(t *testing.T) {
	for _, tc := range []struct {
		name string
		in   [][]byte
	}{
		{"two", [][]byte{[]byte("ab"), []byte("c")}},
		{"empty", [][]byte{}},
		{"with an empty element", [][]byte{{}, []byte("x")}},
	} {
		t.Run(tc.name, func(t *testing.T) {
			back := BytesList(Int8sList(tc.in))
			if len(back) != len(tc.in) {
				t.Fatalf("got %d elements, want %d", len(back), len(tc.in))
			}
			for i := range back {
				if string(back[i]) != string(tc.in[i]) {
					t.Errorf("element %d: got %q, want %q", i, back[i], tc.in[i])
				}
			}
		})
	}
	if BytesList(nil) != nil || Int8sList(nil) != nil {
		t.Errorf("nil must stay nil")
	}
}

// goErrorAround is the expectation of a panic with a GoError that wraps err.
type goErrorAround struct{ err error }

// Rethrow throws the exception that a `@Throws` wrapper returned as the object it is (P-39); Check and Must are built on it.
func TestRethrowThrowsTheSameException(t *testing.T) {
	m := "boom"
	ex := NewIllegalStateException(&m, nil)
	tests := []struct {
		name string
		call func()
		same any // the value of the panic; nil: no panic
	}{
		{"nil error", func() { Rethrow(nil) }, nil},
		{"exception", func() { Rethrow(ex) }, ex},
		{"wrapped by Try", func() { _, err := Try(func() int { panic(ex) }); Rethrow(err) }, ex},
		{"Must", func() { Must(1, error(ex)) }, ex},
		{"Check", func() { Check(ex) }, ex},
		{"Go error", func() { Rethrow(io.EOF) }, goErrorAround{io.EOF}},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			r := catch(tt.call).panicked
			switch want := tt.same.(type) {
			case nil:
				if r != nil {
					t.Fatalf("panicked with %v", r)
				}
			case goErrorAround:
				g, ok := r.(GoError)
				if !ok || !errors.Is(g, want.err) {
					t.Fatalf("panic value %T %v, want a GoError around io.EOF", r, r)
				}
			default:
				if r != want {
					t.Fatalf("panic value %v, want the same exception %v", r, want)
				}
			}
		})
	}
}

// P-42: the `@Throws suspend` wrapper maps the CancellationException of a done ctx to ctx.Err(); everything else is the error as in Try.
func TestTryCtxMapsCancellation(t *testing.T) {
	live := context.Background()
	done, cancel := context.WithCancel(context.Background())
	cancel()
	timedOut, stop := context.WithTimeout(context.Background(), 0)
	defer stop()
	boom := NewIllegalStateException(Ptr("boom"), nil)
	cancelled := NewCancellationException(Ptr("cancelled"), nil)
	timeout := NewTimeoutCancellationException(Ptr("Timed out waiting for 20 ms"), nil)
	tests := []struct {
		name    string
		ctx     context.Context
		panics  Throwable
		wantErr func(error) bool
	}{
		{"success", live, nil, func(err error) bool { return err == nil }},
		{"cancelled ctx", done, cancelled, func(err error) bool { return err == context.Canceled }},
		{"deadline", timedOut, cancelled, func(err error) bool { return err == context.DeadlineExceeded }},
		// P-139 (Q416): the cancellation of the body itself is the context error for errors.Is and the exception for errors.Unwrap / errors.As
		{"own cancellation, live ctx", live, cancelled, func(err error) bool {
			return errors.Is(err, context.Canceled) && !errors.Is(err, context.DeadlineExceeded) && errors.Unwrap(err) == error(cancelled)
		}},
		{"own timeout, live ctx", live, timeout, func(err error) bool {
			var c CancellationException
			return errors.Is(err, context.DeadlineExceeded) && !errors.Is(err, context.Canceled) && errors.Unwrap(err) == error(timeout) && errors.As(err, &c)
		}},
		{"other exception, done ctx", done, boom, func(err error) bool { return err == error(boom) }},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			v, err := TryCtx(tc.ctx, func() int {
				if tc.panics != nil {
					panic(tc.panics)
				}
				return 7
			})
			if !tc.wantErr(err) || (err == nil && v != 7) || (err != nil && v != 0) {
				t.Errorf("TryCtx = %d, %v", v, err)
			}
			if err2 := TryCtxErr(tc.ctx, func() {
				if tc.panics != nil {
					panic(tc.panics)
				}
			}); !tc.wantErr(err2) {
				t.Errorf("TryCtxErr = %v", err2)
			}
		})
	}
}

// P-363: the `@Throws` wrapper of a function with the Go results of a Pair / Triple: MustValues* give the values back, an error is thrown as by Must; the
// suspend forms map a cancelled ctx as TryCtx / MustCtx do.
func TestThrowsValuesHelpers(t *testing.T) {
	m := "boom"
	ex := NewIllegalStateException(&m, nil)
	tests := []struct {
		name string
		run  func() []any
	}{
		{"MustValues2", func() []any { a, b := MustValues2(1, "a", nil); return []any{a, b} }},
		{"MustValues3", func() []any { a, b, c := MustValues3(1, "a", true, nil); return []any{a, b, c} }},
		{"MustValues4", func() []any { a, b, c, d := MustValues4(1, "a", 2.5, true, nil); return []any{a, b, c, d} }},
		{"MustCtxValues2", func() []any {
			a, b := MustCtxValues2(context.Background(), func() (int, string, error) { return 1, "a", nil })
			return []any{a, b}
		}},
		{"MustCtxValues3", func() []any {
			a, b, c := MustCtxValues3(context.Background(), func() (int, string, bool, error) { return 1, "a", true, nil })
			return []any{a, b, c}
		}},
		{"MustCtxValues4", func() []any {
			a, b, c, d := MustCtxValues4(context.Background(), func() (int, string, float64, bool, error) { return 1, "a", 2.5, true, nil })
			return []any{a, b, c, d}
		}},
	}
	want := []any{1, "a", true, true}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			got := tc.run()
			if got[0] != want[0] || got[1] != want[1] || got[len(got)-1] != want[len(got)-1] {
				t.Fatalf("%s = %v", tc.name, got)
			}
		})
	}
	// an error is thrown: the exception itself, a Go error as a GoError
	if _, err := Try(func() int { MustValues2(0, 0, error(ex)); return 1 }); err != error(ex) {
		t.Fatalf("MustValues2 threw %v", err)
	}
	if _, err := Try(func() int { MustValues3(0, 0, 0, io.EOF); return 1 }); !errors.Is(err, io.EOF) {
		t.Fatalf("MustValues3 threw %v", err)
	}
	if _, err := Try(func() int { MustValues4(0, 0, 0, 0, io.EOF); return 1 }); !errors.Is(err, io.EOF) {
		t.Fatalf("MustValues4 threw %v", err)
	}
	// Try4 (the wrapper of a nullable Triple with its `ok` flag): the values, or the zero values and the thrown exception
	if a, b, c, d, err := Try4(func() (int, string, int64, bool) { return 1, "a", 2, true }); a != 1 || b != "a" || c != 2 || !d || err != nil {
		t.Fatalf("Try4 = %d, %q, %d, %v, %v", a, b, c, d, err)
	}
	if a, b, c, d, err := Try4(func() (int, string, int64, bool) { panic(ex) }); a != 0 || b != "" || c != 0 || d || err != error(ex) {
		t.Fatalf("Try4 thrown = %d, %q, %d, %v, %v", a, b, c, d, err)
	}
	// TryCtx2..4: the values, or the zero values and the error; a cancelled ctx is ctx.Err()
	done, cancel := context.WithCancel(context.Background())
	cancel()
	cancelled := NewCancellationException(Ptr("cancelled"), nil)
	if a, b, err := TryCtx2(context.Background(), func() (int, string) { return 1, "a" }); a != 1 || b != "a" || err != nil {
		t.Fatalf("TryCtx2 = %d, %q, %v", a, b, err)
	}
	if a, b, err := TryCtx2(done, func() (int, string) { panic(cancelled) }); a != 0 || b != "" || err != context.Canceled {
		t.Fatalf("TryCtx2 cancelled = %d, %q, %v", a, b, err)
	}
	if _, _, c, err := TryCtx3(context.Background(), func() (int, string, bool) { return 1, "a", true }); !c || err != nil {
		t.Fatalf("TryCtx3 = %v, %v", c, err)
	}
	if _, _, _, err := TryCtx3(context.Background(), func() (int, string, bool) { panic(ex) }); err != error(ex) {
		t.Fatalf("TryCtx3 = %v", err)
	}
	if _, _, _, d, err := TryCtx4(context.Background(), func() (int, string, bool, bool) { return 1, "a", true, true }); !d || err != nil {
		t.Fatalf("TryCtx4 = %v, %v", d, err)
	}
	if _, _, _, d, err := TryCtx4(done, func() (int, string, bool, bool) { panic(cancelled) }); d || err != context.Canceled {
		t.Fatalf("TryCtx4 cancelled = %v, %v", d, err)
	}
	// MustCtxValues2: the cancellation of ctx is thrown as its CancellationException again
	_, err := Try(func() int {
		MustCtxValues2(done, func() (int, int, error) { return 0, 0, done.Err() })
		return 1
	})
	if _, ok := err.(CancellationException); !ok {
		t.Fatalf("MustCtxValues2 error: %T %v", err, err)
	}
}

func TestMustCtxThrowsCancellationAgain(t *testing.T) {
	done, cancel := context.WithCancel(context.Background())
	cancel()
	_, err := Try(func() int {
		return MustCtx(done, func() (int, error) { return 0, done.Err() })
	})
	if _, ok := err.(CancellationException); !ok {
		t.Fatalf("MustCtx error: %T %v", err, err)
	}
	// a context error of a live ctx is a plain GoError
	_, err = Try(func() int {
		return MustCtx(context.Background(), func() (int, error) { return 0, context.Canceled })
	})
	if _, ok := err.(GoError); !ok {
		t.Fatalf("MustCtx live: %T %v", err, err)
	}
	if got := MustCtx(done, func() (int, error) { return 3, nil }); got != 3 {
		t.Errorf("MustCtx = %d", got)
	}
	if err := TryErr(func() { CheckCtx(done, func() error { return context.Canceled }) }); err == nil {
		t.Error("CheckCtx did not throw")
	}
}

type point struct{ X, Y int }

func TestDerefAllPtrAll(t *testing.T) {
	var none []*point
	if DerefAll(none) != nil || PtrAll[point](nil) != nil {
		t.Fatal("a nil slice stays nil")
	}
	in := []*point{{1, 2}, {3, 4}}
	vals := DerefAll(in)
	if len(vals) != 2 || vals[0] != (point{1, 2}) || vals[1] != (point{3, 4}) {
		t.Fatalf("DerefAll = %v", vals)
	}
	in[0].X = 9 // a copy: the Go values do not change
	if vals[0].X != 1 {
		t.Fatal("DerefAll must copy")
	}
	ptrs := PtrAll([]point{{5, 6}, {7, 8}})
	if len(ptrs) != 2 || *ptrs[0] != (point{5, 6}) || *ptrs[1] != (point{7, 8}) || ptrs[0] == ptrs[1] {
		t.Fatalf("PtrAll = %v", ptrs)
	}
	defer func() {
		if recover() == nil {
			t.Fatal("a nil element is a NullPointerException")
		}
	}()
	DerefAll([]*point{nil})
}

type convEvent any
type convCmd func() convEvent

func TestConvertAll(t *testing.T) {
	fs := []func() convEvent{func() convEvent { return 1 }, nil}
	got := ConvertAll[convCmd](fs)
	if len(got) != 2 || got[0]() != 1 || got[1] != nil {
		t.Fatalf("ConvertAll = %v", got)
	}
	if ConvertAll[convCmd, func() convEvent](nil) != nil {
		t.Fatal("a nil slice must stay nil")
	}
}

func TestConvertValues(t *testing.T) {
	type named map[string]any
	tests := []struct {
		name string
		in   map[string]map[string]any
		want map[string]named
	}{
		{"values", map[string]map[string]any{"a": {"x": 1}}, map[string]named{"a": {"x": 1}}},
		{"nil", nil, nil},
	}
	for _, tc := range tests {
		got := ConvertValues[named](tc.in)
		if (got == nil) != (tc.want == nil) || len(got) != len(tc.want) {
			t.Fatalf("%s: got %v, want %v", tc.name, got, tc.want)
		}
		for k, v := range tc.want {
			if got[k]["x"] != v["x"] {
				t.Errorf("%s: %s = %v, want %v", tc.name, k, got[k], v)
			}
		}
	}
}

// P-139: a Kotlin caller of another Go package gets the exception of the body back, not a GoError.
func TestMustCtxRethrowsOwnCancellation(t *testing.T) {
	timeout := NewTimeoutCancellationException(Ptr("Timed out"), nil)
	_, err := TryCtx(context.Background(), func() int { panic(timeout) })
	got := thrown(func() { MustCtx(context.Background(), func() (int, error) { return 0, err }) })
	if got != Throwable(timeout) {
		t.Fatalf("MustCtx threw %v, want the TimeoutCancellationException itself", got)
	}
}

// P-341: EOFLater drops io.EOF only where the call returned data; everything else passes as it is.
func TestEOFLaterKeepsDataThatCameWithEOF(t *testing.T) {
	other := errors.New("disk gone")
	wrapped := fmt.Errorf("wrapped: %w", io.EOF)
	ints := []struct {
		name    string
		n       int
		err     error
		wantErr error
	}{
		{"data and EOF", 11, io.EOF, nil},
		{"nothing and EOF", 0, io.EOF, io.EOF},
		{"data and no error", 5, nil, nil},
		{"nothing and no error", 0, nil, nil},
		{"data and another error", 3, other, other},
		{"data and a wrapped EOF", 3, wrapped, wrapped},
		{"nothing and another error", 0, other, other},
	}
	for _, c := range ints {
		n, err := EOFLater(c.n, c.err)
		if n != c.n || err != c.wantErr {
			t.Errorf("int %s: (%d, %v), want (%d, %v)", c.name, n, err, c.n, c.wantErr)
		}
	}
	strs := []struct {
		s       string
		err     error
		wantErr error
	}{
		{"last line", io.EOF, nil},
		{"", io.EOF, io.EOF},
		{"line\n", nil, nil},
		{"partial", other, other},
	}
	for _, c := range strs {
		s, err := EOFLater(c.s, c.err)
		if s != c.s || err != c.wantErr {
			t.Errorf("string %q: (%q, %v), want (%q, %v)", c.s, s, err, c.s, c.wantErr)
		}
	}
	bs := []struct {
		b       []byte
		err     error
		wantErr error
	}{
		{[]byte("tail"), io.EOF, nil},
		{nil, io.EOF, io.EOF},
		{[]byte{}, io.EOF, io.EOF},
		{[]byte("partial"), other, other},
	}
	for _, c := range bs {
		b, err := EOFLater(c.b, c.err)
		if string(b) != string(c.b) || err != c.wantErr {
			t.Errorf("bytes %q: (%q, %v), want (%q, %v)", c.b, b, err, c.b, c.wantErr)
		}
	}
}

// eofWithData is a reader whose last Read hands over its bytes together with io.EOF (as gzip.Reader and iotest.DataErrReader do) and then returns (0, EOF).
type eofWithData struct{ data []byte }

func (r *eofWithData) Read(p []byte) (int, error) {
	if len(r.data) == 0 {
		return 0, io.EOF
	}
	n := copy(p, r.data)
	r.data = r.data[n:]
	if len(r.data) == 0 {
		return n, io.EOF
	}
	return n, nil
}

// A read loop in the shape the generated code has (`rt.Must(rt.EOFLater(r.Read(buf)))` until it throws) gets every byte: with Must alone it got none.
func TestEOFLaterEndsAKotlinReadLoopWithEveryByte(t *testing.T) {
	loop := func(read func(r io.Reader, buf []byte) int) (got string, end any) {
		r := &eofWithData{data: []byte("hello, world")}
		buf := make([]byte, 64)
		res := catch(func() {
			for {
				got += string(buf[:read(r, buf)])
			}
		})
		return got, res.panicked
	}
	got, end := loop(func(r io.Reader, buf []byte) int { return Must(EOFLater(r.Read(buf))) })
	if g, ok := end.(GoError); got != "hello, world" || !ok || g.Err() != io.EOF {
		t.Fatalf("with EOFLater: %q, ended by %v", got, end)
	}
	if got, _ := loop(func(r io.Reader, buf []byte) int { return Must(r.Read(buf)) }); got != "" {
		t.Fatalf("Must alone: %q (the test no longer shows the loss)", got)
	}
	br := bufio.NewReader(strings.NewReader("a\nb"))
	var lines []string
	res := catch(func() {
		for {
			lines = append(lines, Must(EOFLater(br.ReadString('\n'))))
		}
	})
	if strings.Join(lines, "|") != "a\n|b" || res.panicked == nil {
		t.Fatalf("ReadString loop: %q, ended by %v", lines, res.panicked)
	}
}

// TestGoNilsAreEmpty (P-346): a nil slice or map that a Go result hands over where Kotlin's type is non-null is the empty value: the success of
// ResultOfBytes / ResultOfSlice / ResultOfMap, a nil element of a `[][]byte` (Int8sList). The list of Int8sList itself stays nil for nil (P-340 reads).
func TestGoNilsAreEmpty(t *testing.T) {
	if r := ResultOfBytes(nil, nil); r.IsFailure() || r.Value() == nil || len(r.Value()) != 0 {
		t.Fatalf("ResultOfBytes(nil) = %v", r.Value())
	}
	if r := ResultOfSlice([]string(nil), nil); r.IsFailure() || r.Value() == nil {
		t.Fatalf("ResultOfSlice(nil) = %#v", r.Value())
	}
	if r := ResultOfSlice([]string{"a"}, nil); r.IsFailure() || len(r.Value()) != 1 {
		t.Fatalf("ResultOfSlice = %#v", r.Value())
	}
	if r := ResultOfSlice([]string(nil), io.EOF); !r.IsFailure() {
		t.Fatal("ResultOfSlice with an error is a success")
	}
	if r := ResultOfMap(map[string]int(nil), nil); r.IsFailure() || r.Value() == nil {
		t.Fatalf("ResultOfMap(nil) = %#v", r.Value())
	}
	if r := ResultOfMap(map[string]int(nil), io.EOF); !r.IsFailure() {
		t.Fatal("ResultOfMap with an error is a success")
	}
	xs := Int8sList([][]byte{nil, []byte("a"), {}})
	if xs[0] == nil || len(xs[0]) != 0 || len(xs[1]) != 1 || xs[2] == nil {
		t.Fatalf("Int8sList = %#v", xs)
	}
	if allocs := testing.AllocsPerRun(100, func() { _ = ResultOfSlice([]string(nil), nil) }); allocs > 1 {
		t.Fatalf("ResultOfSlice(nil): %v allocations, want the Result only", allocs)
	}
}

var sinkInt8s []int8

// TestEmptySliceEntryAllocs (P-346): the entry check of a parameter that Go may hand over as nil, `if p == nil { p = []int8{} }`, allocates nothing, also
// where the parameter escapes (Go's escape analysis reports `[]int8{} escapes to heap`, but an empty slice is Go's zero-size base, not a new object).
func TestEmptySliceEntryAllocs(t *testing.T) {
	entry := func(p []int8) {
		if p == nil {
			p = []int8{}
		}
		sinkInt8s = p
	}
	if allocs := testing.AllocsPerRun(100, func() { entry(nil) }); allocs != 0 {
		t.Fatalf("entry check: %v allocations", allocs)
	}
	if sinkInt8s == nil {
		t.Fatal("entry check left nil")
	}
}

// nicheNode is a Kotlin interface as Go sees it: the niche of a nullable pair result (P-349).
type nicheNode interface{ name() string }

type nicheLeaf struct{ n string }

func (l *nicheLeaf) name() string { return l.n }

// unhashable holds a slice: a Go interface value of it must not panic the niche test (an interface compared with nil does not compare the dynamic values).
type unhashable struct{ xs []int }

func (u unhashable) name() string { return "u" }

// TestMakePairResults pins the helpers that make the Kotlin value of a call whose nullable Pair / Triple result is Go results (P-349):
// null is the niche component nil, or ok false; a value is the pair of the results.
func TestMakePairResults(t *testing.T) {
	leaf := &nicheLeaf{"a"}
	var noNode nicheNode
	var noLeaf *nicheLeaf
	tests := []struct {
		name string
		got  any
		null bool
		text string
	}{
		{"ok true", MakePairOk(1, "x", true), false, "(1, x)"},
		{"ok false", MakePairOk(1, "x", false), true, ""},
		{"triple ok true", MakeTripleOk(1, "x", 2.5, true), false, "(1, x, 2.5)"},
		{"triple ok false", MakeTripleOk(0, "", 0.0, false), true, ""},
		{"niche 1 interface", MakePairNil1[nicheNode](leaf, 3), false, ""},
		{"niche 1 nil interface", MakePairNil1(noNode, 3), true, ""},
		{"niche 1 pointer", MakePairNil1(leaf, 3), false, ""},
		{"niche 1 nil pointer", MakePairNil1(noLeaf, 3), true, ""},
		{"niche 1 uncomparable dynamic type", MakePairNil1[nicheNode](unhashable{[]int{1}}, 3), false, ""},
		{"niche 2", MakePairNil2(3, leaf), false, ""},
		{"niche 2 nil", MakePairNil2(3, noLeaf), true, ""},
		{"triple niche 1 nil", MakeTripleNil1(noNode, 1, "s"), true, ""},
		{"triple niche 2", MakeTripleNil2(1, leaf, "s"), false, ""},
		{"triple niche 2 nil", MakeTripleNil2(1, noLeaf, "s"), true, ""},
		{"triple niche 3", MakeTripleNil3(1, "s", leaf), false, ""},
		{"triple niche 3 nil", MakeTripleNil3(1, "s", noNode), true, ""},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			if got := IsNil(tt.got); got != tt.null {
				t.Fatalf("null = %v, want %v (%v)", got, tt.null, tt.got)
			}
			if tt.text != "" && ToString(tt.got) != tt.text {
				t.Fatalf("text = %q, want %q", ToString(tt.got), tt.text)
			}
		})
	}
	if p := MakePairNil1(leaf, 3); p.First != leaf || p.Second != 3 {
		t.Fatalf("components = %v", p)
	}
}

// TestValidUTF8 (P-403): the JVM decoder's replacement of malformed UTF-8, one U+FFFD per maximal subpart of an ill-formed sequence.
func TestValidUTF8(t *testing.T) {
	const r = "\uFFFD"
	for _, tc := range []struct {
		name string
		in   []byte
		want string
	}{
		{"valid", []byte("héllo €𝄞"), "héllo €𝄞"},
		{"empty", []byte{}, ""},
		{"stray byte", []byte{0xFF, 'A'}, r + "A"},
		{"two bad bytes are two", []byte{0xFF, 0xFF}, r + r},
		{"run of continuation bytes", []byte{0x80, 0x80, 0x80}, r + r + r},
		{"truncated 3-byte then ascii", []byte{0xE2, 0x82, 'A'}, r + "A"},
		{"truncated 3-byte at the end", []byte{'A', 0xE2, 0x82}, "A" + r},
		{"truncated 4-byte", []byte{0xF0, 0x9F, 0x98, 'x'}, r + "x"},
		{"lead then lead", []byte{0xE2, 0xE2, 0x82, 0xAC}, r + "\u20AC"},
		{"overlong C0 80", []byte{0xC0, 0x80}, r + r},
		{"overlong E0 80 80", []byte{0xE0, 0x80, 0x80}, r + r + r},
		{"surrogate ED A0 80 is one on the JVM", []byte{0xED, 0xA0, 0x80}, r},
		{"surrogate prefix ED A0 A", []byte{0xED, 0xA0, 'A'}, r + "A"},
		{"above U+10FFFF F4 90 80 80", []byte{0xF4, 0x90, 0x80, 0x80}, r + r + r + r},
		{"F5", []byte{0xF5, 0x80}, r + r},
		{"mixed", []byte{0xFF, 'A', 0xC3, 0xA9, 0xC3}, r + "Aé" + r},
	} {
		if got := string(ValidUTF8(tc.in)); got != tc.want {
			t.Errorf("%s: ValidUTF8(% x) = %q, want %q", tc.name, tc.in, got, tc.want)
		}
	}
	if b := []byte("ok"); &ValidUTF8(b)[0] != &b[0] {
		t.Error("valid input is returned as it is, without a copy")
	}
	if got := DecodeToString([]int8{-1, 65}); got != r+"A" {
		t.Errorf("DecodeToString = %q", got)
	}
}

func TestPtrValuesDerefValues(t *testing.T) {
	if PtrValues[string, point](nil) != nil || DerefValues[string, point](nil) != nil {
		t.Fatal("a nil map stays nil")
	}
	ptrs := PtrValues(map[string]point{"a": {1, 2}, "b": {3, 4}})
	if len(ptrs) != 2 || *ptrs["a"] != (point{1, 2}) || *ptrs["b"] != (point{3, 4}) || ptrs["a"] == ptrs["b"] {
		t.Fatalf("PtrValues = %v", ptrs)
	}
	vals := DerefValues(ptrs)
	ptrs["a"].X = 9 // a copy: the Go values do not change
	if len(vals) != 2 || vals["a"] != (point{1, 2}) || vals["b"] != (point{3, 4}) {
		t.Fatalf("DerefValues = %v", vals)
	}
	defer func() {
		if recover() == nil {
			t.Fatal("a nil value is a NullPointerException")
		}
	}()
	DerefValues(map[string]*point{"x": nil})
}

func TestConvertEach(t *testing.T) {
	if ConvertEach(nil, ErrorOf) != nil {
		t.Fatal("nil stays nil")
	}
	errs := ConvertEach([]error{io.EOF, nil}, WrapError)
	if len(errs) != 2 || errs[0].Err() != io.EOF || errs[1] != nil {
		t.Fatalf("wrapped = %v", errs)
	}
	if back := ConvertEach(errs, ErrorOf); back[0] != io.EOF || back[1] != nil {
		t.Fatalf("back = %v", back)
	}
}

func TestConvertPtr(t *testing.T) {
	if ConvertPtr[uint, uint32](nil) != nil {
		t.Fatal("nil stays nil")
	}
	for _, v := range []uint32{0, 60, 4294967295} {
		p := ConvertPtr[uint](&v)
		if *p != uint(v) {
			t.Fatalf("widened %d = %d", v, *p)
		}
		*p = 7 // a copy
		if back := ConvertPtr[uint32](ConvertPtr[uint](&v)); *back != v || back == &v {
			t.Fatalf("round trip of %d = %d", v, *back)
		}
	}
	neg, wide := int32(-5), uint(1<<32+7)
	if *ConvertPtr[int](&neg) != -5 || *ConvertPtr[uint32](&wide) != 7 {
		t.Fatal("sign or truncation")
	}
}

func TestConvertNums(t *testing.T) {
	if ConvertNums[uint, uint32](nil) != nil || ConvertNums[uint32, uint](nil) != nil {
		t.Fatal("a nil slice stays nil")
	}
	in := []uint32{0, 1000, 4294967295}
	up := ConvertNums[uint](in)
	if len(up) != 3 || up[2] != 4294967295 {
		t.Fatalf("widened = %v", up)
	}
	up[0] = 5 // a copy
	if in[0] != 0 {
		t.Fatal("ConvertNums must copy")
	}
	down := ConvertNums[uint32]([]uint{1, 1 << 32, 1<<32 + 7})
	if len(down) != 3 || down[0] != 1 || down[1] != 0 || down[2] != 7 {
		t.Fatalf("narrowed = %v", down)
	}
	if got := ConvertNums[int]([]int32{-1, 2}); got[0] != -1 || got[1] != 2 {
		t.Fatalf("signed = %v", got)
	}
}

type sliceValue []string

// P-799: the element is evaluated before the slice is read, so an append of the element's own code is kept.
func TestAppend(t *testing.T) {
	var s sliceValue
	inner := func() string {
		Append(&s, "inner")
		return "outer"
	}
	Append(&s, inner())
	Append(&s, "last")
	if got := strings.Join(s, " "); got != "inner outer last" {
		t.Errorf("got %q", got)
	}
}

func TestErrorOfValue(t *testing.T) {
	val := errors.New("plain")
	wrapped := WrapError(val)
	kotlin := NewIllegalStateException(nil, nil)
	for _, c := range []struct {
		name string
		in   error
		want error
	}{
		{"nil", nil, nil},
		{"Go error", val, val},
		{"GoError", wrapped, val},
		{"Kotlin exception", kotlin, kotlin},
	} {
		if got := ErrorOfValue(c.in); got != c.want {
			t.Errorf("%s: ErrorOfValue = %v, want %v", c.name, got, c.want)
		}
	}
}
