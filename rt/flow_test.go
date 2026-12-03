package rt

import (
	"context"
	"runtime"
	"slices"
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
