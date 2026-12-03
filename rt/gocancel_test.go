package rt

import (
	"context"
	"errors"
	"fmt"
	"testing"
)

// The error of a Go call that the cancellation of its coroutine interrupted is a cancellation, not a failure (P-34).
func TestGoCallInterruptedByCancellationIsCancelled(t *testing.T) {
	wrapped := func(err error) error { return fmt.Errorf("Get \"http://x\": %w", err) }
	timeout := NewTimeoutCancellationException(Ptr("Timed out waiting for 5 ms"), nil)
	tests := []struct {
		name      string
		err       error
		cancelled bool // the coroutine's context is cancelled when the error comes back
		want      string
	}{
		{"context.Canceled", wrapped(context.Canceled), true, "CancellationException"},
		{"context.DeadlineExceeded", wrapped(context.DeadlineExceeded), true, "CancellationException"},
		{"the cause of the context", wrapped(timeout), true, "CancellationException"},
		{"not cancelled: the Go error is a failure", wrapped(context.Canceled), false, "GoError"},
		{"another Go error", errors.New("connection refused"), true, "GoError"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			got := thrown(func() {
				CoroutineScopeUnit(context.Background(), func(ctx context.Context, s *Scope) {
					s.Launch(func(ctx context.Context, c *Scope) {
						if tc.cancelled {
							c.cancel(NewCancellationException(Ptr("stop"), nil))
						}
						panic(NewGoError(tc.err))
					})
				})
			})
			switch tc.want {
			case "CancellationException":
				if got != nil {
					t.Fatalf("the scope threw %v, want no failure", got)
				}
			default:
				if got == nil || got.Kind() != tc.want {
					t.Fatalf("the scope threw %v, want a %s", got, tc.want)
				}
			}
		})
	}
}

func TestWithTimeoutOfAGoCallThatReturnsTheCause(t *testing.T) {
	got := thrown(func() {
		WithTimeoutUnit(context.Background(), 5, func(ctx context.Context, s *Scope) {
			<-ctx.Done()
			// what net/http returns: an error that wraps the cause of the context
			panic(NewGoError(fmt.Errorf("Get: %w", context.Cause(ctx))))
		})
	})
	if _, ok := got.(TimeoutCancellationException); !ok {
		t.Fatalf("got %v, want a TimeoutCancellationException", got)
	}
}
