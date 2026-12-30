package rt

import (
	"context"
	"runtime"
	"unsafe"
)

// ClosedReceiveChannelException is `kotlinx.coroutines.channels.ClosedReceiveChannelException` (ADR-0029, P-30): `receive()` on a closed, drained
// channel. As in Kotlin a NoSuchElementException.
type ClosedReceiveChannelException interface {
	NoSuchElementException
	isClosedReceiveChannelException()
}

// ClosedReceiveChannelExceptionBase is the struct of `ClosedReceiveChannelException`; a subclass embeds it.
type ClosedReceiveChannelExceptionBase struct{ NoSuchElementExceptionBase }

func (*ClosedReceiveChannelExceptionBase) isClosedReceiveChannelException() {}

// Kind is the name of the Kotlin class.
func (*ClosedReceiveChannelExceptionBase) Kind() string { return "ClosedReceiveChannelException" }

// NewClosedReceiveChannelException is `ClosedReceiveChannelException(message)`.
func NewClosedReceiveChannelException(message *string) ClosedReceiveChannelException {
	b := &ClosedReceiveChannelExceptionBase{}
	InitThrowable(&b.ThrowableBase, b, message, nil)
	return b
}

// ClosedSendChannelException is `kotlinx.coroutines.channels.ClosedSendChannelException` (ADR-0029, P-30): `send` to a closed channel. As in Kotlin an
// IllegalStateException.
type ClosedSendChannelException interface {
	IllegalStateException
	isClosedSendChannelException()
}

// ClosedSendChannelExceptionBase is the struct of `ClosedSendChannelException`; a subclass embeds it.
type ClosedSendChannelExceptionBase struct{ IllegalStateExceptionBase }

func (*ClosedSendChannelExceptionBase) isClosedSendChannelException() {}

// Kind is the name of the Kotlin class.
func (*ClosedSendChannelExceptionBase) Kind() string { return "ClosedSendChannelException" }

// NewClosedSendChannelException is `ClosedSendChannelException(message)`.
func NewClosedSendChannelException(message *string) ClosedSendChannelException {
	b := &ClosedSendChannelExceptionBase{}
	InitThrowable(&b.ThrowableBase, b, message, nil)
	return b
}

const channelClosed = "Channel was closed"

// closedSend is what the panic r of a send on the channel p (channelPointer) throws: for a closed channel the cause of `close(cause)` or a
// ClosedSendChannelException, in a cancelled coroutine its CancellationException, as in Kotlin. Any other panic goes on.
func closedSend(ctx context.Context, r any, p *byte) any {
	if e, ok := r.(runtime.Error); ok && e.Error() == "send on closed channel" {
		if ctx.Err() != nil {
			return cancelledBy(ctx)
		}
		return sendCause(p)
	}
	return r
}

// sendCause is the exception of a send on the closed channel p.
func sendCause(p *byte) Throwable {
	if cause := causeOf(p); cause != nil {
		return cause
	}
	return NewClosedSendChannelException(Ptr(channelClosed))
}

// The suspend operations try the channel before they wait for it and for the cancellation (P-823): as in Kotlin, one that need not wait completes in a
// cancelled coroutine too. A single select would find both cases ready and take one at random.

// Send is `ch.send(v)` of a `kotlinx.coroutines.channels.SendChannel` (ADR-0029 section 6, P-30): the Go send, or the CancellationException of ctx when
// it has to wait and the coroutine is cancelled (a blocked sender unwinds with its scope). A closed channel throws the cause of
// its close, or ClosedSendChannelException.
func Send[T any](ctx context.Context, ch chan<- T, v T) {
	p := channelPointer(ch)
	defer func() {
		if r := recover(); r != nil {
			panic(closedSend(ctx, r, p))
		}
	}()
	select {
	case ch <- v:
		return
	default:
	}
	select {
	case ch <- v:
	case <-ctx.Done():
		panic(cancelledBy(ctx))
	}
}

// Receive is `ch.receive()`: the next value, or the CancellationException of ctx when it has to wait and the coroutine is cancelled. A closed, drained
// channel throws the cause of its close, or ClosedReceiveChannelException.
func Receive[T any](ctx context.Context, ch <-chan T) T {
	var v T
	var ok bool
	select {
	case v, ok = <-ch:
	default:
		v, ok = awaitReceive(ctx, ch)
	}
	if !ok {
		panic(closedReceive(ctx, channelPointer(ch)))
	}
	return v
}

// awaitReceive waits for the next value of ch (false: closed and drained), or throws the CancellationException of ctx.
func awaitReceive[T any](ctx context.Context, ch <-chan T) (T, bool) {
	select {
	case v, ok := <-ch:
		return v, ok
	case <-ctx.Done():
		panic(cancelledBy(ctx))
	}
}

// closedReceive is the exception of a receive on the closed, drained channel p.
func closedReceive(ctx context.Context, p *byte) Throwable {
	if cause := receivedCause(ctx, p); cause != nil {
		return cause
	}
	return NewClosedReceiveChannelException(Ptr(channelClosed))
}

// channel result states
const (
	resultSuccess = iota
	resultFailed
	resultClosed
	resultClosedWith // a closedResult: closed, and the exception is known
)

// ChannelResult is `kotlinx.coroutines.channels.ChannelResult<T>` (P-30): what `receiveCatching`, `trySend` and `tryReceive` return, used through a pointer
// like Result. It is a success with a value, a failure (nothing to receive / no room to send yet) or closed (a failure too).
type ChannelResult[T any] struct {
	value T
	state int
}

// IsSuccess is `isSuccess`.
func (r *ChannelResult[T]) IsSuccess() bool { return r.state == resultSuccess }

// IsClosed is `isClosed`.
func (r *ChannelResult[T]) IsClosed() bool { return r.state >= resultClosed }

// IsFailure is `isFailure`: closed or nothing available.
func (r *ChannelResult[T]) IsFailure() bool { return r.state != resultSuccess }

// Value is the value of a success, the zero value of any other result.
func (r *ChannelResult[T]) Value() T { return r.value }

// closedResult is the memory of a ChannelResult in the state resultClosedWith. The cause is behind the result and not a field of it, so that a value that
// was received needs no room for it.
type closedResult[T any] struct {
	ChannelResult[T]
	cause Throwable
}

// newClosedResult is the result of a closed channel; cause is nil when it was closed without one.
func newClosedResult[T any](cause Throwable) *ChannelResult[T] {
	if cause == nil {
		return &ChannelResult[T]{state: resultClosed}
	}
	return &(&closedResult[T]{ChannelResult[T]{state: resultClosedWith}, cause}).ChannelResult
}

// ExceptionOrNull is `exceptionOrNull()`: what the channel was closed with, nil for a success, a failure that is no close and a close without a cause.
func (r *ChannelResult[T]) ExceptionOrNull() Throwable {
	if r.state != resultClosedWith {
		return nil
	}
	return (*closedResult[T])(unsafe.Pointer(r)).cause
}

// ThrowFailure throws the exception that `getOrThrow()` throws for a failed result.
func (r *ChannelResult[T]) ThrowFailure() {
	if cause := r.ExceptionOrNull(); cause != nil {
		panic(cause)
	}
	holder := "Failed"
	if r.state == resultClosed {
		holder = "Closed(null)"
	}
	panic(NewIllegalStateException(Ptr("Trying to call 'getOrThrow' on a failed channel result: "+holder), nil))
}

// String is Kotlin's `toString` (P-825): `Value(5)` of a success, `Value(Failed)` of a failure, `Closed(null)` or `Closed(` and the cause of a closed
// channel. The value is read as a component of a tuple is: a nil slice or map is null.
func (r *ChannelResult[T]) String() string {
	switch r.state {
	case resultSuccess:
		return "Value(" + ToString(component(r.value)) + ")"
	case resultFailed:
		return "Value(Failed)"
	case resultClosed:
		return "Closed(null)"
	}
	return "Closed(" + ThrowableText(r.ExceptionOrNull()) + ")"
}

// anyChannelResult is a ChannelResult of any type argument, as Equals reads the other side.
type anyChannelResult interface {
	content() (held any, state int, ok bool)
}

// content is what Kotlin's result holds: the value of a success (read as in String), the cause of a closed channel (null for none), nothing for a failure;
// state is one of the first three. It is not ok for the nil pointer, the null of a `ChannelResult<T>?`.
func (r *ChannelResult[T]) content() (held any, state int, ok bool) {
	switch {
	case r == nil:
		return nil, 0, false
	case r.state == resultSuccess:
		return component(r.value), resultSuccess, true
	case r.state == resultFailed:
		return nil, resultFailed, true
	}
	return r.ExceptionOrNull(), resultClosed, true
}

// Equals is Kotlin's `equals` (P-861): two successes with equal values, two failures, or two closed results with equal causes, whatever their type
// arguments are.
func (r *ChannelResult[T]) Equals(other any) bool {
	o, ok := unOpt(other).(anyChannelResult)
	if !ok {
		return false
	}
	b, stateB, ok := o.content()
	a, stateA, _ := r.content()
	return ok && stateA == stateB && Equals(a, b)
}

// failedHash is the hash of every failure: in Kotlin the identity hash of one object, so any number that a small value does not have.
const failedHash = 0x5f3a91c7

// HashCode is Kotlin's `hashCode`: that of the value or of the cause, in 32 bits, 0 for null, and failedHash for a failure.
func (r *ChannelResult[T]) HashCode() int {
	held, state, _ := r.content()
	if state == resultFailed {
		return failedHash
	}
	return HashInt(HashCode(held))
}

// ReceiveCatching is `ch.receiveCatching()`: like Receive, but a closed channel is a closed result, not an exception.
func ReceiveCatching[T any](ctx context.Context, ch <-chan T) *ChannelResult[T] {
	var v T
	var ok bool
	select {
	case v, ok = <-ch:
	default:
		v, ok = awaitReceive(ctx, ch)
	}
	if !ok {
		return newClosedResult[T](receivedCause(ctx, channelPointer(ch)))
	}
	return &ChannelResult[T]{value: v}
}

// TryReceive is `ch.tryReceive()`: a value if one is there, else a failure (a closed result for a closed, drained channel); never blocks.
func TryReceive[T any](ch <-chan T) *ChannelResult[T] {
	select {
	case v, ok := <-ch:
		if !ok {
			return newClosedResult[T](causeOf(channelPointer(ch)))
		}
		return &ChannelResult[T]{value: v}
	default:
		return &ChannelResult[T]{state: resultFailed}
	}
}

// TrySend is `ch.trySend(v)`: a success when the value was sent or buffered, a failure when it would block, a closed result for a closed channel.
func TrySend[T any](ch chan<- T, v T) (r *ChannelResult[struct{}]) {
	defer func() {
		if p := recover(); p != nil {
			if e, ok := p.(runtime.Error); ok && e.Error() == "send on closed channel" {
				r = newClosedResult[struct{}](sendCause(channelPointer(ch)))
				return
			}
			panic(p)
		}
	}()
	select {
	case ch <- v:
		return &ChannelResult[struct{}]{}
	default:
		return &ChannelResult[struct{}]{state: resultFailed}
	}
}

// CloseChannel is `ch.close()`: it closes the channel and returns true; false when it was closed already (the Go `close` would panic).
func CloseChannel[T any](ch chan<- T) (closed bool) {
	defer func() {
		if p := recover(); p != nil {
			if e, ok := p.(runtime.Error); ok && e.Error() == "close of closed channel" {
				closed = false
				return
			}
			panic(p)
		}
	}()
	close(ch)
	return true
}

// ChannelIterator is the iterator of `for (x in channel)` (P-30): `HasNext` waits for the next value, so that the loop is cancellable; a closed, drained
// channel ends it.
type ChannelIterator[T any] struct {
	ch    <-chan T
	value T
	ready bool
}

// NewChannelIterator is `channel.iterator()`.
func NewChannelIterator[T any](ch <-chan T) *ChannelIterator[T] { return &ChannelIterator[T]{ch: ch} }

// HasNext waits for a value: true when there is one, false when the channel is closed and drained; the cause when it was closed with one, and
// the CancellationException of ctx when it has to wait and the coroutine is cancelled.
func (it *ChannelIterator[T]) HasNext(ctx context.Context) bool {
	if it.ready {
		return true
	}
	var v T
	var ok bool
	select {
	case v, ok = <-it.ch:
	default:
		v, ok = awaitReceive(ctx, it.ch)
	}
	if !ok {
		if cause := receivedCause(ctx, channelPointer(it.ch)); cause != nil {
			panic(cause)
		}
		return false
	}
	it.value, it.ready = v, true
	return true
}

// Next is the value that HasNext has found.
func (it *ChannelIterator[T]) Next() T {
	if !it.ready {
		if cause := causeOf(channelPointer(it.ch)); cause != nil {
			panic(cause)
		}
		panic(NewClosedReceiveChannelException(Ptr(channelClosed)))
	}
	it.ready = false
	return it.value
}

// ProducerScope is the `this` of the block of `produce` (P-30): the scope of the producing coroutine and the channel that it sends to.
type ProducerScope[T any] struct {
	*Scope
	Ch chan T
}

// Send is `send(v)` in the block of produce.
func (p *ProducerScope[T]) Send(ctx context.Context, v T) { Send(ctx, p.Ch, v) }

// TrySend is `trySend(v)` in the block of produce.
func (p *ProducerScope[T]) TrySend(v T) *ChannelResult[struct{}] { return TrySend(p.Ch, v) }

// Close is `close()` in the block of produce.
func (p *ProducerScope[T]) Close() bool { return CloseChannel(p.Ch) }

// CloseWith is `close(cause)` in the block of produce.
func (p *ProducerScope[T]) CloseWith(cause Throwable) bool { return CloseChannelWith(p.Ch, cause) }

// scoper is what a coroutine builder can be called on: a scope, or the producer scope that embeds one.
type scoper interface{ scope() *Scope }

func (s *Scope) scope() *Scope { return s }

// Produce is `scope.produce(capacity) { block }` (P-30): block runs as a child coroutine of the scope and sends to the channel that is returned. The channel
// is closed when the producer has ended, its own children included (so a `launch` in the block may still send). A producer that has failed or was
// cancelled closes it with the exception (P-787), so a consumer in any scope gets the end. The failure has cancelled the scope by then (Scope.fail): a
// consumer that is cancelled with it sees the cancellation, not the close (receivedCause).
func Produce[T any](s scoper, capacity int, block func(ctx context.Context, p *ProducerScope[T])) <-chan T {
	ch := make(chan T, capacity)
	owner := s.scope()
	j := &job{}
	// like async: the failure has a receiver, so a supervisor scope does not report it
	j.start(owner, true)
	go func() {
		defer owner.children.Done()
		defer func() {
			// closed before by the block: nobody gets the failure from the channel
			scope, _ := context.Cause(owner.ctx).(Throwable)
			if !closeWith(ch, j.outcome, scope) && j.outcome != nil {
				owner.unhandled(j.outcome)
			}
		}()
		j.complete(func(c *Scope) { block(c.ctx, &ProducerScope[T]{Scope: c, Ch: ch}) })
	}()
	return ch
}
