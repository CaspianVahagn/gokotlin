package rt

import (
	"context"
	"runtime"
	"sync"
	"sync/atomic"
	"unsafe"
	"weak"
)

// The cause of a closed channel (P-787, ADR-0029 section 6). A `Channel` is the bare Go channel, and Go's close carries no value, so the exception of
// `close(cause)` and of a failed or cancelled `produce` is kept beside the channel, in a table by its address. Only an operation that has found the
// channel closed looks there: an open channel costs nothing.

// closeCause is the entry of one channel. ch tells the channel from a later one at the same address and does not keep it alive. scope is set for the
// channel of a `produce` whose scope was cancelled before the close: what the scope was cancelled with.
type closeCause struct {
	ch           weak.Pointer[byte]
	cause, scope Throwable
}

var closeCauses struct {
	// known is the number of entries: while it is 0, as in most programs, the end of a channel needs no lock.
	known atomic.Int64
	mu    sync.Mutex
	of    map[uintptr]closeCause
}

// channelPointer is the object behind a Go channel of any direction (C is a channel type): the value of a channel is the pointer to it.
func channelPointer[C any](ch C) *byte { return *(**byte)(unsafe.Pointer(&ch)) }

// CloseChannelWith is `ch.close(cause)`: CloseChannel, and what finds the channel closed throws cause instead of its own exception. A nil cause is
// `close()`. False when the channel was closed already: the first close decides, with or without a cause.
func CloseChannelWith[T any](ch chan<- T, cause Throwable) bool { return closeWith(ch, cause, nil) }

// closeWith is CloseChannelWith for the channel of a producer whose scope was cancelled with scope (nil: it was not, or it is no `produce`).
func closeWith[T any](ch chan<- T, cause, scope Throwable) (closed bool) {
	if cause == nil {
		return CloseChannel(ch)
	}
	p := channelPointer(ch)
	key := uintptr(unsafe.Pointer(p))
	c := &closeCauses
	c.mu.Lock()
	defer c.mu.Unlock()
	if e, ok := c.of[key]; ok {
		if e.ch.Value() == p {
			return false
		}
		delete(c.of, key) // of a collected channel whose cleanup has not run yet
		c.known.Add(-1)
	}
	// The entry comes before the close, so that whoever sees the channel closed finds it. It goes again when somebody else has closed the channel
	// before; the lock hides it until that is known.
	if c.of == nil {
		c.of = map[uintptr]closeCause{}
	}
	c.of[key] = closeCause{weak.Make(p), cause, scope}
	c.known.Add(1)
	defer func() {
		if !closed {
			delete(c.of, key)
			c.known.Add(-1)
		}
	}()
	if !CloseChannel(ch) {
		return false
	}
	runtime.AddCleanup(p, forgetCause, key)
	return true
}

// forgetCause drops the entry of a channel that was collected, unless a new channel at its address has one by now.
func forgetCause(key uintptr) {
	c := &closeCauses
	c.mu.Lock()
	defer c.mu.Unlock()
	if e, ok := c.of[key]; ok && e.ch.Value() == nil {
		delete(c.of, key)
		c.known.Add(-1)
	}
}

// causeOf is the cause that a closed channel was closed with, nil when there is none; p is its channelPointer. The functions of the closed case take the
// pointer because a generic one would cost the open case: its caller keeps the type arguments for the call.
func causeOf(p *byte) Throwable { return closeOf(p).cause }

// closeOf is the entry of the closed channel p, the zero value when it was closed without a cause.
func closeOf(p *byte) closeCause {
	c := &closeCauses
	if c.known.Load() == 0 {
		return closeCause{}
	}
	c.mu.Lock()
	defer c.mu.Unlock()
	if e, ok := c.of[uintptr(unsafe.Pointer(p))]; ok && e.ch.Value() == p {
		return e
	}
	return closeCause{}
}

// receivedCause is causeOf for a coroutine that receives. A failing `produce` cancels its scope first and closes the channel then, so which of the two a
// consumer in that scope finds depends on the moment: it throws its CancellationException on every run (Q273). It is in that scope when both were
// cancelled with the same exception. Every other cancelled coroutine gets the cause, as in Kotlin (P-823).
func receivedCause(ctx context.Context, p *byte) Throwable {
	e := closeOf(p)
	if e.scope != nil && ctx.Err() != nil && context.Cause(ctx) == error(e.scope) {
		panic(cancelledBy(ctx))
	}
	return e.cause
}
