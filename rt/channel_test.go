package rt

import (
	"context"
	"runtime"
	"sync"
	"testing"
	"time"
)

// settle waits until the number of goroutines is at most n (finished goroutines leave the count a moment after they end).
func settle(t *testing.T, n int) {
	t.Helper()
	deadline := time.Now().Add(2 * time.Second)
	for runtime.NumGoroutine() > n {
		if time.Now().After(deadline) {
			t.Fatalf("%d goroutines, want at most %d (leak)", runtime.NumGoroutine(), n)
		}
		runtime.Gosched()
		time.Sleep(time.Millisecond)
	}
}

func TestChannelSendReceive(t *testing.T) {
	tests := []struct {
		name     string
		capacity int
	}{
		{"rendezvous", 0},
		{"buffered", 3},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			ch := make(chan int, tc.capacity)
			got := RunBlocking(func(ctx context.Context, s *Scope) []int {
				s.Launch(func(ctx context.Context, s *Scope) {
					for i := 1; i <= 3; i++ {
						Send(ctx, ch, i)
					}
					close(ch)
				})
				var out []int
				for it := NewChannelIterator(ch); it.HasNext(ctx); {
					out = append(out, it.Next())
				}
				return out
			})
			if len(got) != 3 || got[0] != 1 || got[2] != 3 {
				t.Fatalf("got %v", got)
			}
		})
	}
}

func TestChannelClosedExceptions(t *testing.T) {
	ctx := context.Background()
	ch := make(chan int, 1)
	ch <- 1
	close(ch)
	if v := Receive(ctx, ch); v != 1 {
		t.Fatalf("buffered value %d", v)
	}
	tests := []struct {
		name string
		f    func()
		want string
	}{
		{"receive", func() { Receive(ctx, ch) }, "ClosedReceiveChannelException"},
		{"send", func() { Send(ctx, ch, 2) }, "ClosedSendChannelException"},
	}
	for _, tc := range tests {
		e := thrown(tc.f)
		if e == nil || e.Kind() != tc.want || msg(e) != "Channel was closed" {
			t.Errorf("%s: got %v", tc.name, e)
		}
	}
	if e := thrown(func() { Send(ctx, ch, 2) }); e != nil {
		if _, ok := e.(IllegalStateException); !ok {
			t.Errorf("ClosedSendChannelException is not an IllegalStateException")
		}
	}
	if e := thrown(func() { Receive(ctx, ch) }); e != nil {
		if _, ok := e.(NoSuchElementException); !ok {
			t.Errorf("ClosedReceiveChannelException is not a NoSuchElementException")
		}
	}
}

func TestChannelResults(t *testing.T) {
	ctx := context.Background()
	ch := make(chan string, 1)
	if r := TryReceive(ch); r.IsSuccess() || r.IsClosed() || !r.IsFailure() {
		t.Errorf("empty tryReceive: %+v", r)
	}
	if r := TrySend(ch, "a"); !r.IsSuccess() {
		t.Errorf("trySend with room: %+v", r)
	}
	if r := TrySend(ch, "b"); r.IsSuccess() || r.IsClosed() {
		t.Errorf("trySend on a full channel: %+v", r)
	}
	if r := ReceiveCatching(ctx, ch); !r.IsSuccess() || r.Value() != "a" {
		t.Errorf("receiveCatching: %+v", r)
	}
	if !CloseChannel(ch) || CloseChannel(ch) {
		t.Errorf("close must be true once, then false")
	}
	if r := ReceiveCatching(ctx, ch); !r.IsClosed() || !r.IsFailure() {
		t.Errorf("receiveCatching on closed: %+v", r)
	}
	if r := TrySend(ch, "c"); !r.IsClosed() {
		t.Errorf("trySend on closed: %+v", r)
	}
	if r := TryReceive(ch); !r.IsClosed() {
		t.Errorf("tryReceive on closed: %+v", r)
	}
	if e := thrown(func() { TryReceive(ch).ThrowFailure() }); e == nil || e.Kind() != "ClosedReceiveChannelException" {
		t.Errorf("getOrThrow on closed: %v", e)
	}
}

// A receive and a send that block are woken by the cancellation of their scope: no goroutine stays behind.
func TestChannelBlockedOperationsUnwindOnCancel(t *testing.T) {
	before := runtime.NumGoroutine()
	for i := 0; i < 20; i++ {
		var recv, send, iter Throwable
		RunBlockingUnit(func(ctx context.Context, s *Scope) {
			empty := make(chan int)
			full := make(chan int)
			var started sync.WaitGroup
			started.Add(3)
			s.Launch(func(ctx context.Context, s *Scope) { started.Done(); recv = thrown(func() { Receive(ctx, empty) }) })
			s.Launch(func(ctx context.Context, s *Scope) { started.Done(); send = thrown(func() { Send(ctx, full, 1) }) })
			s.Launch(func(ctx context.Context, s *Scope) {
				started.Done()
				iter = thrown(func() { NewChannelIterator(empty).HasNext(ctx) })
			})
			started.Wait()
			s.cancel(NewCancellationException(Ptr("stop"), nil))
		})
		for _, e := range []Throwable{recv, send, iter} {
			if e == nil || e.Kind() != "CancellationException" {
				t.Fatalf("a blocked operation did not unwind with a CancellationException: %v", e)
			}
		}
	}
	settle(t, before)
}

func TestProduce(t *testing.T) {
	before := runtime.NumGoroutine()
	got := RunBlocking(func(ctx context.Context, s *Scope) []int {
		ch := Produce(s, 0, func(ctx context.Context, p *ProducerScope[int]) {
			for i := 1; i <= 4; i++ {
				p.Send(ctx, i*i)
			}
		})
		var out []int
		for it := NewChannelIterator(ch); it.HasNext(ctx); {
			out = append(out, it.Next())
		}
		return out
	})
	if len(got) != 4 || got[3] != 16 {
		t.Fatalf("got %v", got)
	}
	settle(t, before)
}

// A failing producer cancels the scope before it closes its channel: the consumer in the scope sees the cancellation, and the scope throws the failure.
func TestProduceFailureCancelsTheScope(t *testing.T) {
	before := runtime.NumGoroutine()
	boom := NewRuntimeException(Ptr("boom"), nil)
	for i := 0; i < 20; i++ {
		var consumer Throwable
		e := thrown(func() {
			CoroutineScopeUnit(context.Background(), func(ctx context.Context, s *Scope) {
				ch := Produce(s, 0, func(ctx context.Context, p *ProducerScope[int]) {
					p.Send(ctx, 1)
					panic(boom)
				})
				consumer = thrown(func() {
					Receive(ctx, ch)
					Receive(ctx, ch)
				})
			})
		})
		if e != boom {
			t.Fatalf("scope threw %v, want the producer's exception", e)
		}
		if consumer == nil || consumer.Kind() != "CancellationException" {
			t.Fatalf("consumer: %v", consumer)
		}
	}
	settle(t, before)
}

func TestProducerScopeIsAScope(t *testing.T) {
	got := RunBlocking(func(ctx context.Context, s *Scope) int {
		ch := Produce(s, 1, func(ctx context.Context, p *ProducerScope[int]) {
			d := Async(p, func(ctx context.Context, s *Scope) int { return 5 })
			p.Send(ctx, d.Await(ctx))
		})
		return Receive(ctx, ch)
	})
	if got != 5 {
		t.Fatalf("got %d", got)
	}
}

// The channel closes when the producer and its children have ended: a launch in the block may send after the block has returned.
func TestProduceClosesAfterItsChildren(t *testing.T) {
	got := RunBlocking(func(ctx context.Context, s *Scope) []int {
		ch := Produce(s, 0, func(ctx context.Context, p *ProducerScope[int]) {
			p.Launch(func(ctx context.Context, c *Scope) { Send(ctx, p.Ch, 1) })
		})
		var out []int
		for it := NewChannelIterator(ch); it.HasNext(ctx); {
			out = append(out, it.Next())
		}
		return out
	})
	if len(got) != 1 || got[0] != 1 {
		t.Fatalf("got %v", got)
	}
}
