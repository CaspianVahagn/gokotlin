package rt

import (
	"context"
	"testing"
)

func TestRunBlocking(t *testing.T) {
	tests := []struct {
		name string
		run  func() (value int, ctxs []context.Context)
		want int
	}{
		{"result", func() (int, []context.Context) {
			return RunBlocking(func(ctx context.Context, s *Scope) int { return 42 }), nil
		}, 42},
		{"scope holds the context of the block", func() (int, []context.Context) {
			var seen []context.Context
			v := RunBlocking(func(ctx context.Context, s *Scope) int {
				seen = append(seen, ctx, s.Context())
				return 1
			})
			return v, seen
		}, 1},
		{"unit block", func() (int, []context.Context) {
			ran := 0
			RunBlockingUnit(func(ctx context.Context, s *Scope) { ran = 5 })
			return ran, nil
		}, 5},
		{"main body", func() (int, []context.Context) {
			ran := 0
			RunMain(func(ctx context.Context) { ran = 7 })
			return ran, nil
		}, 7},
	}
	for _, tc := range tests {
		got, ctxs := tc.run()
		if got != tc.want {
			t.Errorf("%s: got %d, want %d", tc.name, got, tc.want)
		}
		if len(ctxs) == 2 {
			if ctxs[0] != ctxs[1] {
				t.Errorf("%s: the scope's context is not the block's", tc.name)
			}
			if ctxs[0].Err() == nil {
				t.Errorf("%s: the context of a finished scope is not cancelled", tc.name)
			}
		}
	}
}

func TestRunBlockingPanicGoesOn(t *testing.T) {
	tests := []struct {
		name string
		run  func()
	}{
		{"RunBlocking", func() { RunBlocking(func(ctx context.Context, s *Scope) int { panic("boom") }) }},
		{"RunBlockingUnit", func() { RunBlockingUnit(func(ctx context.Context, s *Scope) { panic("boom") }) }},
		{"RunMain", func() { RunMain(func(ctx context.Context) { panic("boom") }) }},
	}
	for _, tc := range tests {
		func() {
			defer func() {
				// a panic that is not an exception is seen as one, as `catch` sees it
				th, ok := recover().(Throwable)
				if !ok || th.Message() == nil || *th.Message() != "boom" {
					t.Errorf("%s: recovered %v, want an exception with the message boom", tc.name, th)
				}
			}()
			tc.run()
		}()
	}
}

func TestRunBlockingContextActiveInside(t *testing.T) {
	RunBlockingUnit(func(ctx context.Context, s *Scope) {
		if err := ctx.Err(); err != nil {
			t.Errorf("context of a running scope is done: %v", err)
		}
	})
}
