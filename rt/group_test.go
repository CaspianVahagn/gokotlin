package rt

import (
	"context"
	"errors"
	"runtime"
	"sync/atomic"
	"testing"
	"time"
)

func TestGroupWithoutFailure(t *testing.T) {
	g := NewGroup(context.Background())
	var n atomic.Int32
	for i := 0; i < 8; i++ {
		g.Go(func() { n.Add(1) })
	}
	g.Wait()
	if n.Load() != 8 {
		t.Fatalf("ran %d goroutines, want 8", n.Load())
	}
	if g.Context().Err() == nil {
		t.Fatal("the context of the group must be cancelled after Wait")
	}
}

func TestGroupFirstFailureCancelsSiblingsAndIsThrown(t *testing.T) {
	g := NewGroup(context.Background())
	started := make(chan struct{})
	var sibling error
	g.Go(func() {
		close(started)
		select {
		case <-g.Context().Done():
			sibling = g.Context().Err()
		case <-time.After(5 * time.Second):
		}
	})
	g.Go(func() {
		<-started
		m := "boom"
		panic(NewIllegalStateException(&m, nil))
	})
	r := groupWait(t, g.Wait)
	if !errors.Is(sibling, context.Canceled) {
		t.Fatalf("sibling saw %v, want context.Canceled", sibling)
	}
	ise, ok := r.(IllegalStateException)
	if !ok || *ise.Message() != "boom" {
		t.Fatalf("Wait threw %#v, want IllegalStateException(boom)", r)
	}
}

func TestGroupKindsOfFailure(t *testing.T) {
	cause := errors.New("go error")
	tests := []struct {
		name  string
		panic any
		check func(Throwable) bool
	}{
		{"go error", cause, func(th Throwable) bool { ge, ok := th.(GoError); return ok && errors.Is(ge, cause) }},
		{"runtime error", recoverValue(func() { var p *int; _ = *p }), func(th Throwable) bool { return th.Kind() == "NullPointerException" }},
		{"other value", 42, func(th Throwable) bool { return th.Kind() == "RuntimeException" }},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			g := NewGroup(context.Background())
			g.Go(func() { panic(tt.panic) })
			r := groupWait(t, g.Wait)
			th, ok := r.(Throwable)
			if !ok || !tt.check(th) {
				t.Fatalf("Wait threw %#v", r)
			}
		})
	}
}

func TestGroupFirstFailureWins(t *testing.T) {
	g := NewGroup(context.Background())
	first := make(chan struct{})
	g.Go(func() {
		m := "first"
		defer close(first)
		panic(NewRuntimeException(&m, nil))
	})
	g.Go(func() {
		<-first
		<-g.Context().Done()
		m := "second"
		panic(NewRuntimeException(&m, nil))
	})
	r := groupWait(t, g.Wait)
	if th, ok := r.(Throwable); !ok || *th.Message() != "first" {
		t.Fatalf("Wait threw %#v, want the first failure", r)
	}
}

func TestGroupParentCancellation(t *testing.T) {
	parent, cancel := context.WithCancel(context.Background())
	g := NewGroup(parent)
	done := make(chan error, 1)
	g.Go(func() { <-g.Context().Done(); done <- g.Context().Err() })
	cancel()
	g.Wait()
	if err := <-done; !errors.Is(err, context.Canceled) {
		t.Fatalf("goroutine saw %v", err)
	}
}

// groupWait runs f and returns the panic value (nil when f returns).
func groupWait(t *testing.T, f func()) (r any) {
	t.Helper()
	defer func() { r = recover() }()
	f()
	return nil
}

func recoverValue(f func()) (r any) {
	defer func() { r = recover() }()
	f()
	return nil
}

// A group whose block panics before Wait is released by its deferred Release (P-357): its context is cancelled, its goroutines have ended, and the panic
// of the block goes on.
func TestGroupReleaseAfterPanic(t *testing.T) {
	parent, stop := context.WithCancel(context.Background())
	defer stop()
	before := runtime.NumGoroutine()
	var ctx context.Context
	var sibling atomic.Bool
	r := recovered(func() {
		g := NewGroup(parent)
		defer g.Release()
		ctx = g.Context()
		g.Go(func() {
			<-g.Context().Done()
			sibling.Store(true)
		})
		panic("body failed")
	})
	if r != "body failed" {
		t.Fatalf("the panic of the block was %v, want the block's own", r)
	}
	if ctx.Err() == nil {
		t.Fatal("the context of the group must be cancelled by Release")
	}
	if !sibling.Load() {
		t.Fatal("Release must wait for the goroutines of the group")
	}
	if after := runtime.NumGoroutine(); after > before {
		t.Fatalf("goroutines %d after, %d before", after, before)
	}
}

// Release after Wait changes nothing: the failure was thrown by Wait, and Release does not throw it again.
func TestGroupReleaseAfterWait(t *testing.T) {
	g := NewGroup(context.Background())
	g.Go(func() {})
	g.Wait()
	g.Release()
	if g.Context().Err() == nil {
		t.Fatal("the context of the group is cancelled")
	}
}
