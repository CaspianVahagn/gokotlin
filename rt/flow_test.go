package rt

import (
	"context"
	"runtime"
	"slices"
	"strings"
	"testing"
)

func counting(n int, ran *int) Flow[int] {
	return NewFlow(func(ctx context.Context, emit func(context.Context, int)) {
		*ran++
		for i := 1; i <= n; i++ {
			emit(ctx, i)
		}
	})
}

func toSlice[T any](ctx context.Context, f Flow[T]) []T {
	var out []T
	f(ctx, func(_ context.Context, v T) { out = append(out, v) })
	return out
}

func TestFlowIsCold(t *testing.T) {
	ran := 0
	f := counting(3, &ran)
	if ran != 0 {
		t.Fatalf("the body ran before a collect")
	}
	for i := 1; i <= 2; i++ {
		if got := toSlice(context.Background(), f); !slices.Equal(got, []int{1, 2, 3}) || ran != i {
			t.Fatalf("collect %d: got %v, body ran %d times", i, got, ran)
		}
	}
}

func TestFlowTakeDropFirst(t *testing.T) {
	ctx := context.Background()
	tests := []struct {
		name string
		f    func(Flow[int]) Flow[int]
		want []int
	}{
		{"take", func(f Flow[int]) Flow[int] { return FlowTake(f, 2) }, []int{1, 2}},
		{"take more than there is", func(f Flow[int]) Flow[int] { return FlowTake(f, 10) }, []int{1, 2, 3, 4}},
		{"take of take", func(f Flow[int]) Flow[int] { return FlowTake(FlowTake(f, 3), 2) }, []int{1, 2}},
		{"drop", func(f Flow[int]) Flow[int] { return FlowDrop(f, 3) }, []int{4}},
		{"drop all", func(f Flow[int]) Flow[int] { return FlowDrop(f, 9) }, nil},
		{"drop then take", func(f Flow[int]) Flow[int] { return FlowTake(FlowDrop(f, 1), 2) }, []int{2, 3}},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			ran := 0
			if got := toSlice(ctx, tc.f(counting(4, &ran))); !slices.Equal(got, tc.want) {
				t.Errorf("got %v, want %v", got, tc.want)
			}
		})
	}
	ran := 0
	if got := FlowFirst(ctx, counting(4, &ran)); got != 1 {
		t.Errorf("first: %d", got)
	}
	if e := thrown(func() { FlowFirst(ctx, counting(0, &ran)) }); e == nil || e.Kind() != "NoSuchElementException" || msg(e) != "Expected at least one element" {
		t.Errorf("first of an empty flow: %v", e)
	}
	if e := thrown(func() { FlowTake(counting(1, &ran), 0) }); e == nil || e.Kind() != "IllegalArgumentException" {
		t.Errorf("take(0): %v", e)
	}
	if e := thrown(func() { FlowDrop(counting(1, &ran), -1) }); e == nil || e.Kind() != "IllegalArgumentException" {
		t.Errorf("drop(-1): %v", e)
	}
}

// take stops an endless upstream, the upstream's deferred calls run, and a panic that is not take's own passes through.
func TestFlowTakeStopsTheUpstream(t *testing.T) {
	finished := false
	endless := NewFlow(func(ctx context.Context, emit func(context.Context, int)) {
		defer func() { finished = true }()
		for i := 0; ; i++ {
			emit(ctx, i)
		}
	})
	if got := toSlice(context.Background(), FlowTake(endless, 3)); !slices.Equal(got, []int{0, 1, 2}) || !finished {
		t.Fatalf("got %v, upstream finished %v", got, finished)
	}
	boom := NewRuntimeException(Ptr("boom"), nil)
	failing := FlowTake(counting(5, new(int)), 4)
	if e := thrown(func() {
		failing(context.Background(), func(context.Context, int) { panic(boom) })
	}); e != boom {
		t.Fatalf("an exception of the collector must pass take: got %v", e)
	}
}

// A catch in the upstream that swallows the stop does not make the flow go on past the limit.
func TestFlowTakeStopsAgainAfterASwallowedStop(t *testing.T) {
	swallowing := NewFlow(func(ctx context.Context, emit func(context.Context, int)) {
		for i := 0; i < 5; i++ {
			func() {
				defer func() { recover() }()
				emit(ctx, i)
			}()
		}
	})
	got := toSlice(context.Background(), FlowTake(swallowing, 2))
	if !slices.Equal(got, []int{0, 1}) {
		t.Fatalf("got %v", got)
	}
}

func TestFlowCancelledCollectorEndsAFlowThatNeverSuspends(t *testing.T) {
	before := runtime.NumGoroutine()
	endless := NewFlow(func(ctx context.Context, emit func(context.Context, int)) {
		for i := 0; ; i++ {
			emit(ctx, i)
		}
	})
	var e Throwable
	RunBlockingUnit(func(ctx context.Context, s *Scope) {
		j := s.Launch(func(ctx context.Context, s *Scope) {
			e = thrown(func() {
				endless(ctx, func(ctx context.Context, v int) {
					if v == 100 {
						s.cancel(NewCancellationException(Ptr("stop"), nil))
					}
				})
			})
		})
		j.Join(ctx)
	})
	if e == nil || e.Kind() != "CancellationException" {
		t.Fatalf("got %v", e)
	}
	settle(t, before)
}

// P-505: a `catch` that throws on what it caught (the one of `use`) throws an exception, not the token; the collector knows it, one of its own only.
func TestFlowStopThrownOnByACatch(t *testing.T) {
	var caught []Throwable
	upstream := NewFlow(func(ctx context.Context, emit func(context.Context, int)) {
		for range 2 {
			defer func() {
				e := ToThrowable(recover())
				caught = append(caught, e)
				panic(e)
			}()
		}
		emit(ctx, 1)
		emit(ctx, 2)
	})
	if got := toSlice(context.Background(), FlowTake(upstream, 1)); !slices.Equal(got, []int{1}) {
		t.Errorf("take: got %v", got)
	}
	if len(caught) != 2 || caught[0] != caught[1] {
		t.Errorf("the catches saw %v, want the same exception twice", caught)
	}
	if got := FlowFirst(context.Background(), upstream); got != 1 {
		t.Errorf("first: got %v", got)
	}
	if got := toSlice(context.Background(), FlowTake(FlowTake(upstream, 2), 1)); !slices.Equal(got, []int{1}) {
		t.Errorf("take of take: got %v", got)
	}
	defer func() {
		if e, ok := recover().(Throwable); !ok || *e.Message() != "own" {
			t.Errorf("an exception of the body must pass, got %v", e)
		}
	}()
	FlowFirst(context.Background(), NewFlow(func(ctx context.Context, emit func(context.Context, int)) {
		panic(NewRuntimeException(Ptr("own"), nil))
	}))
}

// P-702: what a body emits after it swallowed the stop reaches no collector: the emit throws an IllegalStateException, which leaves the collection when no
// `catch` takes it.
func TestFlowEmitAfterTheStop(t *testing.T) {
	var seen []string
	body := func(catches bool) Flow[int] {
		return NewFlow(func(ctx context.Context, emit func(context.Context, int)) {
			for i := 1; i <= 4; i++ {
				func() {
					defer func() {
						if r := recover(); r != nil {
							e := ToThrowable(r)
							seen = append(seen, e.Kind())
							if !catches && !isCancellation(e) {
								panic(e)
							}
						}
					}()
					emit(ctx, i)
				}()
			}
		})
	}
	tests := []struct {
		name    string
		catches bool
		run     func(Flow[int]) any
		want    any
		seen    []string
	}{
		{"first", true, func(f Flow[int]) any { return FlowFirst(context.Background(), f) }, 1, []string{"AbortFlowException", "IllegalStateException", "IllegalStateException", "IllegalStateException"}},
		{"take", true, func(f Flow[int]) any { return len(toSlice(context.Background(), FlowTake(f, 3))) }, 3, []string{"AbortFlowException", "IllegalStateException"}},
		{"first, not caught", false, func(f Flow[int]) any { return FlowFirst(context.Background(), f) }, nil, []string{"AbortFlowException", "IllegalStateException"}},
		{"take, not caught", false, func(f Flow[int]) any { return toSlice(context.Background(), FlowTake(f, 1)) }, nil, []string{"AbortFlowException", "IllegalStateException"}},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			seen = nil
			var got any
			e := thrown(func() { got = tt.run(body(tt.catches)) })
			if got != tt.want || (e != nil) != (tt.want == nil) {
				t.Errorf("got %v, thrown %v, want %v", got, e, tt.want)
			}
			if !slices.Equal(seen, tt.seen) {
				t.Errorf("the catches saw %v, want %v", seen, tt.seen)
			}
		})
	}
}

// P-710: a body that goes on after an emit has thrown does not reach the collector, or an operator before it, again.
func TestCheckedEmit(t *testing.T) {
	boom := NewRuntimeException(Ptr("boom"), nil)
	tests := []struct {
		name   string
		panics any // of the collector for the first element; nil for none
		reach  []int
		want   []string // what the body catches for each of its three elements
	}{
		{"no exception", nil, []int{1, 2, 3}, []string{"", "", ""}},
		{"an exception", boom, []int{1}, []string{"boom", "RuntimeException: boom", "IllegalStateException: Flow exception"}},
		{"the stop of first", &flowAbort{}, []int{1}, []string{"Flow was aborted", "AbortFlowException: Flow was aborted", "IllegalStateException: Flow exception"}},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			var caught []string
			f := NewFlow(CheckedEmit(func(ctx context.Context, emit func(context.Context, int)) {
				for i := 1; i <= 3; i++ {
					func() {
						message := ""
						defer func() {
							if r := recover(); r != nil {
								message = *ToThrowable(r).Message()
							}
							caught = append(caught, message)
						}()
						emit(ctx, i)
					}()
				}
			}))
			for round := 1; round <= 2; round++ { // every collect starts anew
				var reached []int
				caught = nil
				f(context.Background(), func(_ context.Context, v int) {
					reached = append(reached, v)
					if tc.panics != nil {
						panic(tc.panics)
					}
				})
				if !slices.Equal(reached, tc.reach) {
					t.Errorf("round %d: the collector got %v, want %v", round, reached, tc.reach)
				}
				for i, want := range tc.want {
					if (want == "") != (caught[i] == "") || !strings.Contains(caught[i], want) {
						t.Errorf("round %d, element %d: caught %q, want %q in it", round, i+1, caught[i], want)
					}
				}
			}
		})
	}
}

func TestTrimIndent(t *testing.T) {
	for _, tc := range []struct{ in, want string }{
		{"  a\n    b", "a\n  b"}, {"  a\n\n  b", "a\n\nb"}, {"  a\n \n  b", "a\n\nb"}, {"  a\nb", "  a\nb"}, {"", ""},
	} {
		if got := trimIndent(tc.in); got != tc.want {
			t.Errorf("trimIndent(%q) = %q, want %q", tc.in, got, tc.want)
		}
	}
}
