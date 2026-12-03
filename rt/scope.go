package rt

import "context"

// Scope is the Go form of a `CoroutineScope` (ADR-0029, P-27): the node of the tree of coroutines that a suspend lambda with a scope receiver gets. For now
// only the root scope exists, made by RunBlocking: it holds the context of the coroutine. Children, failure handling and cancellation come with P-28 and P-29.
type Scope struct {
	ctx context.Context
}

// Context is the context of the scope's coroutine (the `ctx` that its suspend functions pass on).
func (s *Scope) Context() context.Context { return s.ctx }

// RunBlocking is `runBlocking { block }` (P-27): it runs block on the calling goroutine in a new root scope and returns its result. The context of the
// scope is cancelled when the block returns, however it ends. A panic of the block (an exception) goes on in the caller.
func RunBlocking[T any](block func(ctx context.Context, s *Scope) T) T {
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	return block(ctx, &Scope{ctx})
}

// RunBlockingUnit is RunBlocking for a block without a result (`runBlocking { println() }`: a Go function type with no result cannot be a `func() T`).
func RunBlockingUnit(block func(ctx context.Context, s *Scope)) {
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	block(ctx, &Scope{ctx})
}

// RunMain is the body of `suspend fun main()` (P-27): the program's root coroutine on the main goroutine. The generated `main` defers Uncaught, which
// reports the exception that the body lets through, so RunMain does not recover.
func RunMain(body func(ctx context.Context)) {
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	body(ctx)
}
