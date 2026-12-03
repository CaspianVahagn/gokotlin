package rt

import (
	"context"
	"errors"
	"runtime"
	"sync/atomic"
	"testing"
	"time"
)

func msg(t Throwable) string {
	if t == nil || t.Message() == nil {
		return ""
	}
	return *t.Message()
}

// thrown runs f and returns the exception it threw, nil when it returned.
func thrown(f func()) Throwable {
	r := panicValue(f)
	if r == nil {
		return nil
	}
	return ToThrowable(r)
}

// blockUntilCancelled is a child that cannot finish unless its scope is cancelled (a sibling failed); it throws the cancellation as `delay` would.
func blockUntilCancelled(ctx context.Context) {
	<-ctx.Done()
	panic(cancelledBy(ctx))
}

func TestScopeWaitsForChildren(t *testing.T) {
	var done atomic.Int32
	got := CoroutineScope(context.Background(), func(ctx context.Context, s *Scope) int {
		for i := 0; i < 5; i++ {
			s.Launch(func(ctx context.Context, s *Scope) {
				runtime.Gosched()
				done.Add(1)
			})
		}
		return 7
	})
	if got != 7 || done.Load() != 5 {
		t.Fatalf("result %d, %d children done; want 7 and 5", got, done.Load())
	}
}

func TestScopeFirstFailureIsRethrownAsTheSameObject(t *testing.T) {
	boom := NewRuntimeException(str("boom"), nil)
	tests := []struct {
		name  string
		scope func(f func(ctx context.Context, s *Scope))
	}{
		{"coroutineScope", func(f func(ctx context.Context, s *Scope)) { CoroutineScopeUnit(context.Background(), f) }},
		{"runBlocking", func(f func(ctx context.Context, s *Scope)) { RunBlockingUnit(f) }},
	}
	bodies := []struct {
		name string
		body func(ctx context.Context, s *Scope)
	}{
		{"failing child cancels the sibling", func(ctx context.Context, s *Scope) {
			s.Launch(func(ctx context.Context, s *Scope) { blockUntilCancelled(ctx) })
			s.Launch(func(ctx context.Context, s *Scope) { panic(boom) })
		}},
		{"failing async", func(ctx context.Context, s *Scope) {
			s.Launch(func(ctx context.Context, s *Scope) { blockUntilCancelled(ctx) })
			Async(s, func(ctx context.Context, s *Scope) int { panic(boom) })
		}},
		{"failing grandchild", func(ctx context.Context, s *Scope) {
			s.Launch(func(ctx context.Context, s *Scope) { blockUntilCancelled(ctx) })
			s.Launch(func(ctx context.Context, s *Scope) {
				s.Launch(func(ctx context.Context, s *Scope) { panic(boom) })
				blockUntilCancelled(ctx)
			})
		}},
		{"failing body cancels the children", func(ctx context.Context, s *Scope) {
			s.Launch(func(ctx context.Context, s *Scope) { blockUntilCancelled(ctx) })
			panic(boom)
		}},
	}
	for _, sc := range tests {
		for _, b := range bodies {
			t.Run(sc.name+"/"+b.name, func(t *testing.T) {
				got := thrown(func() { sc.scope(b.body) })
				if got != Throwable(boom) {
					t.Fatalf("threw %v, want the object that the child threw", got)
				}
			})
		}
	}
}

func TestScopeCancellationOfChildIsNoFailure(t *testing.T) {
	// the child that is cancelled by its sibling's failure throws a CancellationException; the scope throws the sibling's exception, not that one (Q248)
	boom := NewIllegalStateException(str("boom"), nil)
	got := thrown(func() {
		CoroutineScopeUnit(context.Background(), func(ctx context.Context, s *Scope) {
			started := make(chan struct{})
			s.Launch(func(ctx context.Context, s *Scope) {
				close(started)
				blockUntilCancelled(ctx)
			})
			<-started
			s.Launch(func(ctx context.Context, s *Scope) { panic(boom) })
		})
	})
	if got != Throwable(boom) {
		t.Fatalf("threw %v, want boom", got)
	}
	if len(boom.Suppressed()) != 0 {
		t.Fatalf("the cancelled sibling's CancellationException is suppressed: %v", boom.Suppressed())
	}
}

func TestScopeCancelledChildDoesNotCancelParent(t *testing.T) {
	var ranAfter atomic.Bool
	CoroutineScopeUnit(context.Background(), func(ctx context.Context, s *Scope) {
		j := s.Launch(func(ctx context.Context, s *Scope) { blockUntilCancelled(ctx) })
		j.CancelAndJoin(ctx)
		if !j.IsCancelled() || !j.IsCompleted() || j.IsActive() {
			t.Errorf("job state after cancelAndJoin: cancelled=%v completed=%v active=%v", j.IsCancelled(), j.IsCompleted(), j.IsActive())
		}
		if ctx.Err() != nil {
			t.Errorf("the parent scope was cancelled by a cancelled child: %v", ctx.Err())
		}
		s.Launch(func(ctx context.Context, s *Scope) { ranAfter.Store(true) })
	})
	if !ranAfter.Load() {
		t.Fatal("a launch after the cancelled child did not run")
	}
}

func TestScopeSuppressedFailures(t *testing.T) {
	first := NewRuntimeException(str("first"), nil)
	second := NewIllegalArgumentException(str("second"), nil)
	third := NewIllegalStateException(str("third"), nil)
	got := thrown(func() {
		CoroutineScopeUnit(context.Background(), func(ctx context.Context, s *Scope) {
			// the failures arrive in this order: each child waits for the previous one's cancellation to be seen
			s.Launch(func(ctx context.Context, s *Scope) { panic(first) })
			<-ctx.Done()
			s.Launch(func(ctx context.Context, s *Scope) {})
			// a failure of the scope's body after the first one is suppressed too, a repeated one is not added twice
			s.fail(second)
			s.fail(second)
			s.fail(first)
			panic(third)
		})
	})
	if got != Throwable(first) {
		t.Fatalf("threw %v, want first", got)
	}
	sup := first.Suppressed()
	if len(sup) != 2 || sup[0] != Throwable(second) || sup[1] != Throwable(third) {
		t.Fatalf("suppressed = %v, want [second third]", sup)
	}
}

func TestScopeGoPanicBecomesException(t *testing.T) {
	var nilMap map[string]int
	got := thrown(func() {
		CoroutineScopeUnit(context.Background(), func(ctx context.Context, s *Scope) {
			s.Launch(func(ctx context.Context, s *Scope) { nilMap["x"] = 1 })
		})
	})
	if got == nil {
		t.Fatal("a Go panic of a child was swallowed")
	}
	var th Throwable
	if !errors.As(got, &th) {
		t.Fatalf("threw %T, want a Throwable", got)
	}
}

func TestScopeCancelledBeforeStartDoesNotRun(t *testing.T) {
	var ran atomic.Bool
	RunBlockingUnit(func(ctx context.Context, s *Scope) {
		parent, cancel := context.WithCancel(ctx)
		cancel()
		// a coroutine launched into a scope that is cancelled already never starts, and ends cancelled
		late := &Scope{ctx: parent, cancel: func(error) {}}
		j := late.Launch(func(ctx context.Context, s *Scope) { ran.Store(true) })
		late.children.Wait()
		if ran.Load() || !j.IsCompleted() || !j.IsCancelled() {
			t.Errorf("ran=%v completed=%v cancelled=%v", ran.Load(), j.IsCompleted(), j.IsCancelled())
		}
	})
}

func TestScopeCancellationOfTheScopeIsRethrown(t *testing.T) {
	parent, cancel := context.WithCancelCause(context.Background())
	cancel(NewCancellationException(str("stop"), nil))
	got := thrown(func() {
		CoroutineScopeUnit(parent, func(ctx context.Context, s *Scope) { ThrowIfCancelled(ctx) })
	})
	if _, ok := got.(CancellationException); !ok || msg(got) != "stop" {
		t.Fatalf("threw %v, want CancellationException: stop", got)
	}
}

func TestSupervisorScopeKeepsSiblings(t *testing.T) {
	boom := NewRuntimeException(str("boom"), nil)
	var sibling atomic.Bool
	got := thrown(func() {
		SupervisorScopeUnit(context.Background(), func(ctx context.Context, s *Scope) {
			failed := s.Launch(func(ctx context.Context, s *Scope) { panic(boom) })
			failed.Join(ctx)
			if ctx.Err() != nil {
				t.Errorf("a failing child cancelled the supervisor scope: %v", ctx.Err())
			}
			s.Launch(func(ctx context.Context, s *Scope) { sibling.Store(true) }).Join(ctx)
		})
	})
	if got != nil || !sibling.Load() {
		t.Fatalf("supervisor threw %v, sibling ran %v", got, sibling.Load())
	}
}

func TestSupervisorScopeBodyFailureIsRethrown(t *testing.T) {
	boom := NewRuntimeException(str("boom"), nil)
	got := thrown(func() {
		SupervisorScopeUnit(context.Background(), func(ctx context.Context, s *Scope) {
			s.Launch(func(ctx context.Context, s *Scope) { blockUntilCancelled(ctx) })
			panic(boom)
		})
	})
	if got != Throwable(boom) {
		t.Fatalf("threw %v, want boom", got)
	}
}

func TestDeferredAwait(t *testing.T) {
	boom := NewRuntimeException(str("boom"), nil)
	t.Run("value", func(t *testing.T) {
		got := CoroutineScope(context.Background(), func(ctx context.Context, s *Scope) int {
			a := Async(s, func(ctx context.Context, s *Scope) int { return 20 })
			b := Async(s, func(ctx context.Context, s *Scope) int { return 22 })
			return a.Await(ctx) + b.Await(ctx)
		})
		if got != 42 {
			t.Fatalf("got %d", got)
		}
	})
	t.Run("unit", func(t *testing.T) {
		CoroutineScopeUnit(context.Background(), func(ctx context.Context, s *Scope) {
			AsyncUnit(s, func(ctx context.Context, s *Scope) {}).Await(ctx)
		})
	})
	t.Run("awaitAll in order", func(t *testing.T) {
		RunBlockingUnit(func(ctx context.Context, s *Scope) {
			ds := []*Deferred[int]{}
			for i := 0; i < 4; i++ {
				ds = append(ds, Async(s, func(ctx context.Context, s *Scope) int { return i * i }))
			}
			got := AwaitAll(ctx, ds...)
			if len(got) != 4 || got[0] != 0 || got[3] != 9 {
				t.Errorf("got %v", got)
			}
			if again := AwaitAllList(ctx, ds); again[2] != 4 {
				t.Errorf("got %v", again)
			}
		})
	})
	t.Run("failure at await in a supervisor", func(t *testing.T) {
		var caught Throwable
		SupervisorScopeUnit(context.Background(), func(ctx context.Context, s *Scope) {
			d := Async(s, func(ctx context.Context, s *Scope) int { panic(boom) })
			caught = thrown(func() { d.Await(ctx) })
			if again := thrown(func() { d.Await(ctx) }); again != Throwable(boom) {
				t.Errorf("a second await threw %v", again)
			}
		})
		if caught != Throwable(boom) {
			t.Fatalf("await threw %v, want boom", caught)
		}
	})
	t.Run("failure also fails the scope when awaited and caught", func(t *testing.T) {
		got := thrown(func() {
			CoroutineScopeUnit(context.Background(), func(ctx context.Context, s *Scope) {
				d := Async(s, func(ctx context.Context, s *Scope) int { panic(boom) })
				_ = thrown(func() { d.Await(ctx) })
			})
		})
		if got != Throwable(boom) {
			t.Fatalf("scope threw %v, want boom", got)
		}
	})
	t.Run("cancelled deferred throws CancellationException", func(t *testing.T) {
		RunBlockingUnit(func(ctx context.Context, s *Scope) {
			d := Async(s, func(ctx context.Context, s *Scope) int { blockUntilCancelled(ctx); return 0 })
			d.Cancel()
			got := thrown(func() { d.Await(ctx) })
			if _, ok := got.(CancellationException); !ok {
				t.Errorf("await of a cancelled Deferred threw %v", got)
			}
		})
	})
}

func TestJobStates(t *testing.T) {
	release := make(chan struct{})
	RunBlockingUnit(func(ctx context.Context, s *Scope) {
		j := s.Launch(func(ctx context.Context, s *Scope) { <-release })
		if !j.IsActive() || j.IsCompleted() || j.IsCancelled() {
			t.Errorf("running: active=%v completed=%v cancelled=%v", j.IsActive(), j.IsCompleted(), j.IsCancelled())
		}
		close(release)
		j.Join(ctx)
		if j.IsActive() || !j.IsCompleted() || j.IsCancelled() {
			t.Errorf("done: active=%v completed=%v cancelled=%v", j.IsActive(), j.IsCompleted(), j.IsCancelled())
		}
		JoinAll(ctx, j, Async(s, func(ctx context.Context, s *Scope) int { return 1 }))
		JoinAllList(ctx, []Job{j})
	})
}

func TestJobJoinIsCancellableByTheCaller(t *testing.T) {
	block := make(chan struct{})
	RunBlockingUnit(func(ctx context.Context, s *Scope) {
		j := s.Launch(func(ctx context.Context, s *Scope) { <-block })
		waiter, cancel := context.WithCancel(ctx)
		cancel()
		got := thrown(func() { j.Join(waiter) })
		if _, ok := got.(CancellationException); !ok {
			t.Errorf("join with a cancelled context threw %v", got)
		}
		close(block)
	})
}

func TestJobCancelPropagatesToChildren(t *testing.T) {
	var childSaw atomic.Bool
	started := make(chan struct{})
	RunBlockingUnit(func(ctx context.Context, s *Scope) {
		j := s.Launch(func(ctx context.Context, s *Scope) {
			s.Launch(func(ctx context.Context, s *Scope) {
				close(started)
				<-ctx.Done()
				childSaw.Store(true)
			})
		})
		<-started
		j.CancelAndJoin(ctx)
	})
	if !childSaw.Load() {
		t.Fatal("the grandchild did not see the cancellation")
	}
}

func TestScopeNoGoroutineLeak(t *testing.T) {
	before := runtime.NumGoroutine()
	for i := 0; i < 50; i++ {
		got := thrown(func() {
			CoroutineScopeUnit(context.Background(), func(ctx context.Context, s *Scope) {
				j := s.Launch(func(ctx context.Context, s *Scope) { blockUntilCancelled(ctx) })
				Async(s, func(ctx context.Context, s *Scope) int { return 1 })
				if i%2 == 1 {
					j.Cancel()
				} else {
					panic(NewRuntimeException(str("x"), nil))
				}
			})
		})
		if (got != nil) != (i%2 == 0) {
			t.Fatalf("iteration %d threw %v", i, got)
		}
	}
	deadline := time.Now().Add(2 * time.Second)
	for runtime.NumGoroutine() > before && time.Now().Before(deadline) {
		time.Sleep(5 * time.Millisecond)
	}
	if after := runtime.NumGoroutine(); after > before {
		t.Fatalf("goroutines before %d, after %d", before, after)
	}
}

func TestCancellationExceptionClass(t *testing.T) {
	var e Throwable = NewCancellationException(str("c"), nil)
	if _, ok := e.(IllegalStateException); !ok {
		t.Error("CancellationException is not an IllegalStateException")
	}
	if _, ok := e.(Exception); !ok {
		t.Error("CancellationException is not an Exception")
	}
	if _, ok := e.(TimeoutCancellationException); ok {
		t.Error("a plain CancellationException is a TimeoutCancellationException")
	}
	var timeout Throwable = NewTimeoutCancellationException(str("t"), nil)
	if _, ok := timeout.(CancellationException); !ok {
		t.Error("TimeoutCancellationException is not a CancellationException")
	}
	if e.Error() != "CancellationException: c" || timeout.Error() != "TimeoutCancellationException: t" {
		t.Errorf("texts %q, %q", e.Error(), timeout.Error())
	}
	if _, ok := Throwable(NewIllegalStateException(nil, nil)).(CancellationException); ok {
		t.Error("an IllegalStateException is a CancellationException")
	}
}

func TestDeferredAwaitOfTheCoroutineThatCancelledTheScope(t *testing.T) {
	// the awaiting body is cancelled by the failure of the very Deferred it awaits: await throws that failure, whichever the scheduler notices first
	boom := NewRuntimeException(str("boom"), nil)
	for i := 0; i < 200; i++ {
		var caught Throwable
		got := thrown(func() {
			CoroutineScopeUnit(context.Background(), func(ctx context.Context, s *Scope) {
				d := Async(s, func(ctx context.Context, s *Scope) int { panic(boom) })
				caught = thrown(func() { d.Await(ctx) })
			})
		})
		if caught != Throwable(boom) || got != Throwable(boom) {
			t.Fatalf("await threw %v, scope threw %v; want boom twice", caught, got)
		}
	}
}
