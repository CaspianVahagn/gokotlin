package rt

import (
	"context"
	"math"
	"runtime"
	"strconv"
	"sync"
	"testing"
	"testing/synctest"
	"time"
	"unsafe"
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
	if e := thrown(func() { TryReceive(ch).ThrowFailure() }); e == nil || e.Kind() != "IllegalStateException" {
		t.Errorf("getOrThrow on closed: %v", e)
	}
}

// The text of a result, and what getOrThrow says about one that has no exception (P-825).
func TestChannelResultText(t *testing.T) {
	const failed = "Trying to call 'getOrThrow' on a failed channel result: "
	closed := make(chan int)
	CloseChannel(closed)
	broken := make(chan int)
	CloseChannelWith(broken, NewIllegalStateException(Ptr("why"), nil))
	lists := make(chan []int, 1)
	lists <- nil
	tests := []struct {
		name, want string
		got        any
		throws     func()
		message    string // "" when there is an exception or a value
	}{
		{"value", "Value(5)", &ChannelResult[int]{value: 5}, nil, ""},
		{"unit", "Value(kotlin.Unit)", TrySend(make(chan int, 1), 1), nil, ""},
		{"null list", "Value(null)", TryReceive(lists), nil, ""},
		{"null box", "Value(null)", &ChannelResult[*int]{}, nil, ""},
		{"nested", "Value(Closed(null))", &ChannelResult[*ChannelResult[int]]{value: TryReceive(closed)}, nil, ""},
		{"empty", "Value(Failed)", TryReceive(make(chan int)), TryReceive(make(chan int)).ThrowFailure, failed + "Failed"},
		{"full", "Value(Failed)", TrySend(make(chan int), 1), TrySend(make(chan int), 1).ThrowFailure, failed + "Failed"},
		{"closed", "Closed(null)", TryReceive(closed), TryReceive(closed).ThrowFailure, failed + "Closed(null)"},
		{"closed, send", "Closed(ClosedSendChannelException: Channel was closed)", TrySend(closed, 1), nil, ""},
		{"closed with a cause", "Closed(IllegalStateException: why)", TryReceive(broken), TryReceive(broken).ThrowFailure, "why"},
		{"null", "null", (*ChannelResult[int])(nil), nil, ""},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := ToString(tc.got); got != tc.want {
				t.Errorf("toString: %s, want %s", got, tc.want)
			}
			if tc.throws == nil {
				return
			}
			if e := thrown(tc.throws); e == nil || e.Kind() != "IllegalStateException" || *e.Message() != tc.message {
				t.Errorf("getOrThrow: %v, want %s", e, tc.message)
			}
		})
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

// In a cancelled coroutine an operation that need not wait completes, any other throws the cancellation, on every run (P-823; the table is what JVM Kotlin
// does). A send to a closed channel throws the cancellation too, a receive finds the end of the channel.
func TestChannelOperationsOfACancelledCoroutine(t *testing.T) {
	ctx, cancel := context.WithCancelCause(context.Background())
	stop := NewCancellationException(Ptr("stop"), nil)
	cancel(stop)
	boom := NewRuntimeException(Ptr("boom"), nil)
	// parked starts f, which waits for a partner, and returns when it does
	parked := func(f func()) { go thrown(f); synctest.Wait() }
	filled := func(capacity int, values ...int) chan int {
		ch := make(chan int, capacity)
		for _, v := range values {
			ch <- v
		}
		return ch
	}
	const cancelled, sent = "cancelled", "sent"
	tests := []struct {
		name                       string
		make                       func() chan int
		send, receive, catch, next string
	}{
		{"room", func() chan int { return filled(2, 1) }, sent, "1", "1", "1"},
		{"empty", func() chan int { return filled(1) }, sent, cancelled, cancelled, cancelled},
		{"full", func() chan int { return filled(1, 1) }, cancelled, "1", "1", "1"},
		{"nobody", func() chan int { return filled(0) }, cancelled, cancelled, cancelled, cancelled},
		{"waiting receiver", func() chan int { ch := filled(0); parked(func() { <-ch }); return ch }, sent, cancelled, cancelled, cancelled},
		{"waiting sender", func() chan int { ch := filled(0); parked(func() { Send(context.Background(), ch, 7) }); return ch }, cancelled, "7", "7", "7"},
		{"closed", func() chan int { ch := filled(1); CloseChannel(ch); return ch }, cancelled, "ClosedReceiveChannelException", "closed <nil>", "end"},
		{"closed, element", func() chan int { ch := filled(1, 1); CloseChannel(ch); return ch }, cancelled, "1", "1", "1"},
		{"closed with a cause", func() chan int { ch := filled(1); CloseChannelWith(ch, boom); return ch }, cancelled, "boom", "closed boom", "boom"},
		{"closed with a cause, element", func() chan int { ch := filled(1, 1); CloseChannelWith(ch, boom); return ch }, cancelled, "1", "1", "1"},
	}
	// what op gives, in words
	result := func(op func() string) (out string) {
		switch e := thrown(func() { out = op() }); {
		case e == nil:
			return out
		case e == stop:
			return cancelled
		case e == boom:
			return "boom"
		default:
			return e.Kind()
		}
	}
	for _, tc := range tests {
		synctest.Test(t, func(t *testing.T) {
			for i := 0; i < 100; i++ {
				for _, op := range []struct {
					name, want string
					f          func(ch chan int) string
				}{
					{"send", tc.send, func(ch chan int) string { Send(ctx, ch, 9); return sent }},
					{"receive", tc.receive, func(ch chan int) string { return strconv.Itoa(Receive(ctx, ch)) }},
					{"receiveCatching", tc.catch, func(ch chan int) string {
						r := ReceiveCatching(ctx, ch)
						if r.IsClosed() {
							if e := r.ExceptionOrNull(); e != nil {
								return "closed " + msg(e)
							}
							return "closed <nil>"
						}
						return strconv.Itoa(r.Value())
					}},
					{"hasNext", tc.next, func(ch chan int) string {
						it := NewChannelIterator(ch)
						if !it.HasNext(ctx) {
							return "end"
						}
						return strconv.Itoa(it.Next())
					}},
				} {
					ch := tc.make()
					if got := result(func() string { return op.f(ch) }); got != op.want {
						t.Fatalf("%s, round %d, %s: %s, want %s", tc.name, i, op.name, got, op.want)
					}
					// releases the partner that still waits
					TryReceive(ch)
					thrown(func() { TrySend(ch, 0) })
				}
			}
		})
	}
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

// Two results are equal when they hold equal values, are both failures, or are closed with equal causes; equal results have one hash (P-861).
func TestChannelResultEquals(t *testing.T) {
	cause := NewIllegalStateException(Ptr("why"), nil)
	closed := func(cause Throwable) *ChannelResult[int] { return newClosedResult[int](cause) }
	value := func(v int) *ChannelResult[int] { return &ChannelResult[int]{value: v} }
	failed := &ChannelResult[int]{state: resultFailed}
	double := func(v float64) any { return &ChannelResult[float64]{value: v} }
	tests := []struct {
		name string
		a, b any
		want bool
	}{
		{"values", value(5), value(5), true},
		{"other values", value(5), value(6), false},
		{"other type argument", value(5), &ChannelResult[any]{value: 5}, true},
		{"int and long", value(5), &ChannelResult[int64]{value: 5}, false},
		{"NaN", double(math.NaN()), double(math.NaN()), true},
		{"zeros", double(0), double(math.Copysign(0, -1)), false},
		{"lists", &ChannelResult[[]int]{value: []int{1}}, &ChannelResult[[]int]{value: []int{1}}, true},
		{"null and empty list", &ChannelResult[[]int]{}, &ChannelResult[[]int]{value: []int{}}, false},
		{"failures", failed, &ChannelResult[string]{state: resultFailed}, true},
		{"closed", closed(nil), newClosedResult[string](nil), true},
		{"one cause", closed(cause), newClosedResult[string](cause), true},
		{"two causes", closed(cause), closed(NewIllegalStateException(Ptr("why"), nil)), false},
		{"cause and none", closed(cause), closed(nil), false},
		{"failure and closed", failed, closed(nil), false},
		{"value and failure", value(0), failed, false},
		{"null value and closed", &ChannelResult[*int]{}, closed(nil), false},
		{"null", value(5), (*ChannelResult[int])(nil), false},
		{"two nulls", (*ChannelResult[int])(nil), (*ChannelResult[int])(nil), true},
		{"the value itself", value(5), 5, false},
		{"Result", value(5), ResultSuccess(5), false},
	}
	for _, tc := range tests {
		if got := Equals(tc.a, tc.b); got != tc.want {
			t.Errorf("%s: %v == %v is %v", tc.name, tc.a, tc.b, got)
		}
		if got := Equals(tc.b, tc.a); got != tc.want {
			t.Errorf("%s: %v == %v is %v", tc.name, tc.b, tc.a, got)
		}
		if tc.want && HashCode(tc.a) != HashCode(tc.b) {
			t.Errorf("%s: hash %d and %d", tc.name, HashCode(tc.a), HashCode(tc.b))
		}
	}
	if h := HashCode(value(5)); h != 5 {
		t.Errorf("hash of Value(5): %d", h)
	}
	if h := HashCode(closed(nil)); h != 0 {
		t.Errorf("hash of Closed(null): %d", h)
	}
}

// A result that was received carries no room for the cause of a close (P-787, P-861).
func TestChannelResultSize(t *testing.T) {
	if got, want := unsafe.Sizeof(ChannelResult[int]{}), 2*unsafe.Sizeof(0); got != want {
		t.Errorf("ChannelResult[int] has %d bytes, want %d", got, want)
	}
}
