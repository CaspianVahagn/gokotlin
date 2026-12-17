package rt

import (
	"fmt"
	"os"
	"os/exec"
	"strings"
	"testing"
)

// recovered runs f and returns the value it panicked with (nil when it did not panic).
func recovered(f func()) (r any) {
	defer func() { r = recover() }()
	f()
	return nil
}

func TestUncaughtText(t *testing.T) {
	msg := "boom"
	tests := []struct {
		name string
		r    any
		want string
	}{
		{"exception with message", NewIllegalStateException(&msg, nil), `Exception in thread "main" IllegalStateException: boom`},
		{"exception without message", NewNullPointerException(nil, nil), `Exception in thread "main" NullPointerException`},
		{"go string panic", "plain", `Exception in thread "main" RuntimeException: plain`},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			got := uncaughtText(tc.r)
			first, _, _ := strings.Cut(got, "\n")
			if first != tc.want {
				t.Fatalf("first line %q, want %q", first, tc.want)
			}
		})
	}
}

// TestUncaughtExits runs the test binary again so that os.Exit(2) of Uncaught can be observed.
func TestUncaughtExits(t *testing.T) {
	if os.Getenv("RT_UNCAUGHT_CHILD") == "1" {
		func() {
			defer Uncaught()
			m := "boom"
			panic(NewIllegalArgumentException(&m, nil))
		}()
		os.Exit(0) // not reached
	}
	cmd := exec.Command(os.Args[0], "-test.run=TestUncaughtExits")
	cmd.Env = append(os.Environ(), "RT_UNCAUGHT_CHILD=1")
	out, err := cmd.CombinedOutput()
	ee, ok := err.(*exec.ExitError)
	if !ok || ee.ExitCode() != 2 {
		t.Fatalf("exit = %v, want status 2\n%s", err, out)
	}
	if !strings.Contains(string(out), `Exception in thread "main" IllegalArgumentException: boom`) {
		t.Fatalf("output lacks the Kotlin form:\n%s", out)
	}
}

func TestUncaughtWithoutPanic(t *testing.T) {
	func() {
		defer Uncaught() // nothing was thrown: returns, no exit
	}()
}

// The panics of the runtime helpers are Kotlin exceptions that a catch clause (a recover and a type test) sees.
func TestRuntimePanicsAreExceptions(t *testing.T) {
	var none *int
	tests := []struct {
		name string
		f    func()
		is   func(any) bool
	}{
		{"NPE", func() { NPE() }, Is[NullPointerException]},
		{"Deref", func() { Deref(none) }, Is[NullPointerException]},
		{"As of null", func() { _ = As[int](nil, "kotlin.Int") }, Is[NullPointerException]},
		{"As mismatch", func() { _ = As[int]("s", "kotlin.Int") }, Is[ClassCastException]},
		{"As mismatch is a RuntimeException", func() { _ = As[int]("s", "kotlin.Int") }, Is[RuntimeException]},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			r := recovered(tc.f)
			if r == nil || !tc.is(ToThrowable(r)) {
				t.Fatalf("recovered %#v, not the expected exception", r)
			}
		})
	}
}

func TestRunDeferred(t *testing.T) {
	tests := []struct {
		name   string
		blocks int
		panics int // the block with this number (1-based, in order of registration) panics; 0 none
	}{
		{"none", 0, 0},
		{"three in reverse order", 3, 0},
		{"a panic does not stop the others", 3, 2},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			var ran []int
			var list []func()
			for i := 1; i <= tt.blocks; i++ {
				list = append(list, func() {
					ran = append(ran, i)
					if i == tt.panics {
						panic("boom")
					}
				})
			}
			func() {
				defer func() {
					if r := recover(); (r != nil) != (tt.panics != 0) {
						t.Fatalf("recovered %v, want a panic: %v", r, tt.panics != 0)
					}
				}()
				func() {
					defer RunDeferred(&list)
				}()
			}()
			want := make([]int, 0, tt.blocks)
			for i := tt.blocks; i >= 1; i-- {
				want = append(want, i)
			}
			if fmt.Sprint(ran) != fmt.Sprint(want) {
				t.Fatalf("ran %v, want %v", ran, want)
			}
		})
	}
}

// RunDeferred clears the slot of each block it pops (P-357): while a block runs, and after the list is run, the array of the list holds no closure, so
// what a block captured is not kept reachable by the list.
func TestRunDeferredClearsPoppedSlots(t *testing.T) {
	var list []func()
	backing := make([]func(), 3)
	list = backing[:0]
	var seen []bool
	for i := 0; i < 3; i++ {
		list = append(list, func() {
			// the block that runs has been popped: its slot is the one after the shrunk list
			seen = append(seen, backing[len(list)] == nil)
		})
	}
	copy(backing, list)
	RunDeferred(&list)
	for i, s := range backing {
		if s != nil {
			t.Fatalf("slot %d still holds its closure after RunDeferred", i)
		}
	}
	if len(seen) != 3 {
		t.Fatalf("ran %d blocks, want 3", len(seen))
	}
	for i, ok := range seen {
		if !ok {
			t.Fatalf("block %d saw its own slot still set", i)
		}
	}
}
