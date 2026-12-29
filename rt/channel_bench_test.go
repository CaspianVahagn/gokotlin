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

// A sender and a receiver that wait for each other: every operation parks or wakes a goroutine.
func BenchmarkChannelRendezvous(b *testing.B) {
	benchmarkChannel(b, func(ctx context.Context, n int) {
		CoroutineScopeUnit(ctx, func(ctx context.Context, s *Scope) {
			ch := make(chan int)
			s.Launch(func(ctx context.Context, s *Scope) {
				for i := 0; i < n; i++ {
					Send(ctx, ch, i)
				}
			})
			for i := 0; i < n; i++ {
				Receive(ctx, ch)
			}
		})
	})
}

// Eight coroutines of one scope, each with a channel of its own.
func BenchmarkChannelParallel(b *testing.B) {
	benchmarkChannel(b, func(ctx context.Context, n int) {
		CoroutineScopeUnit(ctx, func(ctx context.Context, s *Scope) {
			for c := 0; c < 8; c++ {
				s.Launch(func(ctx context.Context, s *Scope) {
					ch := make(chan int, 1)
					for i := 0; i < n; i += 8 {
						Send(ctx, ch, i)
						Receive(ctx, ch)
					}
				})
			}
		})
	})
}

// Four senders and four receivers of one rendezvous channel.
func BenchmarkChannelContended(b *testing.B) {
	benchmarkChannel(b, func(ctx context.Context, n int) {
		CoroutineScopeUnit(ctx, func(ctx context.Context, s *Scope) {
			ch := make(chan int)
			for c := 0; c < 4; c++ {
				s.Launch(func(ctx context.Context, s *Scope) {
					for i := 0; i < n/4; i++ {
						Send(ctx, ch, i)
					}
				})
				s.Launch(func(ctx context.Context, s *Scope) {
					for i := 0; i < n/4; i++ {
						Receive(ctx, ch)
					}
				})
			}
		})
	})
}
