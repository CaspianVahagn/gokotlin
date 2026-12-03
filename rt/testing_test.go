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
