package rt

import "context"

// Job is `kotlinx.coroutines.Job` (ADR-0029, P-28): a launched coroutine. It is an interface so that a `*Deferred[T]` is a Job too, as in Kotlin
// (`joinAll(job, deferred)`, a `List<Job>` of both); `nil` is null.
type Job interface {
	// Join waits for the coroutine and its children to end; it does not throw the coroutine's failure (the scope does). It throws a CancellationException
	// when ctx, the context of the caller, is cancelled first.
	Join(ctx context.Context)
	// Cancel is `cancel()`: the coroutine and its children are cancelled with a CancellationException; they stop at their next suspension point.
	Cancel()
	// CancelAndJoin is `cancelAndJoin()`.
	CancelAndJoin(ctx context.Context)
	// IsActive is `isActive`: started, not completed and not cancelled.
	IsActive() bool
	// IsCompleted is `isCompleted`: the coroutine and its children have ended, however.
	IsCompleted() bool
	// IsCancelled is `isCancelled`: cancelled or failed (true while its children still unwind), false for a normal completion.
	IsCancelled() bool
	base() *job
}

// job is the state of a launched coroutine; Deferred embeds it.
type job struct {
	scope *Scope
	done  chan struct{}
	// outcome and cancelled are written before done is closed and read after it: no lock (the happens-before of the channel close).
	outcome   Throwable
	cancelled bool
}

func (j *job) base() *job { return j }

// start makes the job of a coroutine launched in s (it is counted as a child of s at once, before its goroutine exists, so a scope cannot end first).
func (j *job) start(s *Scope, async bool) {
	j.scope = newScope(s.ctx, s, async, false)
	j.done = make(chan struct{})
	s.children.Add(1)
}

// run is the goroutine of the coroutine: complete, then the launching scope is released.
func (j *job) run(body func(c *Scope)) {
	defer j.scope.parent.children.Done()
	j.complete(body)
}

// complete is the body of the coroutine (not started at all when its scope is cancelled already), then the wait for its children, then the completion. A
// failure was reported to the launching scope as it happened (Scope.fail).
func (j *job) complete(body func(c *Scope)) {
	c := j.scope
	if c.ctx.Err() == nil {
		func() {
			defer func() {
				if r := recover(); r != nil {
					c.bodyPanicked(r)
				}
			}()
			body(c)
		}()
	}
	c.children.Wait()
	j.outcome = c.outcome()
	if j.outcome == nil && c.ctx.Err() != nil {
		j.outcome = cancelledBy(c.ctx)
	}
	j.cancelled = j.outcome != nil
	c.cancel(nil)
	close(j.done)
}

// Launch is `launch { block }` (P-28): block runs on a new goroutine as a child of the scope, which does not end before it has. The Job is its handle.
func (s *Scope) Launch(block func(ctx context.Context, s *Scope)) Job {
	j := &job{}
	j.start(s, false)
	go j.run(func(c *Scope) { block(c.ctx, c) })
	return j
}

// wait blocks until the job is completed, or throws the CancellationException of ctx. When ctx is cancelled because this very coroutine failed (a sibling
// or the parent awaits the child whose failure cancelled the scope), the wait goes on: the coroutine is about to end and its exception is what the caller
// sees, not the cancellation that it caused (the same on every run, whichever of the two the scheduler reports first).
func (j *job) wait(ctx context.Context) {
	select {
	case <-j.done:
		return
	default:
	}
	select {
	case <-j.done:
	case <-ctx.Done():
		if f, ok := context.Cause(ctx).(Throwable); ok && j.scope.failedWith(f) {
			<-j.done
			return
		}
		panic(cancelledBy(ctx))
	}
}

func (j *job) Join(ctx context.Context) { j.wait(ctx) }

func (j *job) Cancel() { j.scope.cancel(NewCancellationException(Ptr("Job was cancelled"), nil)) }

func (j *job) CancelAndJoin(ctx context.Context) {
	j.Cancel()
	j.wait(ctx)
}

func (j *job) IsCompleted() bool {
	select {
	case <-j.done:
		return true
	default:
		return false
	}
}

func (j *job) IsActive() bool { return !j.IsCompleted() && j.scope.ctx.Err() == nil }

func (j *job) IsCancelled() bool {
	if j.IsCompleted() {
		return j.cancelled
	}
	return j.scope.ctx.Err() != nil
}

// JoinAll is `joinAll(jobs)`: Join of each, in order.
func JoinAll(ctx context.Context, jobs ...Job) {
	for _, j := range jobs {
		j.Join(ctx)
	}
}

// JoinAllList is `jobs.joinAll()` of a collection.
func JoinAllList(ctx context.Context, jobs []Job) { JoinAll(ctx, jobs...) }

// Deferred is `kotlinx.coroutines.Deferred<T>` (P-28): a Job with a result slot. The value is written before done is closed and read after it (no lock).
type Deferred[T any] struct {
	job
	value T
}

// Async is `async { block }` (P-28): like Launch, with a result that Await gives. Its failure also fails the scope that launched it, except in a supervisor.
func Async[T any](s scoper, block func(ctx context.Context, s *Scope) T) *Deferred[T] {
	d := &Deferred[T]{}
	d.start(s.scope(), true)
	go d.run(func(c *Scope) { d.value = block(c.ctx, c) })
	return d
}

// AsyncUnit is Async for a block without a result (`async { println() }`), a Deferred<Unit>.
func AsyncUnit(s scoper, block func(ctx context.Context, s *Scope)) *Deferred[struct{}] {
	return Async(s, func(ctx context.Context, s *Scope) struct{} {
		block(ctx, s)
		return struct{}{}
	})
}

// Await is `await()`: the result, or the exception that the coroutine failed with (the same object) or a CancellationException when it was cancelled;
// a CancellationException too when ctx, the caller's context, is cancelled while it waits.
func (d *Deferred[T]) Await(ctx context.Context) T {
	d.wait(ctx)
	if d.outcome != nil {
		panic(d.outcome)
	}
	return d.value
}

// AwaitAll is `awaitAll(deferreds)`: the results in order; the first failure is thrown.
func AwaitAll[T any](ctx context.Context, deferreds ...*Deferred[T]) []T {
	out := make([]T, len(deferreds))
	for i, d := range deferreds {
		out[i] = d.Await(ctx)
	}
	return out
}

// AwaitAllList is `deferreds.awaitAll()` of a collection.
func AwaitAllList[T any](ctx context.Context, deferreds []*Deferred[T]) []T {
	return AwaitAll(ctx, deferreds...)
}
