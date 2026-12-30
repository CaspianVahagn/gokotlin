package rt

import (
	"bytes"
	"context"
	"io"
	"os"
	"runtime"
	"strings"
	"sync"
	"sync/atomic"
	"testing"
	"time"
)

// A receiver and a sender of a channel that was closed with a cause throw that very object, after the buffer; the first close decides.
func TestCloseChannelWith(t *testing.T) {
	ctx := context.Background()
	x, y := NewRuntimeException(Ptr("x"), nil), NewRuntimeException(Ptr("y"), nil)
	open := func(closes ...Throwable) chan int {
		ch := make(chan int, 2)
		ch <- 1
		for i, cause := range closes {
			if CloseChannelWith(ch, cause) != (i == 0) {
				t.Errorf("close %d of %v", i, closes)
			}
		}
		if CloseChannel(ch) {
			t.Errorf("close() after %v", closes)
		}
		if v := Receive(ctx, ch); v != 1 {
			t.Errorf("buffered value %d", v)
		}
		return ch
	}
	tests := []struct {
		name          string
		ch            chan int
		cause         Throwable // nil: closed without one
		receive, send string
	}{
		{"cause", open(x), x, "", ""},
		{"the first cause wins", open(x, y), x, "", ""},
		{"no cause", open(nil), nil, "ClosedReceiveChannelException", "ClosedSendChannelException"},
		{"no cause wins", open(nil, x), nil, "ClosedReceiveChannelException", "ClosedSendChannelException"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			check := func(op string, got Throwable, kind string) {
				t.Helper()
				if tc.cause != nil && got != tc.cause || tc.cause == nil && (got == nil || got.Kind() != kind) {
					t.Errorf("%s: %v", op, got)
				}
			}
			check("receive", thrown(func() { Receive(ctx, tc.ch) }), tc.receive)
			check("next", thrown(func() { NewChannelIterator(tc.ch).Next() }), tc.receive)
			check("send", thrown(func() { Send(ctx, tc.ch, 2) }), tc.send)
			check("trySend", TrySend(tc.ch, 2).ExceptionOrNull(), tc.send)
			check("trySend getOrThrow", thrown(func() { TrySend(tc.ch, 2).ThrowFailure() }), tc.send)
			check("tryReceive getOrThrow", thrown(func() { TryReceive(tc.ch).ThrowFailure() }), "IllegalStateException") // P-825
			if got := thrown(func() { NewChannelIterator(tc.ch).HasNext(ctx) }); got != tc.cause {
				t.Errorf("hasNext: %v", got)
			}
			for _, r := range []*ChannelResult[int]{ReceiveCatching(ctx, tc.ch), TryReceive(tc.ch)} {
				if r.IsSuccess() || !r.IsFailure() || !r.IsClosed() || r.ExceptionOrNull() != tc.cause || r.Value() != 0 {
					t.Errorf("result %+v", r)
				}
			}
		})
	}
	if r := TryReceive(make(chan int)); r.IsClosed() || r.ExceptionOrNull() != nil {
		t.Errorf("an empty channel: %+v", r)
	}
}

// Many goroutines close and receive: one close succeeds, and every receiver sees its cause (or none, when close() was it).
func TestCloseChannelWithConcurrently(t *testing.T) {
	for i := 0; i < 300; i++ {
		ch := make(chan int)
		var winner atomic.Pointer[Throwable]
		var wins atomic.Int32
		var closers, receivers sync.WaitGroup
		seen := make([]Throwable, 4)
		for r := range seen {
			receivers.Go(func() { seen[r] = ReceiveCatching(context.Background(), ch).ExceptionOrNull() })
		}
		for c := 0; c < 4; c++ {
			closers.Go(func() {
				var cause Throwable
				if c > 0 {
					cause = NewRuntimeException(nil, nil)
				}
				if CloseChannelWith(ch, cause) {
					wins.Add(1)
					winner.Store(&cause)
				}
			})
		}
		closers.Wait()
		receivers.Wait()
		if wins.Load() != 1 {
			t.Fatalf("%d closes succeeded", wins.Load())
		}
		for _, got := range seen {
			if got != *winner.Load() {
				t.Fatalf("a receiver got %v, the channel was closed with %v", got, *winner.Load())
			}
		}
	}
}

func causeEntries() int {
	closeCauses.mu.Lock()
	defer closeCauses.mu.Unlock()
	return len(closeCauses.of)
}

// The entry of a channel goes with the channel, and a new channel at the address of an old one has no cause.
func TestCloseCauseIsCollected(t *testing.T) {
	cause := NewRuntimeException(Ptr("old"), nil)
	keep := make(chan *int, 1)
	CloseChannelWith(keep, cause)
	for i := 0; i < 20000; i++ {
		CloseChannelWith(make(chan int, i%3), cause)
		fresh := make(chan int, i%3)
		close(fresh)
		if r := TryReceive(fresh); r.ExceptionOrNull() != nil {
			t.Fatalf("round %d: a channel closed without a cause has one", i)
		}
	}
	deadline := time.Now().Add(10 * time.Second)
	for causeEntries() > 100 {
		if time.Now().After(deadline) {
			t.Fatalf("%d causes of channels that are gone", causeEntries())
		}
		runtime.GC()
		time.Sleep(time.Millisecond)
	}
	closeCauses.mu.Lock() // cleanups may still run
	if n := closeCauses.known.Load(); n != int64(len(closeCauses.of)) {
		t.Errorf("known %d, entries %d", n, len(closeCauses.of))
	}
	closeCauses.mu.Unlock()
	if TryReceive(keep).ExceptionOrNull() != cause {
		t.Errorf("the cause of a live channel is gone")
	}
}

// received is what a consumer outside of the scope of the producer gets from ch: the number of the elements and the exception.
func received(ch <-chan int) (n int, e Throwable) {
	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second) // instead of a test that hangs
	defer cancel()
	e = thrown(func() {
		for it := NewChannelIterator(ch); it.HasNext(ctx); it.Next() {
			n++
		}
	})
	return n, e
}

func TestProduceEndsForAnOutsider(t *testing.T) {
	before := runtime.NumGoroutine()
	boom := NewRuntimeException(Ptr("boom"), nil)
	type producer = *ProducerScope[int]
	tests := []struct {
		name     string
		block    func(ctx context.Context, p producer)
		sibling  func(ctx context.Context, s *Scope) // what else the scope runs
		want     int
		check    func(e Throwable) bool
		swallows bool // the scope does not fail
	}{
		{"fails", func(ctx context.Context, p producer) { p.Send(ctx, 1); panic(boom) }, nil, 1, func(e Throwable) bool { return e == boom }, false},
		{"a Go panic", func(ctx context.Context, p producer) { var m map[int]int; m[1] = 1 }, nil, 0, func(e Throwable) bool { return e != nil && !isCancellation(e) }, false},
		{"a child fails", func(ctx context.Context, p producer) {
			p.Launch(func(ctx context.Context, _ *Scope) { p.Send(ctx, 1); panic(boom) })
		}, nil, 1, func(e Throwable) bool { return e == boom }, false},
		{"a sibling fails", func(ctx context.Context, p producer) { p.Send(ctx, 1); AwaitCancellation(ctx) },
			func(ctx context.Context, s *Scope) { panic(boom) }, -1, func(e Throwable) bool { return isCancellation(e) && e.Cause() == boom }, false},
		{"cancels itself", func(ctx context.Context, p producer) { panic(NewCancellationException(Ptr("own"), nil)) }, nil, 0, isCancellation, true},
		{"ends", func(ctx context.Context, p producer) { p.Send(ctx, 1) }, nil, 1, func(e Throwable) bool { return e == nil }, true},
		{"closes and fails", func(ctx context.Context, p producer) { p.Close(); panic(boom) }, nil, 0, func(e Throwable) bool { return e == nil }, false},
		{"leaves its goroutine", func(ctx context.Context, p producer) { runtime.Goexit() }, nil, 0, func(e Throwable) bool { return e == nil }, true},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			for i := 0; i < 50; i++ {
				hand := make(chan (<-chan int), 1)
				scope := make(chan Throwable, 1)
				go func() {
					scope <- thrown(func() {
						CoroutineScopeUnit(context.Background(), func(ctx context.Context, s *Scope) {
							hand <- Produce(s, 0, tc.block)
							if tc.sibling != nil {
								s.Launch(tc.sibling)
							}
						})
					})
				}()
				n, e := received(<-hand)
				if tc.want >= 0 && n != tc.want || !tc.check(e) {
					t.Fatalf("got %d elements and %v", n, e)
				}
				if s := <-scope; (s == nil) != tc.swallows {
					t.Fatalf("the scope threw %v", s)
				}
			}
		})
	}
	settle(t, before)
}

// A producer in a scope that is cancelled already does not start, but its channel is closed.
func TestProduceInACancelledScope(t *testing.T) {
	var ch <-chan int
	thrown(func() {
		CoroutineScopeUnit(context.Background(), func(ctx context.Context, s *Scope) {
			s.cancel(NewCancellationException(Ptr("stop"), nil))
			ch = Produce(s, 0, func(ctx context.Context, p *ProducerScope[int]) { t.Error("started") })
		})
	})
	if n, e := received(ch); n != 0 || !isCancellation(e) || msg(e) != "stop" {
		t.Errorf("got %d elements and %v", n, e)
	}
}

// A consumer that is cancelled with the scope of a failed producer throws the cancellation on every run; one that was cancelled for another reason gets
// the failure, as in Kotlin.
func TestCancelledConsumerOfAFailedProducer(t *testing.T) {
	boom := NewRuntimeException(Ptr("boom"), nil)
	stop := NewCancellationException(Ptr("stop"), nil)
	other, cancel := context.WithCancelCause(context.Background())
	cancel(stop)
	var ch <-chan int
	var inScope context.Context
	thrown(func() {
		CoroutineScopeUnit(context.Background(), func(ctx context.Context, s *Scope) {
			inScope = ctx
			ch = Produce(s, 0, func(ctx context.Context, p *ProducerScope[int]) { panic(boom) })
		})
	})
	for i := 0; i < 200; i++ {
		for op, f := range map[string]func(ctx context.Context){
			"receive":         func(ctx context.Context) { Receive(ctx, ch) },
			"receiveCatching": func(ctx context.Context) { ReceiveCatching(ctx, ch).ThrowFailure() },
			"hasNext":         func(ctx context.Context) { NewChannelIterator(ch).HasNext(ctx) },
		} {
			if e := thrown(func() { f(inScope) }); !isCancellation(e) || e.Cause() != boom {
				t.Fatalf("%s in the scope: %v", op, e)
			}
			if e := thrown(func() { f(other) }); e != boom {
				t.Fatalf("%s in another cancelled scope: %v", op, e)
			}
		}
	}
}

// In a supervisor scope the channel delivers the failure, so it is not printed; it is when the block has closed the channel before.
func TestProduceInASupervisorScope(t *testing.T) {
	for _, closed := range []bool{false, true} {
		r, w, err := os.Pipe()
		if err != nil {
			t.Fatal(err)
		}
		stderr := os.Stderr
		os.Stderr = w
		SupervisorScopeUnit(context.Background(), func(ctx context.Context, s *Scope) {
			ch := Produce(s, 0, func(ctx context.Context, p *ProducerScope[int]) {
				if closed {
					p.Close()
				}
				panic(NewRuntimeException(Ptr("boom"), nil))
			})
			if _, e := received(ch); (e == nil) != closed {
				t.Errorf("closed %v: the consumer got %v", closed, e)
			}
		})
		os.Stderr = stderr
		w.Close()
		var text bytes.Buffer
		io.Copy(&text, r)
		if strings.Contains(text.String(), "boom") != closed {
			t.Errorf("closed %v: printed %q", closed, text.String())
		}
	}
}
