package rt

import (
	"context"
	"strconv"
)

// Flow is `kotlinx.coroutines.flow.Flow<T>` (ADR-0029 section 9, P-33): a cold stream, the function that runs the flow's body with the collector's `emit`.
// Like ADR-0023's iter.Seq it is push style, but `emit` is a suspend function, so both get the context. Nothing runs before the function is called, and
// every call runs the body again (cold). A `FlowCollector<T>` is the `emit` function itself, `func(context.Context, T)`.
type Flow[T any] func(ctx context.Context, emit func(context.Context, T))

// NewFlow is `flow { block }`: the block's `this` is the collector's emit, which also checks that the collecting coroutine is still active, so that a flow
// that never suspends (`while (true) emit(i++)`) ends with the cancellation of the collector.
func NewFlow[T any](block func(ctx context.Context, emit func(context.Context, T))) Flow[T] {
	return func(ctx context.Context, emit func(context.Context, T)) {
		block(ctx, func(ctx context.Context, v T) {
			ThrowIfCancelled(ctx)
			emit(ctx, v)
		})
	}
}

// flowAbort is the panic value with which a collector stops its upstream (`take`, `first`; Kotlin's AbortFlowException). It is not a Throwable and each
// collection makes its own, so only the collector that raised it recovers it. The upstream's `finally` blocks run while it unwinds. A `catch` sees it as
// thrown, a CancellationException as on the JVM (P-702), made when the first `catch` asks for it. One that throws on what it caught (`use { emit(x) }`, whose
// catch keeps the exception for close) ends the collection as the token itself would (P-505).
type flowAbort struct{ thrown Throwable }

// abortFlowException is Kotlin's internal AbortFlowException.
type abortFlowException struct{ CancellationExceptionBase }

// Kind is the name of the Kotlin class.
func (*abortFlowException) Kind() string { return "AbortFlowException" }

// throwable is the exception that a `catch` sees for the stop, the same one in every `catch` it passes.
func (a *flowAbort) throwable() Throwable {
	if a.thrown == nil {
		e := &abortFlowException{}
		InitThrowable(&e.ThrowableBase, e, Ptr("Flow was aborted, no more elements needed"), nil)
		a.thrown = e
	}
	return a.thrown
}

// emitted is thrown for the element v that a flow's body emits after the stop: its `catch` swallowed the stop, or its `finally` emits (P-702). It is
// Kotlin's IllegalStateException, which the same `catch` may swallow again; the element reaches no collector.
func (a *flowAbort) emitted(v any) Throwable {
	return NewIllegalStateException(Ptr("Flow exception transparency is violated:\n    Previous 'emit' call has thrown exception "+ToString(a.throwable())+
		", but then emission attempt of value '"+ToString(v)+"' has been detected.\n    Emissions from 'catch' blocks are prohibited in order to avoid "+
		"unspecified behaviour, 'Flow.catch' operator can be used instead.\n    For a more detailed explanation, please refer to Flow documentation."), nil)
}

// recoverAbort is deferred by the collector that panics with token: it swallows that panic and passes on any other.
func recoverAbort(token *flowAbort) {
	if r := recover(); r != nil {
		if a, ok := r.(*flowAbort); ok && a == token {
			return
		}
		if t, ok := r.(Throwable); ok && token.thrown != nil && t == token.thrown {
			return
		}
		panic(r)
	}
}

// FlowTake is `take(count)`: the first count elements; the upstream is stopped (its `finally` blocks run) after the last one, which is not asked for more.
func FlowTake[T any](upstream Flow[T], count int) Flow[T] {
	if count <= 0 {
		panic(NewIllegalArgumentException(Ptr("Requested element count "+strconv.Itoa(count)+" should be positive"), nil))
	}
	return func(ctx context.Context, emit func(context.Context, T)) {
		token := &flowAbort{}
		taken := 0
		defer recoverAbort(token)
		upstream(ctx, func(ctx context.Context, v T) {
			if taken >= count {
				panic(token.emitted(v))
			}
			taken++
			emit(ctx, v)
			if taken >= count {
				panic(token)
			}
		})
	}
}

// FlowDrop is `drop(count)`: all values but the first count (each collection counts again, the flow is cold).
func FlowDrop[T any](upstream Flow[T], count int) Flow[T] {
	if count < 0 {
		panic(NewIllegalArgumentException(Ptr("Drop count should be non-negative, but had "+strconv.Itoa(count)), nil))
	}
	return func(ctx context.Context, emit func(context.Context, T)) {
		skipped := 0
		upstream(ctx, func(ctx context.Context, v T) {
			if skipped >= count {
				emit(ctx, v)
			} else {
				skipped++
			}
		})
	}
}

// FlowFirst is `first()`: the first element, the upstream stopped after it; an empty flow throws NoSuchElementException.
func FlowFirst[T any](ctx context.Context, f Flow[T]) T {
	var result T
	found := false
	token := &flowAbort{}
	func() {
		defer recoverAbort(token)
		f(ctx, func(ctx context.Context, v T) {
			if found {
				panic(token.emitted(v))
			}
			result, found = v, true
			panic(token)
		})
	}()
	if !found {
		panic(NewNoSuchElementException(Ptr("Expected at least one element"), nil))
	}
	return result
}

// FlowCollect is `collect()` without a collector: the flow runs for its effects.
func FlowCollect[T any](ctx context.Context, f Flow[T]) {
	f(ctx, func(context.Context, T) {})
}
