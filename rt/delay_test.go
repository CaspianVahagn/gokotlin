package rt

import (
	"context"
	"runtime"
	"sync/atomic"
	"testing"
	"time"
)

// margin is how long a test waits for something that must happen "at once"; the checks never rely on two delays closer than 100 ms being ordered.
const margin = 2 * time.Second

func TestDelayWaitsAndIsCancelled(t *testing.T) {
	t.Run("returns after the time", func(t *testing.T) {
		start := time.Now()
		Delay(context.Background(), 30)
		if d := time.Since(start); d < 25*time.Millisecond {
			t.Fatalf("Delay returned after %v", d)
		}
	})
	t.Run("zero and negative do not wait", func(t *testing.T) {
		start := time.Now()
		Delay(context.Background(), 0)
		Delay(context.Background(), -5)
		if time.Since(start) > margin {
			t.Fatal("Delay(0) waited")
		}
	})
	t.Run("a cancelled context throws at once", func(t *testing.T) {
		ctx, cancel := context.WithCancelCause(context.Background())
		cancel(NewCancellationException(str("stop"), nil))
		got := thrown(func() { Delay(ctx, 60_000) })
		if _, ok := got.(CancellationException); !ok || msg(got) != "stop" {
			t.Fatalf("threw %v", got)
		}
		got = thrown(func() { Delay(ctx, 0) })
		if _, ok := got.(CancellationException); !ok {
			t.Fatalf("Delay(0) of a cancelled context threw %v", got)
		}
	})
	t.Run("cancelled while waiting", func(t *testing.T) {
		started := make(chan struct{})
		var got atomic.Value
		RunBlockingUnit(func(ctx context.Context, s *Scope) {
			j := s.Launch(func(ctx context.Context, s *Scope) {
				defer func() { got.Store(ToThrowable(recover())) }()
				close(started)
				Delay(ctx, 60_000)
			})
			<-started
			begin := time.Now()
			j.CancelAndJoin(ctx)
			if d := time.Since(begin); d > margin {
				t.Errorf("cancelling a delay took %v", d)
			}
		})
		if _, ok := got.Load().(CancellationException); !ok {
			t.Fatalf("delay threw %v", got.Load())
		}
	})
}

func TestDelayStopsItsTimer(t *testing.T) {
	// a cancelled delay of an hour leaves no goroutine and no timer behind
	before := runtime.NumGoroutine()
	for i := 0; i < 100; i++ {
		ctx, cancel := context.WithCancel(context.Background())
		done := make(chan struct{})
		go func() {
			defer close(done)
			defer func() { _ = recover() }()
			Delay(ctx, 3_600_000)
		}()
		cancel()
		<-done
	}
	deadline := time.Now().Add(margin)
	for runtime.NumGoroutine() > before && time.Now().Before(deadline) {
		time.Sleep(5 * time.Millisecond)
	}
	if after := runtime.NumGoroutine(); after > before {
		t.Fatalf("goroutines before %d, after %d", before, after)
	}
}

func TestYieldAndEnsureActive(t *testing.T) {
	Yield(context.Background())
	EnsureActive(context.Background())
	ctx, cancel := context.WithCancel(context.Background())
	cancel()
	for name, f := range map[string]func(){
		"Yield":        func() { Yield(ctx) },
		"EnsureActive": func() { EnsureActive(ctx) },
		"Scope":        func() { (&Scope{ctx: ctx}).EnsureActive() },
	} {
		if _, ok := thrown(f).(CancellationException); !ok {
			t.Errorf("%s of a cancelled context did not throw a CancellationException", name)
		}
	}
	if IsActive(ctx) || !IsActive(context.Background()) || (&Scope{ctx: ctx}).IsActive() {
		t.Error("IsActive")
	}
}

func TestScopeIsActivePollingLoopStopsWhenCancelled(t *testing.T) {
	var iterations atomic.Int64
	started := make(chan struct{})
	RunBlockingUnit(func(ctx context.Context, s *Scope) {
		j := s.Launch(func(ctx context.Context, s *Scope) {
			close(started)
			for s.IsActive() {
				iterations.Add(1)
				runtime.Gosched()
			}
		})
		<-started
		j.CancelAndJoin(ctx)
	})
	if iterations.Load() == 0 {
		t.Fatal("the loop never ran")
	}
}

func TestTimeoutFires(t *testing.T) {
	got := thrown(func() {
		WithTimeout(context.Background(), 20, func(ctx context.Context, s *Scope) int {
			Delay(ctx, 60_000)
			return 1
		})
	})
	if _, ok := got.(TimeoutCancellationException); !ok {
		t.Fatalf("threw %v, want TimeoutCancellationException", got)
	}
	if msg(got) != "Timed out waiting for 20 ms" {
		t.Fatalf("message %q", msg(got))
	}
}

func TestTimeoutDoesNotFire(t *testing.T) {
	if got := WithTimeout(context.Background(), 60_000, func(ctx context.Context, s *Scope) int { return 5 }); got != 5 {
		t.Fatalf("got %d", got)
	}
	WithTimeoutUnit(context.Background(), 60_000, func(ctx context.Context, s *Scope) {})
	p := WithTimeoutPair(context.Background(), 60_000, func(ctx context.Context, s *Scope) string { return "ok" })
	if p.First != "ok" || !p.Second {
		t.Fatalf("pair %v", p)
	}
}

func TestTimeoutOrNull(t *testing.T) {
	p := WithTimeoutPair(context.Background(), 20, func(ctx context.Context, s *Scope) string {
		Delay(ctx, 60_000)
		return "late"
	})
	if p.Second || p.First != "" {
		t.Fatalf("pair %v, want zero and false", p)
	}
	u := WithTimeoutPairUnit(context.Background(), 20, func(ctx context.Context, s *Scope) { Delay(ctx, 60_000) })
	if u.Second {
		t.Fatal("unit pair reports success")
	}
	if got := thrown(func() {
		WithTimeoutPair(context.Background(), 20, func(ctx context.Context, s *Scope) int { panic(NewIllegalStateException(str("own"), nil)) })
	}); msg(got) != "own" {
		t.Fatalf("an exception of the block was swallowed: %v", got)
	}
}

func TestTimeoutZeroThrowsAtOnce(t *testing.T) {
	ran := false
	got := thrown(func() {
		WithTimeout(context.Background(), 0, func(ctx context.Context, s *Scope) int { ran = true; return 1 })
	})
	if _, ok := got.(TimeoutCancellationException); !ok || ran {
		t.Fatalf("threw %v, ran=%v", got, ran)
	}
}

func TestTimeoutInnerDoesNotCancelOuter(t *testing.T) {
	var outerActive, innerTimedOut bool
	got := thrown(func() {
		WithTimeout(context.Background(), 60_000, func(ctx context.Context, s *Scope) int {
			p := WithTimeoutPair(ctx, 20, func(ctx context.Context, s *Scope) int {
				Delay(ctx, 60_000)
				return 1
			})
			innerTimedOut = !p.Second
			outerActive = ctx.Err() == nil
			return 2
		})
	})
	if got != nil || !innerTimedOut || !outerActive {
		t.Fatalf("threw %v, inner timed out %v, outer active %v", got, innerTimedOut, outerActive)
	}
}

func TestTimeoutOuterWinsOverInner(t *testing.T) {
	// the outer deadline is the earlier one: the inner withTimeout passes the exception on and it is the outer one that the caller sees
	var inner TimeoutCancellationException
	got := thrown(func() {
		WithTimeout(context.Background(), 20, func(ctx context.Context, s *Scope) int {
			inner, _ = func() (e TimeoutCancellationException, v int) {
				defer func() { e, _ = ToThrowable(recover()).(TimeoutCancellationException) }()
				WithTimeout(ctx, 60_000, func(ctx context.Context, s *Scope) int { Delay(ctx, 60_000); return 1 })
				return nil, 0
			}()
			panic(inner)
		})
	})
	if _, ok := got.(TimeoutCancellationException); !ok || msg(got) != "Timed out waiting for 20 ms" {
		t.Fatalf("threw %v", got)
	}
}

func TestTimeoutCancelsChildren(t *testing.T) {
	var childSaw atomic.Bool
	got := thrown(func() {
		WithTimeout(context.Background(), 20, func(ctx context.Context, s *Scope) int {
			s.Launch(func(ctx context.Context, s *Scope) {
				defer func() { childSaw.Store(true) }()
				Delay(ctx, 60_000)
			})
			Delay(ctx, 60_000)
			return 0
		})
	})
	if _, ok := got.(TimeoutCancellationException); !ok || !childSaw.Load() {
		t.Fatalf("threw %v, child saw %v", got, childSaw.Load())
	}
}

func TestTimeoutOfTheCallerIsNotRewritten(t *testing.T) {
	// the caller's own cancellation passes through a withTimeout as the CancellationException it is
	parent, cancel := context.WithCancelCause(context.Background())
	cancel(NewCancellationException(str("outer"), nil))
	got := thrown(func() {
		WithTimeout(parent, 60_000, func(ctx context.Context, s *Scope) int { Delay(ctx, 60_000); return 0 })
	})
	if _, ok := got.(TimeoutCancellationException); ok || msg(got) != "outer" {
		t.Fatalf("threw %v", got)
	}
}

func TestTimeoutStopsItsTimer(t *testing.T) {
	before := runtime.NumGoroutine()
	for i := 0; i < 100; i++ {
		WithTimeout(context.Background(), 3_600_000, func(ctx context.Context, s *Scope) int { return i })
	}
	deadline := time.Now().Add(margin)
	for runtime.NumGoroutine() > before && time.Now().Before(deadline) {
		time.Sleep(5 * time.Millisecond)
	}
	if after := runtime.NumGoroutine(); after > before {
		t.Fatalf("goroutines before %d, after %d", before, after)
	}
}

func TestScopeWithContext(t *testing.T) {
	t.Run("dispatcher is ignored", func(t *testing.T) {
		for _, d := range []context.Context{DispatchersDefault, DispatchersIO, DispatchersUnconfined} {
			got := WithContext(context.Background(), d, func(ctx context.Context, s *Scope) int { return 3 })
			if got != 3 {
				t.Fatalf("%v: got %d", d, got)
			}
		}
		WithContextUnit(context.Background(), DispatchersIO, func(ctx context.Context, s *Scope) {})
	})
	t.Run("failure goes on", func(t *testing.T) {
		boom := NewRuntimeException(str("boom"), nil)
		got := thrown(func() {
			WithContext(context.Background(), DispatchersIO, func(ctx context.Context, s *Scope) int { panic(boom) })
		})
		if got != Throwable(boom) {
			t.Fatalf("threw %v", got)
		}
	})
	t.Run("NonCancellable suspends in a cancelled coroutine", func(t *testing.T) {
		parent, cancel := context.WithCancel(context.Background())
		cancel()
		if got := thrown(func() { Delay(parent, 1) }); got == nil {
			t.Fatal("a cancelled context did not throw")
		}
		ran := false
		WithContextUnit(parent, NonCancellable, func(ctx context.Context, s *Scope) {
			Delay(ctx, 1) // no panic: the cancellation of the caller does not reach it
			ran = ctx.Err() == nil
		})
		if !ran {
			t.Fatal("the block did not run to its end")
		}
	})
}
