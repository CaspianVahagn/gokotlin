package rt

import (
	"context"
	"testing"
)

// The paths of an open channel, and the cost of a coroutine (P-787: the cause of a close must cost them nothing).

func benchmarkChannel(b *testing.B, f func(ctx context.Context, n int)) {
	b.ReportAllocs()
	RunBlockingUnit(func(ctx context.Context, _ *Scope) { f(ctx, b.N) })
}

func BenchmarkChannelBuffered(b *testing.B) {
	benchmarkChannel(b, func(ctx context.Context, n int) {
		ch := make(chan int, 64)
		for i := 0; i < n; i++ {
			Send(ctx, ch, i)
			Receive(ctx, ch)
		}
	})
}

func BenchmarkChannelFor(b *testing.B) {
	benchmarkChannel(b, func(ctx context.Context, n int) {
		ch := make(chan int, 1024)
		for i := 0; i < n; i += 1024 {
			for j := 0; j < 1024; j++ {
				ch <- j
			}
			it := NewChannelIterator(ch)
			for j := 0; j < 1024; j++ {
				it.HasNext(ctx)
				it.Next()
			}
		}
	})
}

func BenchmarkChannelResults(b *testing.B) {
	benchmarkChannel(b, func(ctx context.Context, n int) {
		ch := make(chan int, 1)
		for i := 0; i < n; i++ {
			TrySend(ch, i)
			ReceiveCatching(ctx, ch)
		}
	})
}

func BenchmarkProduce(b *testing.B) {
	benchmarkChannel(b, func(ctx context.Context, n int) {
		CoroutineScopeUnit(ctx, func(ctx context.Context, s *Scope) {
			ch := Produce(s, 64, func(ctx context.Context, p *ProducerScope[int]) {
				for i := 0; i < n; i++ {
					p.Send(ctx, i)
				}
			})
			for it := NewChannelIterator(ch); it.HasNext(ctx); it.Next() {
			}
		})
	})
}

func BenchmarkProduceStart(b *testing.B) {
	benchmarkChannel(b, func(ctx context.Context, n int) {
		CoroutineScopeUnit(ctx, func(ctx context.Context, s *Scope) {
			for i := 0; i < n; i++ {
				ch := Produce(s, 1, func(ctx context.Context, p *ProducerScope[int]) { p.Send(ctx, 1) })
				for it := NewChannelIterator(ch); it.HasNext(ctx); it.Next() {
				}
			}
		})
	})
}

func BenchmarkLaunchJoin(b *testing.B) {
	benchmarkChannel(b, func(ctx context.Context, n int) {
		CoroutineScopeUnit(ctx, func(ctx context.Context, s *Scope) {
			for i := 0; i < n; i++ {
				s.Launch(func(ctx context.Context, s *Scope) {}).Join(ctx)
			}
		})
	})
}
