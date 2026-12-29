package rt

import (
	"context"
	"errors"
	"fmt"
	"os"
	"slices"
	"sync"
)

// Scope is the Go form of a `CoroutineScope` (ADR-0029, P-27, P-28): the node of the tree of coroutines that a suspend lambda with a scope receiver gets.
// A scope is made by RunBlocking, CoroutineScope, SupervisorScope and by every Launch / Async (the child's own scope: what its block's `this` is). It
// holds the context of the coroutine, the children that run in it (a WaitGroup: the scope ends only when they have), and the first failure.
//
// The rules (ADR-0029 section 3): the first failure of a scope, of its body or of a child, cancels the context (siblings unwind at their next suspension
// point) and is rethrown, the same object, by the function that made the scope; later failures are added to its suppressed exceptions. A
// CancellationException is never a failure (Q248). A supervisor scope does not fail or cancel because of a child's failure: the failure of a `launch` is
// printed as an uncaught exception and the others go on.
type Scope struct {
	ctx    context.Context
	cancel context.CancelCauseFunc
	// parent is the scope that launched this coroutine, nil for the scope of runBlocking, coroutineScope and supervisorScope (they rethrow, in the
	// goroutine of their caller, which records the failure there).
	parent *Scope
	// async is set for the scope of an `async`: its failure belongs to its Deferred, a supervisor does not print it.
	async      bool
	supervisor bool
	// children are the coroutines launched in the scope that have not ended.
	children sync.WaitGroup

	mu sync.Mutex
	// failure is the first failure of the scope; cancelled is the CancellationException that its body threw (used when there is no failure).
	failure   Throwable
	cancelled Throwable
}

// Context is the context of the scope's coroutine (the `ctx` that its suspend functions pass on).
func (s *Scope) Context() context.Context { return s.ctx }

// newScope makes the scope of a coroutine whose context is a child of parent.
func newScope(parent context.Context, owner *Scope, async, supervisor bool) *Scope {
	ctx, cancel := context.WithCancelCause(parent)
	return &Scope{ctx: ctx, cancel: cancel, parent: owner, async: async, supervisor: supervisor}
}

// suppressMu guards AddSuppressed: one exception is the failure of a child and of its parents at the same time, each under its own scope's lock.
var suppressMu sync.Mutex

// fail records t, a failure of the coroutine of s or of one of its children: the first one cancels the scope and, for a launched coroutine, tells the
// scope that launched it; a later one is suppressed by the first. A CancellationException is not a failure.
func (s *Scope) fail(t Throwable) {
	if isCancellation(t) {
		return
	}
	s.mu.Lock()
	first := s.failure == nil
	if first {
		s.failure = t
	} else if s.failure != t {
		suppressMu.Lock()
		if !slices.Contains(s.failure.Suppressed(), t) {
			s.failure.AddSuppressed(t)
		}
		suppressMu.Unlock()
	}
	s.mu.Unlock()
	if !first {
		return
	}
	s.cancel(t)
	if s.parent != nil {
		s.parent.childFailed(t, s.async)
	}
}

// childFailed is a failure of a child coroutine of s: it fails s, except in a supervisor scope, where a `launch` failure is reported and `async` keeps it for await.
func (s *Scope) childFailed(t Throwable, async bool) {
	if !s.supervisor {
		s.fail(t)
		return
	}
	if !async {
		s.unhandled(t)
	}
}

// unhandled reports a failure t of a child that nobody else gets: a supervisor scope prints it as an uncaught exception, any other scope has failed with it.
func (s *Scope) unhandled(t Throwable) {
	if s.supervisor && !isCancellation(t) {
		fmt.Fprintln(os.Stderr, uncaughtText(t))
	}
}

// bodyPanicked is the panic r of the body of the coroutine of s (or of the block of a scope function): an exception, or a Go panic converted like
// `catch` converts it. A CancellationException is remembered, but is no failure.
func (s *Scope) bodyPanicked(r any) {
	t := ToThrowable(r)
	if cancelledGoCall(t, s.ctx) {
		t = cancelledBy(s.ctx)
	}
	if isCancellation(t) {
		s.mu.Lock()
		if s.cancelled == nil {
			s.cancelled = t
		}
		s.mu.Unlock()
		return
	}
	s.fail(t)
}

// cancelledGoCall is true for the error of a Go call that was interrupted by the cancellation of ctx (P-34, ADR-0029 section 4): a GoError that is
// `context.Canceled` / `context.DeadlineExceeded`, or has the CancellationException that cancelled the scope as its cause (net/http reports the cause of
// the context, `Get "...": Timed out waiting for 300 ms`), while ctx is done. Such a coroutine is cancelled, not failed: its scope does not fail and
// `withTimeout` still throws its TimeoutCancellationException. A Go error of any other kind, or one of a coroutine that is not cancelled (an
// `http.Client.Timeout`), stays the failure that it is.
func cancelledGoCall(t Throwable, ctx context.Context) bool {
	g, ok := t.(GoError)
	if !ok || ctx.Err() == nil {
		return false
	}
	var c CancellationException
	return errors.Is(g, context.Canceled) || errors.Is(g, context.DeadlineExceeded) || errors.As(g, &c)
}

// failedWith is true when t is the failure of the scope.
func (s *Scope) failedWith(t Throwable) bool {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.failure == t
}

// outcome is how the scope ended: its failure, else the CancellationException of its body, else nil.
func (s *Scope) outcome() Throwable {
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.failure != nil {
		return s.failure
	}
	return s.cancelled
}

// runScope is the body of every scope function: it runs block in a new scope under parent, waits for the children and rethrows the failure.
func runScope[T any](parent context.Context, supervisor bool, block func(ctx context.Context, s *Scope) T) T {
	s := newScope(parent, nil, false, supervisor)
	var result T
	func() {
		defer func() {
			if r := recover(); r != nil {
				s.bodyPanicked(r)
			}
		}()
		result = block(s.ctx, s)
	}()
	s.children.Wait()
	s.cancel(nil)
	if t := s.outcome(); t != nil {
		panic(t)
	}
	return result
}

// RunBlocking is `runBlocking { block }` (P-27, P-28): it runs block on the calling goroutine in a new root scope, waits for the coroutines launched in
// it and returns its result. The context of the scope is cancelled when the block returns, however it ends. The first failure is thrown in the caller.
func RunBlocking[T any](block func(ctx context.Context, s *Scope) T) T {
	return runScope(context.Background(), false, block)
}

// RunBlockingUnit is RunBlocking for a block without a result (`runBlocking { println() }`: a Go function type with no result cannot be a `func() T`).
func RunBlockingUnit(block func(ctx context.Context, s *Scope)) {
	RunBlocking(func(ctx context.Context, s *Scope) struct{} {
		block(ctx, s)
		return struct{}{}
	})
}

// RunMain is the body of `suspend fun main()` (P-27): the program's root coroutine on the main goroutine. The generated `main` defers Uncaught, which
// reports the exception that the body lets through.
func RunMain(body func(ctx context.Context)) {
	RunBlockingUnit(func(ctx context.Context, _ *Scope) { body(ctx) })
}

// CoroutineScope is `coroutineScope { block }` (P-28): block runs in a new scope under ctx; the call returns when every coroutine launched in it
// has ended, with the block's result, or throws the first failure (the same object, in the calling goroutine).
func CoroutineScope[T any](ctx context.Context, block func(ctx context.Context, s *Scope) T) T {
	return runScope(ctx, false, block)
}

// CoroutineScopeUnit is CoroutineScope for a block without a result.
func CoroutineScopeUnit(ctx context.Context, block func(ctx context.Context, s *Scope)) {
	CoroutineScope(ctx, func(ctx context.Context, s *Scope) struct{} {
		block(ctx, s)
		return struct{}{}
	})
}

// SupervisorScope is `supervisorScope { block }` (P-28): like CoroutineScope, but the failure of a child does not cancel the scope or its other
// children. A failing `launch` is printed as an uncaught exception; a failing `async` is thrown by its `await`. The block's own exception is a failure.
func SupervisorScope[T any](ctx context.Context, block func(ctx context.Context, s *Scope) T) T {
	return runScope(ctx, true, block)
}

// SupervisorScopeUnit is SupervisorScope for a block without a result.
func SupervisorScopeUnit(ctx context.Context, block func(ctx context.Context, s *Scope)) {
	SupervisorScope(ctx, func(ctx context.Context, s *Scope) struct{} {
		block(ctx, s)
		return struct{}{}
	})
}
