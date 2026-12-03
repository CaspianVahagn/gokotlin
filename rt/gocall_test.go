package rt

import (
	"errors"
	"io"
	"os"
	"reflect"
	"strings"
	"testing"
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
	// a panic that is neither an exception nor a runtime error is not Kotlin's: it goes on
	r := catch(func() { _ = TryErr(func() { panic("not kotlin") }) })
	if r.panicked != "not kotlin" {
		t.Fatalf("a foreign panic was swallowed: %v", r.panicked)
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
