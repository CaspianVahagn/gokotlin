package rt

import (
	"sync"
	"testing"
)

func TestLazyGet(t *testing.T) {
	calls := 0
	l := NewLazy(func() int { calls++; return 42 })
	if calls != 0 {
		t.Fatalf("initialiser ran before the first Get: %d calls", calls)
	}
	for i := 0; i < 3; i++ {
		if got := l.Get(); got != 42 {
			t.Fatalf("Get #%d = %d, want 42", i, got)
		}
	}
	if calls != 1 {
		t.Fatalf("initialiser ran %d times, want once", calls)
	}
}

func TestLazyValueKinds(t *testing.T) {
	cases := []struct {
		name string
		get  func() any
		want any
	}{
		{"string", func() any { return NewLazy(func() string { return "ab" }).Get() }, "ab"},
		{"zero value is a value", func() any { return NewLazy(func() int { return 0 }).Get() }, 0},
		{"nil pointer is a value", func() any { return NewLazy(func() *int { return nil }).Get() }, (*int)(nil)},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			if got := c.get(); got != c.want {
				t.Fatalf("got %v, want %v", got, c.want)
			}
		})
	}
}

// A panicking initialiser leaves the Lazy unset: the next Get runs it again (Kotlin's retry), and the one after that keeps the value.
func TestLazyRetriesAfterPanic(t *testing.T) {
	calls := 0
	l := NewLazy(func() int {
		calls++
		if calls == 1 {
			panic("first try fails")
		}
		return calls * 10
	})
	func() {
		defer func() {
			if recover() == nil {
				t.Fatal("first Get did not panic")
			}
		}()
		l.Get()
	}()
	if got := l.Get(); got != 20 {
		t.Fatalf("Get after the failed one = %d, want 20", got)
	}
	if got := l.Get(); got != 20 || calls != 2 {
		t.Fatalf("Get keeps the value: got %d after %d calls, want 20 after 2", got, calls)
	}
}

// Concurrent readers see one computation and the same value (run with -race).
func TestLazyConcurrentGetComputesOnce(t *testing.T) {
	var mu sync.Mutex
	calls := 0
	l := NewLazy(func() int {
		mu.Lock()
		calls++
		mu.Unlock()
		return 7
	})
	var wg sync.WaitGroup
	results := make(chan int, 64)
	for i := 0; i < 64; i++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			results <- l.Get()
		}()
	}
	wg.Wait()
	close(results)
	for got := range results {
		if got != 7 {
			t.Fatalf("a concurrent Get returned %d, want 7", got)
		}
	}
	if calls != 1 {
		t.Fatalf("initialiser ran %d times, want once", calls)
	}
}
