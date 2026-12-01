package rt

import (
	"testing"
)

// panicValue runs f and returns what it panicked with, nil when it did not panic.
func panicValue(f func()) (v any) {
	defer func() { v = recover() }()
	f()
	return nil
}

func TestAddSuppressed(t *testing.T) {
	first := NewRuntimeException(str("first"), nil)
	second := NewRuntimeException(str("second"), nil)
	tests := []struct {
		name string
		add  []Throwable
	}{
		{"none", nil},
		{"one", []Throwable{first}},
		{"in order", []Throwable{first, second}},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			primary := NewIllegalStateException(str("primary"), nil)
			for _, s := range tt.add {
				primary.AddSuppressed(s)
			}
			got := primary.Suppressed()
			if len(got) != len(tt.add) {
				t.Fatalf("Suppressed() has %d elements, want %d", len(got), len(tt.add))
			}
			for i := range got {
				if got[i] != tt.add[i] {
					t.Fatalf("Suppressed()[%d] is not the added exception", i)
				}
			}
		})
	}
}

func TestSuppressedIsACopy(t *testing.T) {
	e := NewRuntimeException(str("x"), nil)
	e.AddSuppressed(NewRuntimeException(str("a"), nil))
	e.Suppressed()[0] = NewRuntimeException(str("replaced"), nil)
	if got := e.Suppressed()[0].Error(); got != "RuntimeException: a" {
		t.Fatalf("the copy changed the recorded exception: %q", got)
	}
}

func TestAddSuppressedRejects(t *testing.T) {
	tests := []struct {
		name     string
		add      func(self Throwable)
		wantKind string
		wantText string
	}{
		{"null exception", func(self Throwable) { self.AddSuppressed(nil) }, "NullPointerException", "Cannot suppress a null exception."},
		{"self", func(self Throwable) { self.AddSuppressed(self) }, "IllegalArgumentException", "Self-suppression not permitted"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			// a user subclass: its self is the subclass object, so adding that object to itself is a self-suppression
			self := newAppEx("boom")
			v := panicValue(func() { tt.add(self) })
			e, ok := v.(Throwable)
			if !ok {
				t.Fatalf("panicked with %v, want a Throwable", v)
			}
			if e.Kind() != tt.wantKind || e.Message() == nil || *e.Message() != tt.wantText {
				t.Fatalf("got %s: %v, want %s: %s", e.Kind(), e.Message(), tt.wantKind, tt.wantText)
			}
			if len(self.Suppressed()) != 0 {
				t.Fatal("a rejected exception must not be recorded")
			}
		})
	}
}
