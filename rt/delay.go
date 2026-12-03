package rt

import (
	"context"
	"fmt"
	"runtime"
	"time"
)

// Cancellation is cooperative (ADR-0029 section 4): every blocking primitive of rt looks at `ctx.Done()` and panics with a CancellationException. Go cannot
// interrupt a CPU loop, which has to poll `isActive` (Scope.IsActive, IsActive) or call EnsureActive.

// Delay is `delay(timeMillis)`: it suspends the coroutine for ms milliseconds, or throws a CancellationException as soon as ctx is cancelled. The timer is
// stopped on every way out, so nothing is left behind. A delay of 0 or less only checks the cancellation.
func Delay(ctx context.Context, ms int64) {
	ThrowIfCancelled(ctx)
	if ms <= 0 {
		return
	}
	timer := time.NewTimer(time.Duration(ms) * time.Millisecond)
	defer timer.Stop()
	select {
	case <-timer.C:
	case <-ctx.Done():
		panic(cancelledBy(ctx))
	}
}

// Yield is `yield()`: a suspension point that lets the other goroutines run and throws when ctx is cancelled.
func Yield(ctx context.Context) {
	ThrowIfCancelled(ctx)
	runtime.Gosched()
}

// EnsureActive is `ensureActive()`: it throws the CancellationException of ctx when the coroutine is cancelled.
func EnsureActive(ctx context.Context) { ThrowIfCancelled(ctx) }

// IsActive is `isActive` of a coroutine context: false when it is cancelled.
func IsActive(ctx context.Context) bool { return ctx.Err() == nil }

// IsActive is `isActive` of a scope: false when its coroutine is cancelled (by `cancel()`, a failure, a timeout or its parent).
func (s *Scope) IsActive() bool { return s.ctx.Err() == nil }

// EnsureActive is `ensureActive()` of a scope.
func (s *Scope) EnsureActive() { ThrowIfCancelled(s.ctx) }

// timeoutMessage is the message of the TimeoutCancellationException of Kotlin.
func timeoutMessage(ms int64) *string {
	m := fmt.Sprintf("Timed out waiting for %d ms", ms)
	return &m
}

// runTimed runs block in a scope that is cancelled after ms milliseconds. It returns the result and a nil exception when the block ended, or the zero
// result and the TimeoutCancellationException when the deadline cancelled it. The exception is made here, in the frame of the `withTimeout` call, and is the
// cause of the cancellation: the suspension points of the block that the deadline interrupts throw that very object, so a nested `withTimeout` of an outer
// deadline passes it on and the outer one recognises it, while a timeout of the inner scope never cancels the outer one. Any other exception of the block goes on.
func runTimed[T any](parent context.Context, ms int64, block func(ctx context.Context, s *Scope) T) (T, TimeoutCancellationException) {
	timeout := NewTimeoutCancellationException(timeoutMessage(ms), nil)
	var zero T
	if ms <= 0 {
		return zero, timeout
	}
	tctx, cancel := context.WithCancelCause(parent)
	defer cancel(nil)
	timer := time.AfterFunc(time.Duration(ms)*time.Millisecond, func() { cancel(timeout) })
	defer timer.Stop()
	var result T
	var failure Throwable
	func() {
		defer func() {
			if r := recover(); r != nil {
				failure = ToThrowable(r)
			}
		}()
		result = runScope(tctx, false, block)
	}()
	if failure == nil {
		return result, nil
	}
	if _, ok := failure.(CancellationException); ok && context.Cause(tctx) == error(timeout) && parent.Err() == nil {
		return zero, timeout
	}
	panic(failure)
}

// WithTimeout is `withTimeout(timeMillis) { block }`: like CoroutineScope, but throws a TimeoutCancellationException when the block has not ended after ms
// milliseconds (its suspension points throw, it has to reach one: the cancellation is cooperative).
func WithTimeout[T any](ctx context.Context, ms int64, block func(ctx context.Context, s *Scope) T) T {
	result, timeout := runTimed(ctx, ms, block)
	if timeout != nil {
		panic(timeout)
	}
	return result
}

// WithTimeoutUnit is WithTimeout for a block without a result.
func WithTimeoutUnit(ctx context.Context, ms int64, block func(ctx context.Context, s *Scope)) {
	WithTimeout(ctx, ms, func(ctx context.Context, s *Scope) struct{} {
		block(ctx, s)
		return struct{}{}
	})
}

// WithTimeoutPair is the core of `withTimeoutOrNull`: the result and true, or the zero value and false when the deadline came first.
func WithTimeoutPair[T any](ctx context.Context, ms int64, block func(ctx context.Context, s *Scope) T) *Pair[T, bool] {
	result, timeout := runTimed(ctx, ms, block)
	return &Pair[T, bool]{First: result, Second: timeout == nil}
}

// WithTimeoutPairUnit is WithTimeoutPair for a block without a result.
func WithTimeoutPairUnit(ctx context.Context, ms int64, block func(ctx context.Context, s *Scope)) *Pair[struct{}, bool] {
	return WithTimeoutPair(ctx, ms, func(ctx context.Context, s *Scope) struct{} {
		block(ctx, s)
		return struct{}{}
	})
}

// The coroutine contexts of Kotlin that the dialect knows (ADR-0029 section 5): a `CoroutineContext` is the Go context.Context. A Dispatcher is a marker
// that `withContext` and `launch` ignore (every coroutine is a goroutine); NonCancellable is the one that changes the behaviour of `withContext`.
type markerContext struct {
	context.Context
	name string
}

func (m *markerContext) String() string { return m.name }

// The values of `Dispatchers.Default`, `Dispatchers.IO`, `Dispatchers.Unconfined` and `NonCancellable`.
var (
	DispatchersDefault    context.Context = &markerContext{context.Background(), "Dispatchers.Default"}
	DispatchersIO         context.Context = &markerContext{context.Background(), "Dispatchers.IO"}
	DispatchersUnconfined context.Context = &markerContext{context.Background(), "Dispatchers.Unconfined"}
	NonCancellable        context.Context = &markerContext{context.Background(), "NonCancellable"}
)

// WithContext is `withContext(context) { block }`: a scope like CoroutineScope. A dispatcher or any other context is ignored; NonCancellable runs the block
// with a context that the cancellation of the caller does not reach (cleanup in a `finally` of a cancelled coroutine can suspend again).
func WithContext[T any](ctx context.Context, with context.Context, block func(ctx context.Context, s *Scope) T) T {
	if with == NonCancellable {
		ctx = context.WithoutCancel(ctx)
	}
	return runScope(ctx, false, block)
}

// WithContextUnit is WithContext for a block without a result.
func WithContextUnit(ctx context.Context, with context.Context, block func(ctx context.Context, s *Scope)) {
	WithContext(ctx, with, func(ctx context.Context, s *Scope) struct{} {
		block(ctx, s)
		return struct{}{}
	})
}

// CurrentContext is `currentCoroutineContext()`: the context of the calling coroutine, the `ctx` of the suspend function that calls it.
func CurrentContext(ctx context.Context) context.Context { return ctx }
