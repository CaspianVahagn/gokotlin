package errors_test

import (
	"errors"
	"strconv"
	"strings"
	"testing"

	"example.com/export_errors/gen/api"
	"example.com/export_errors/gen/core"
	"github.com/CaspianVahagn/gokotlin/rt"
)

// A @Throws function is `v, err := F(...)` in Go: the error is the Kotlin exception itself.
func TestThrowsWrapper(t *testing.T) {
	v, err := core.ParseUser("42")
	if v != 42 || err != nil {
		t.Fatalf("ParseUser(42) = %d, %v", v, err)
	}
	v, err = core.ParseUser("")
	if err == nil || v != 0 {
		t.Fatalf("ParseUser(\"\") = %d, %v", v, err)
	}
	if !strings.Contains(err.Error(), "empty input") {
		t.Errorf("message: %q", err.Error())
	}
	var pe *core.ParseError
	if !errors.As(err, &pe) || pe.Position != 0 || *pe.Message() != "empty input" {
		t.Fatalf("errors.As: %v", err)
	}
	// the stack is the one of the Kotlin throw (Core.kt line 11), not of the wrapper
	if stack := rt.StackTraceToString(err.(rt.Throwable)); !strings.Contains(stack, "Core.kt:11") {
		t.Errorf("stack head: %s", stack)
	}
}

// The cause chain stays: the Go error of the call that failed is reached by errors.Is.
func TestCauseChain(t *testing.T) {
	_, err := core.ParseUser("x")
	var pe *core.ParseError
	if !errors.As(err, &pe) || pe.Position != 1 {
		t.Fatalf("errors.As: %v", err)
	}
	if !errors.Is(err, strconv.ErrSyntax) {
		t.Errorf("errors.Is(err, strconv.ErrSyntax) is false for %v", err)
	}
}

// A function without a result returns just the error, and a success is a true nil (not a typed nil).
func TestUnitAndNil(t *testing.T) {
	var err error = core.Verify(1)
	if err != nil {
		t.Fatalf("Verify(1) = %v", err)
	}
	if err = core.Verify(0); err == nil || !strings.Contains(err.Error(), "not positive: 0") {
		t.Fatalf("Verify(0) = %v", err)
	}
	var ise rt.IllegalStateException
	if !errors.As(err, &ise) {
		t.Errorf("errors.As IllegalStateException: %v", err)
	}
}

func TestMethods(t *testing.T) {
	a := core.NewAccount(10)
	if left, err := a.Withdraw(4); left != 6 || err != nil {
		t.Fatalf("Withdraw(4) = %d, %v", left, err)
	}
	if _, err := a.Withdraw(7); err == nil || !strings.Contains(err.Error(), "insufficient funds") {
		t.Fatalf("Withdraw(7) = %v", err)
	}
	if err := a.Close(); err == nil || !strings.Contains(err.Error(), "balance left: 6") {
		t.Fatalf("Close = %v", err)
	}
	a.Balance = 0
	if err := a.Close(); err != nil {
		t.Fatalf("Close = %v", err)
	}
}

// A function without @Throws panics with its exception; rt.Try is what a consumer wraps around it.
func TestUnannotatedPanics(t *testing.T) {
	if got := core.Risky(3); got != 3 {
		t.Fatalf("Risky(3) = %d", got)
	}
	v, err := rt.Try(func() int { return core.Risky(-1) })
	if v != 0 || err == nil || !strings.Contains(err.Error(), "negative") {
		t.Fatalf("Try(Risky(-1)) = %d, %v", v, err)
	}
}

// Kotlin code of the package `api` calls the wrappers of `core` and throws the same exception again.
func TestAnotherKotlinPackage(t *testing.T) {
	if got := api.SafeSum("1", "2"); got != "3" {
		t.Errorf("SafeSum = %q", got)
	}
	if got := api.SafeSum("1", ""); got != "error at 0: empty input" {
		t.Errorf("SafeSum = %q", got)
	}
	if got := api.SafeSum("1", "z"); got != "error at 1: not a number: z" {
		t.Errorf("SafeSum = %q", got)
	}
	if got := api.Check(0); got != "failed: not positive: 0" {
		t.Errorf("Check = %q", got)
	}
	if got := api.Check(2); got != "ok" {
		t.Errorf("Check = %q", got)
	}
	if got := core.ParseBoth("20", "22"); got != 42 {
		t.Errorf("ParseBoth = %d", got)
	}
	if got, err := rt.Try(func() int { return api.Drain(core.NewAccount(5)) }); got != 0 || err != nil {
		t.Errorf("Drain = %d, %v", got, err)
	}
	// the exception that escapes `api` is the one of `core`: same type, same stack
	_, err := rt.Try(func() int { return api.SumOf("1", "") })
	var pe *core.ParseError
	if !errors.As(err, &pe) || pe.Position != 0 {
		t.Fatalf("SumOf error: %v", err)
	}
	if stack := rt.StackTraceToString(err.(rt.Throwable)); !strings.Contains(stack, "Core.kt:11") {
		t.Errorf("stack head: %s", stack)
	}
	_, err = rt.Try(func() int { return api.Overdraw(core.NewAccount(3)) })
	if err == nil || !strings.Contains(err.Error(), "insufficient funds") {
		t.Errorf("Overdraw = %v", err)
	}
}

// P-139: the wrapper of a generic function has the type parameters of the body, and so has the method of a generic class.
func TestGenericWrappers(t *testing.T) {
	v, err := core.FirstOf([]string{"a", "b"})
	if v != "a" || err != nil {
		t.Fatalf("FirstOf = %q, %v", v, err)
	}
	n, err := core.FirstOf[int](nil)
	var pe *core.ParseError
	if n != 0 || !errors.As(err, &pe) || pe.Position != 2 {
		t.Fatalf("FirstOf(nil) = %d, %v", n, err)
	}
	shelf := core.NewShelf([]int{10, 20})
	if got, err := shelf.At(1); got != 20 || err != nil {
		t.Fatalf("At(1) = %d, %v", got, err)
	}
	if _, err := shelf.At(5); err == nil || !strings.Contains(err.Error(), "no item 5") {
		t.Fatalf("At(5) = %v", err)
	}
	// Kotlin code of another package calls the generic wrappers (with their type arguments) and throws again
	if got := api.FirstName([]string{"x"}); got != "x" {
		t.Errorf("FirstName = %q", got)
	}
	if got := api.FirstName(nil); got != "error at 2: no first element" {
		t.Errorf("FirstName(nil) = %q", got)
	}
	if got := api.Shelved(shelf, 1); got != 30 {
		t.Errorf("Shelved = %d", got)
	}
	if _, err := rt.Try(func() int { return api.Shelved(shelf, 9) }); err == nil || !strings.Contains(err.Error(), "no item 9") {
		t.Errorf("Shelved(9) = %v", err)
	}
}

// P-363: a @Throws function with a Pair result is `(A, B, error)` for Go; a nullable one has its `ok` flag before the error, a method the same results.
func TestPairResults(t *testing.T) {
	a, b, err := core.ParseRange("3-8")
	if a != 3 || b != 8 || err != nil {
		t.Fatalf("ParseRange(3-8) = %d, %d, %v", a, b, err)
	}
	a, b, err = core.ParseRange("x")
	var pe *core.ParseError
	if a != 0 || b != 0 || !errors.As(err, &pe) || pe.Position != 3 {
		t.Fatalf("ParseRange(x) = %d, %d, %v", a, b, err)
	}
	// the exception of a nested @Throws body is the error as well
	if _, _, err = core.ParseRange("1-z"); !errors.As(err, &pe) || pe.Position != 1 {
		t.Fatalf("ParseRange(1-z) = %v", err)
	}
	k, v, ok, err := core.Lookup("42")
	if k != "42" || v != 42 || !ok || err != nil {
		t.Fatalf("Lookup(42) = %q, %d, %v, %v", k, v, ok, err)
	}
	if k, v, ok, err = core.Lookup(""); k != "" || v != 0 || ok || err != nil {
		t.Fatalf("Lookup(\"\") = %q, %d, %v, %v", k, v, ok, err)
	}
	if _, _, ok, err = core.Lookup("q"); ok || err == nil {
		t.Fatalf("Lookup(q) = %v, %v", ok, err)
	}
	g := core.NewGrid(4)
	if x, y, err := g.Cell(9); x != 1 || y != 2 || err != nil {
		t.Fatalf("Cell(9) = %d, %d, %v", x, y, err)
	}
	var ise rt.IllegalStateException
	if _, _, err := g.Cell(-1); !errors.As(err, &ise) {
		t.Fatalf("Cell(-1) = %v", err)
	}
	// Kotlin code of another package gets the values and throws the error again
	if got := api.Width("3-8"); got != 5 {
		t.Errorf("Width = %d", got)
	}
	if _, err := rt.Try(func() int { return api.Width("y") }); !errors.As(err, &pe) || pe.Position != 3 {
		t.Errorf("Width(y) = %v", err)
	}
	if got := api.CellOf(g, 6); got != "2,1" {
		t.Errorf("CellOf = %q", got)
	}
	if _, err := rt.Try(func() string { return api.CellOf(g, -2) }); !errors.As(err, &ise) {
		t.Errorf("CellOf(-2) = %v", err)
	}
}
