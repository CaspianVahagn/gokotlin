package rt

import (
	"context"
	"strconv"
	"strings"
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

// CheckedEmit is the body of a flow that may emit after its own `catch`, or a `finally`, has stopped an exception of emit (P-710): the emit that it gets remembers what the last one threw,
// and every later one throws Kotlin's IllegalStateException instead of handing over its element. The compiler writes it around such a body only, the defer costs about 10 ns
// for each element.
func CheckedEmit[T any](body func(context.Context, func(context.Context, T))) func(context.Context, func(context.Context, T)) {
	return func(ctx context.Context, emit func(context.Context, T)) {
		var thrown any
		body(ctx, func(ctx context.Context, v T) {
			done := false
			defer func() {
				if !done {
					if r := recover(); r != nil { // nil in a goroutine that ends (runtime.Goexit)
						if _, ok := r.(*flowAbort); !ok {
							r = ToThrowable(r) // here, where the stack still has the place of a Go panic
						}
						thrown = r
						panic(r)
					}
				}
			}()
			if thrown != nil {
				ThrowIfCancelled(ctx)
				panic(emittedAfter(ToThrowable(thrown), v))
			}
			emit(ctx, v)
			done = true
		})
	}
}

// emittedAfter is Kotlin's exception for the element v that a flow's body emits after an emit that threw t.
func emittedAfter(t Throwable, v any) Throwable {
	const text, more = "            ", "\n                "
	return NewIllegalStateException(Ptr(trimIndent(text+"Flow exception transparency is violated:"+
		more+"Previous 'emit' call has thrown exception "+ToString(t)+", but then emission attempt of value '"+ToString(v)+"' has been detected."+
		more+"Emissions from 'catch' blocks are prohibited in order to avoid unspecified behaviour, 'Flow.catch' operator can be used instead."+
		more+"For a more detailed explanation, please refer to Flow documentation.")), nil)
}

// trimIndent takes the common indentation from the lines of s. Kotlin does it after the texts of the exception and the element are in the message, so a line of them counts.
func trimIndent(s string) string {
	lines := strings.Split(s, "\n")
	common := len(s)
	for _, l := range lines {
		if rest := strings.TrimLeft(l, " \t"); rest != "" {
			common = min(common, len(l)-len(rest))
		}
	}
	for i, l := range lines {
		lines[i] = l[min(common, len(l)):]
	}
	return strings.Join(lines, "\n")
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
// Kotlin's IllegalStateException, which the same `catch` may swallow again; the element reaches no collector. It serves a body that has no CheckedEmit.
func (a *flowAbort) emitted(v any) Throwable { return emittedAfter(a.throwable(), v) }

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
