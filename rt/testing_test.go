package rt

import (
	"fmt"
	"strings"
	"testing"
)

// fakeT records what TestRecover reports.
type fakeT struct{ failed []string }

func (f *fakeT) Helper() {}

func (f *fakeT) Fatalf(format string, args ...any) {
	f.failed = append(f.failed, sprintf(format, args...))
}

func sprintf(format string, args ...any) string {
	return strings.TrimSpace(fmt.Sprintf(format, args...))
}

func runRecovering(t TB, body func()) {
	defer TestRecover(t)
	body()
}

func TestTestRecover(t *testing.T) {
	tests := []struct {
		name string
		body func()
		want string // "" = no failure
	}{
		{"no panic", func() {}, ""},
		{"assertion", func() { panic(NewAssertionError(str("expected:<1> but was:<2>"), nil)) }, "expected:<1> but was:<2>"},
		{"assertion without message", func() { panic(NewAssertionError(nil, nil)) }, "AssertionError"},
		{"other exception", func() { panic(NewIllegalStateException(str("boom"), nil)) }, "uncaught exception: IllegalStateException: boom"},
		{"go error", func() { panic("plain") }, "uncaught exception: RuntimeException: plain"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			f := &fakeT{}
			runRecovering(f, tt.body)
			switch {
			case tt.want == "" && len(f.failed) != 0:
				t.Fatalf("unexpected failure %q", f.failed)
			case tt.want != "" && (len(f.failed) != 1 || !strings.Contains(f.failed[0], tt.want)):
				t.Fatalf("failures = %q, want one containing %q", f.failed, tt.want)
			}
		})
	}
}

func TestAssertionErrorIsAnErrorNotAnException(t *testing.T) {
	var e Throwable = NewAssertionError(str("x"), nil)
	if _, ok := e.(Exception); ok {
		t.Error("AssertionError is an Exception")
	}
	if _, ok := e.(Error); !ok {
		t.Error("AssertionError is not an Error")
	}
	if got := e.Error(); got != "AssertionError: x" {
		t.Errorf("Error() = %q", got)
	}
}

// fakeRunner stands in for `*testing.T`: Run calls f with a fresh fake (as a subtest's goroutine would) and records it.
type fakeRunner struct {
	fakeT
	subs []*fakeRunner
	ran  []string
}

func (f *fakeRunner) Run(name string, g func(*fakeRunner)) bool {
	st := &fakeRunner{}
	f.subs = append(f.subs, st)
	f.ran = append(f.ran, name)
	g(st)
	return len(st.failed) == 0
}

func TestSubtest(t *testing.T) {
	tests := []struct {
		name   string
		body   func(*fakeRunner)
		want   string // "" = the subtest passes
		wantOK bool
	}{
		{"passes", func(*fakeRunner) {}, "", true},
		{"assertion", func(*fakeRunner) { panic(NewAssertionError(str("expected:<1> but was:<2>"), nil)) }, "expected:<1> but was:<2>", false},
		{"other exception", func(*fakeRunner) { panic(NewIllegalStateException(str("boom"), nil)) }, "uncaught exception: IllegalStateException: boom", false},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			parent := &fakeRunner{}
			if got := Subtest(parent, tt.name, tt.body); got != tt.wantOK {
				t.Fatalf("Subtest = %v, want %v", got, tt.wantOK)
			}
			if len(parent.failed) != 0 {
				t.Fatalf("the parent failed: %q", parent.failed)
			}
			if len(parent.ran) != 1 || parent.ran[0] != tt.name {
				t.Fatalf("ran %q, want [%q]", parent.ran, tt.name)
			}
			st := parent.subs[0]
			switch {
			case tt.want == "" && len(st.failed) != 0:
				t.Fatalf("unexpected failure %q", st.failed)
			case tt.want != "" && (len(st.failed) != 1 || !strings.Contains(st.failed[0], tt.want)):
				t.Fatalf("failures = %q, want one containing %q", st.failed, tt.want)
			}
		})
	}
}

// a panicking subtest does not stop the next one
func TestSubtestGoesOn(t *testing.T) {
	parent := &fakeRunner{}
	Subtest(parent, "bad", func(*fakeRunner) { panic(NewAssertionError(str("x"), nil)) })
	ok := Subtest(parent, "good", func(*fakeRunner) {})
	if !ok || len(parent.ran) != 2 {
		t.Fatalf("second subtest: ok=%v ran=%q", ok, parent.ran)
	}
}

// the real *testing.T satisfies the constraint
func TestSubtestRealT(t *testing.T) {
	if !Subtest(t, "real", func(st *testing.T) { st.Helper() }) {
		t.Fatal("subtest of the real *testing.T failed")
	}
}
