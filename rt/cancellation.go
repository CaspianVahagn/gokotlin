package rt

import "context"

// CancellationException is `kotlinx.coroutines.CancellationException` (ADR-0029, P-28). As on the JVM it is an `IllegalStateException`, so `catch (e: Exception)`
// catches the cancellation of a coroutine (the well-known trap: such a catch must rethrow it). The scopes do not count it as a failure (Q248).
type CancellationException interface {
	IllegalStateException
	isCancellationException()
}

// CancellationExceptionBase is the struct of `CancellationException`; a subclass embeds it.
type CancellationExceptionBase struct{ IllegalStateExceptionBase }

func (*CancellationExceptionBase) isCancellationException() {}

// Kind is the name of the Kotlin class.
func (*CancellationExceptionBase) Kind() string { return "CancellationException" }

// NewCancellationException is `CancellationException(message, cause)`.
func NewCancellationException(message *string, cause Throwable) CancellationException {
	b := &CancellationExceptionBase{}
	InitThrowable(&b.ThrowableBase, b, message, cause)
	return b
}

// NewCancellationExceptionCause is `CancellationException(cause)`: the message is the text of the cause.
func NewCancellationExceptionCause(cause Throwable) CancellationException {
	return NewCancellationException(CauseMessage(cause), cause)
}

// TimeoutCancellationException is `kotlinx.coroutines.TimeoutCancellationException` (ADR-0029, P-28 declares the class, `withTimeout` of P-29 throws it).
type TimeoutCancellationException interface {
	CancellationException
	isTimeoutCancellationException()
}

// TimeoutCancellationExceptionBase is the struct of `TimeoutCancellationException`; a subclass embeds it.
type TimeoutCancellationExceptionBase struct{ CancellationExceptionBase }

func (*TimeoutCancellationExceptionBase) isTimeoutCancellationException() {}

// Kind is the name of the Kotlin class.
func (*TimeoutCancellationExceptionBase) Kind() string { return "TimeoutCancellationException" }

// NewTimeoutCancellationException is `TimeoutCancellationException(message, cause)`.
func NewTimeoutCancellationException(message *string, cause Throwable) TimeoutCancellationException {
	b := &TimeoutCancellationExceptionBase{}
	InitThrowable(&b.ThrowableBase, b, message, cause)
	return b
}

// NewTimeoutCancellationExceptionCause is `TimeoutCancellationException(cause)`: the message is the text of the cause.
func NewTimeoutCancellationExceptionCause(cause Throwable) TimeoutCancellationException {
	return NewTimeoutCancellationException(CauseMessage(cause), cause)
}

// cancelledBy is the CancellationException that a suspension point throws when ctx is done: the cause of the cancellation when it is a
// CancellationException already (`job.cancel()`, a timeout), else a new one whose cause is the failure that cancelled the scope (a sibling's exception).
// It is called only when ctx.Err() is not nil.
func cancelledBy(ctx context.Context) CancellationException {
	switch c := context.Cause(ctx).(type) {
	case CancellationException:
		return c
	case Throwable:
		return NewCancellationException(Ptr("Parent job is Cancelling"), c)
	default:
		return NewCancellationException(Ptr("Job was cancelled"), nil)
	}
}

// ThrowIfCancelled panics with the CancellationException of ctx when it is done: the check that every blocking primitive of rt makes (ADR-0029 section 4).
func ThrowIfCancelled(ctx context.Context) {
	if ctx.Err() != nil {
		panic(cancelledBy(ctx))
	}
}

// isCancellation is true for a CancellationException (nil is false).
func isCancellation(t Throwable) bool {
	_, ok := t.(CancellationException)
	return ok
}

// AwaitCancellation is `awaitCancellation()`: it blocks until ctx is cancelled and then throws its CancellationException.
func AwaitCancellation(ctx context.Context) {
	<-ctx.Done()
	panic(cancelledBy(ctx))
}
