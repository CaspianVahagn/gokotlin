package rt

import (
	"context"
	"runtime"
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

// closedSend turns the Go panic of a send on a closed channel into the Kotlin exception; any other panic goes on. A deferred call of the senders.
func closedSend() {
	r := recover()
	if r == nil {
		return
	}
	if e, ok := r.(runtime.Error); ok && e.Error() == "send on closed channel" {
		panic(NewClosedSendChannelException(Ptr(channelClosed)))
	}
	panic(r)
}

// Send is `ch.send(v)` of a `kotlinx.coroutines.channels.SendChannel` (ADR-0029 section 6, P-30): the Go send, or the CancellationException of ctx when
// the coroutine is cancelled while it waits (a blocked sender unwinds with its scope). A closed channel throws ClosedSendChannelException.
func Send[T any](ctx context.Context, ch chan<- T, v T) {
	defer closedSend()
	select {
	case ch <- v:
	case <-ctx.Done():
		panic(cancelledBy(ctx))
	}
}

// Receive is `ch.receive()`: the next value, or the CancellationException of ctx when the coroutine is cancelled while it waits. A closed, drained channel
// throws ClosedReceiveChannelException.
func Receive[T any](ctx context.Context, ch <-chan T) T {
	select {
	case v, ok := <-ch:
		if !ok {
			panic(NewClosedReceiveChannelException(Ptr(channelClosed)))
		}
		return v
	case <-ctx.Done():
		panic(cancelledBy(ctx))
	}
}

// channel result states
const (
	resultSuccess = iota
	resultFailed
	resultClosed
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
func (r *ChannelResult[T]) IsClosed() bool { return r.state == resultClosed }

// IsFailure is `isFailure`: closed or nothing available.
func (r *ChannelResult[T]) IsFailure() bool { return r.state != resultSuccess }

// Value is the value of a success, the zero value of any other result.
func (r *ChannelResult[T]) Value() T { return r.value }

// ThrowFailure throws the exception that `getOrThrow()` throws for a failed result.
func (r *ChannelResult[T]) ThrowFailure() {
	if r.state == resultClosed {
		panic(NewClosedReceiveChannelException(Ptr(channelClosed)))
	}
	panic(NewIllegalStateException(Ptr("Trying to call 'getOrThrow' on a failed channel result: Failed"), nil))
}

// ReceiveCatching is `ch.receiveCatching()`: like Receive, but a closed channel is a closed result, not an exception.
func ReceiveCatching[T any](ctx context.Context, ch <-chan T) *ChannelResult[T] {
	select {
	case v, ok := <-ch:
		if !ok {
			return &ChannelResult[T]{state: resultClosed}
		}
		return &ChannelResult[T]{value: v}
	case <-ctx.Done():
		panic(cancelledBy(ctx))
	}
}

// TryReceive is `ch.tryReceive()`: a value if one is there, else a failure (a closed result for a closed, drained channel); never blocks.
func TryReceive[T any](ch <-chan T) *ChannelResult[T] {
	select {
	case v, ok := <-ch:
		if !ok {
			return &ChannelResult[T]{state: resultClosed}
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
				r = &ChannelResult[struct{}]{state: resultClosed}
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

// HasNext waits for a value: true when there is one, false when the channel is closed and drained; the CancellationException of ctx when the coroutine is
// cancelled while it waits.
func (it *ChannelIterator[T]) HasNext(ctx context.Context) bool {
	if it.ready {
		return true
	}
	select {
	case v, ok := <-it.ch:
		if !ok {
			return false
		}
		it.value, it.ready = v, true
		return true
	case <-ctx.Done():
		panic(cancelledBy(ctx))
	}
}

// Next is the value that HasNext has found.
func (it *ChannelIterator[T]) Next() T {
	if !it.ready {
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

// scoper is what a coroutine builder can be called on: a scope, or the producer scope that embeds one.
type scoper interface{ scope() *Scope }

func (s *Scope) scope() *Scope { return s }

// Produce is `scope.produce(capacity) { block }` (P-30): block runs as a child coroutine of the scope and sends to the channel that is returned. The channel
// is closed when the producer has ended, its own children included (so a `launch` in the block may still send), also when it is cancelled. A failing producer
// (or a failing child of it) does not close it: the failure cancels the scope, which wakes the consumers (the first failure of a scope is what it throws,
// not a closed channel that the consumer may see first).
func Produce[T any](s scoper, capacity int, block func(ctx context.Context, p *ProducerScope[T])) <-chan T {
	ch := make(chan T, capacity)
	s.scope().Launch(func(ctx context.Context, c *Scope) {
		defer func() {
			r := recover()
			if r == nil || isCancellation(ToThrowable(r)) {
				c.children.Wait()
				if c.outcome() == nil || isCancellation(c.outcome()) {
					close(ch)
				}
			}
			if r != nil {
				panic(r)
			}
		}()
		block(ctx, &ProducerScope[T]{Scope: c, Ch: ch})
	})
	return ch
}
