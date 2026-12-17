package suspend_test

import (
	"context"
	"errors"
	"strings"
	"testing"
	"time"

	"example.com/export_suspend/gen/api"
	"example.com/export_suspend/gen/core"
	"github.com/CaspianVahagn/gokotlin/rt"
)

// A suspend function is F(ctx, ...): a Go caller passes its own context.
func TestFetch(t *testing.T) {
	v, err := core.Fetch(context.Background(), 21)
	if v != 42 || err != nil {
		t.Fatalf("Fetch(21) = %d, %v", v, err)
	}
	v, err = core.Fetch(context.Background(), -1)
	var fe *core.FetchError
	if v != 0 || !errors.As(err, &fe) || !strings.Contains(err.Error(), "negative: -1") {
		t.Fatalf("Fetch(-1) = %d, %v", v, err)
	}
	if err := core.Pause(context.Background(), 1); err != nil {
		t.Fatalf("Pause = %v", err)
	}
}

// Cancelling the context while the Kotlin function delays unwinds it at once, and the error is the one of the context.
func TestCancelMidCall(t *testing.T) {
	ctx, cancel := context.WithCancel(context.Background())
	go func() {
		time.Sleep(30 * time.Millisecond)
		cancel()
	}()
	start := time.Now()
	v, err := core.SlowFetch(ctx, 1)
	if v != 0 || !errors.Is(err, context.Canceled) {
		t.Fatalf("SlowFetch = %d, %v", v, err)
	}
	if err != ctx.Err() {
		t.Errorf("error is not ctx.Err(): %v", err)
	}
	if d := time.Since(start); d > 5*time.Second {
		t.Errorf("cancellation took %v", d)
	}
}

func TestDeadline(t *testing.T) {
	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Millisecond)
	defer cancel()
	err := core.Pause(ctx, 60_000)
	if !errors.Is(err, context.DeadlineExceeded) {
		t.Fatalf("Pause = %v", err)
	}
	// a context that is done before the call
	done, stop := context.WithCancel(context.Background())
	stop()
	if _, err := core.SlowFetch(done, 1); !errors.Is(err, context.Canceled) {
		t.Fatalf("SlowFetch(done ctx) = %v", err)
	}
}

// A CancellationException of the function's own (withTimeout) while ctx is live is not the cancellation of the caller: errors.Is sees the context error of its kind and the exception is the cause.
func TestOwnTimeout(t *testing.T) {
	v, err := core.TimedOut(context.Background())
	var c rt.CancellationException
	var timeout rt.TimeoutCancellationException
	// P-139 (Q416): the timeout is context.DeadlineExceeded for errors.Is and the exception is its cause
	if v != 0 || !errors.As(err, &c) || !errors.As(err, &timeout) || !errors.Is(err, context.DeadlineExceeded) || errors.Is(err, context.Canceled) {
		t.Fatalf("TimedOut = %d, %v", v, err)
	}
}

// Without @Throws the cancellation panics with the CancellationException, as any exception does.
func TestUnannotatedPanics(t *testing.T) {
	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Millisecond)
	defer cancel()
	_, err := rt.Try(func() int { return core.PlainFetch(ctx, 1) })
	var c rt.CancellationException
	if !errors.As(err, &c) {
		t.Fatalf("PlainFetch error: %v", err)
	}
}

func TestExtensionAndMethod(t *testing.T) {
	if got := core.String_shout(context.Background(), "hi"); got != "HI!" {
		t.Errorf("Shout = %q", got)
	}
	c := core.NewCounter(1)
	if v, err := c.Add(context.Background(), 4); v != 5 || err != nil {
		t.Errorf("Add = %d, %v", v, err)
	}
	ctx, cancel := context.WithCancel(context.Background())
	cancel()
	if _, err := c.Add(ctx, 1); !errors.Is(err, context.Canceled) || c.N != 5 {
		t.Errorf("Add(cancelled) = %v, n=%d", err, c.N)
	}
}

type key struct{}

// goSource is a Go implementation of the suspend interface method: Kotlin calls it with the context of its caller.
type goSource struct{ seen []any }

func (s *goSource) Fetch(ctx context.Context, n int) int {
	s.seen = append(s.seen, ctx.Value(key{}))
	if n < 0 {
		<-ctx.Done()
		panic(rt.NewCancellationException(nil, nil))
	}
	return n * 10
}

// IsSource_ is the marker of the Kotlin interface Source (P-354).
func (s *goSource) IsSource_() {}

func TestGoImplementsSuspendMethod(t *testing.T) {
	src := &goSource{}
	client := core.NewClient(src)
	ctx := context.WithValue(context.Background(), key{}, "mine")
	if got := client.Load(ctx, 4); got != 41 {
		t.Fatalf("Load = %d", got)
	}
	if v, err := client.LoadSafe(ctx, 5); v != 51 || err != nil {
		t.Fatalf("LoadSafe = %d, %v", v, err)
	}
	if len(src.seen) != 2 || src.seen[0] != "mine" || src.seen[1] != "mine" {
		t.Errorf("context seen by Go: %v", src.seen)
	}
	// the Go implementation observes the cancellation of the caller's context
	cctx, cancel := context.WithTimeout(ctx, 30*time.Millisecond)
	defer cancel()
	if _, err := client.LoadSafe(cctx, -1); !errors.Is(err, context.DeadlineExceeded) {
		t.Errorf("LoadSafe(cancelled) = %v", err)
	}
}

func TestFunctionValue(t *testing.T) {
	var ctxs int
	got := core.Twice(context.WithValue(context.Background(), key{}, 1), func(ctx context.Context, x int) int {
		if ctx.Value(key{}) == 1 {
			ctxs++
		}
		return x + 3
	}, 1)
	if got != 7 || ctxs != 2 {
		t.Errorf("Twice = %d, ctx seen %d times", got, ctxs)
	}
}

// Kotlin code of another package: the wrapper's error is thrown again; a cancelled ctx is a CancellationException there, a failure the exception itself.
func TestAnotherKotlinPackage(t *testing.T) {
	if got := api.Relay(context.Background(), 4); got != 9 {
		t.Errorf("Relay = %d", got)
	}
	_, err := rt.Try(func() int { return api.Relay(context.Background(), -1) })
	var fe *core.FetchError
	if !errors.As(err, &fe) {
		t.Errorf("Relay(-1) error: %v", err)
	}
	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Millisecond)
	defer cancel()
	_, err = rt.Try(func() string { return api.RelaySlow(ctx, 1) })
	var c rt.CancellationException
	if !errors.As(err, &c) {
		t.Errorf("RelaySlow error: %v", err)
	}
	if got := core.Total(context.Background(), 1, 2); got != 6 {
		t.Errorf("Total = %d", got)
	}
	if got := api.Bump(context.Background(), core.NewCounter(1)); got != 3 {
		t.Errorf("Bump = %d", got)
	}
}

// A CoroutineScope receiver is a *rt.Scope; rt.CoroutineScopeUnit gives Go one, and it returns when the coroutines launched in it have ended.
func TestScopeReceiver(t *testing.T) {
	var ticks []int
	rt.CoroutineScopeUnit(context.Background(), func(ctx context.Context, s *rt.Scope) {
		core.CoroutineScope_ticker(s, 3, func(i int) { ticks = append(ticks, i) })
	})
	if len(ticks) != 3 || ticks[0] != 1 || ticks[2] != 3 {
		t.Errorf("ticks = %v", ticks)
	}
}

// P-139 (Q416): a CancellationException of the body that is not a timeout is context.Canceled for errors.Is; the exception is the cause.
func TestOwnCancellation(t *testing.T) {
	v, err := core.SelfCancelled(context.Background())
	var c rt.CancellationException
	if v != 0 || !errors.Is(err, context.Canceled) || errors.Is(err, context.DeadlineExceeded) || !errors.As(err, &c) || !strings.Contains(err.Error(), "gave up") {
		t.Fatalf("SelfCancelled = %d, %v", v, err)
	}
}

// P-139: a generic @Throws suspend function: `Later[T](ctx, x)` with its type argument.
func TestGenericSuspend(t *testing.T) {
	if got, err := core.Later(context.Background(), "x"); got != "x" || err != nil {
		t.Fatalf("Later = %q, %v", got, err)
	}
	ctx, cancel := context.WithCancel(context.Background())
	cancel()
	if got, err := core.Later(ctx, 3); got != 0 || !errors.Is(err, context.Canceled) {
		t.Fatalf("Later(done ctx) = %d, %v", got, err)
	}
}
