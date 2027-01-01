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

// NewLazyUnsynchronized (LazyThreadSafetyMode.NONE) computes once, keeps the value and retries after a panic, as the locked one does.
func TestLazyUnsynchronized(t *testing.T) {
	tests := []struct {
		name string
		make func(init func() int) *Lazy[int]
	}{
		{"NewLazy", NewLazy[int]},
		{"NewLazyUnsynchronized", NewLazyUnsynchronized[int]},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			calls := 0
			l := tt.make(func() int {
				calls++
				if calls == 1 {
					panic("first try fails")
				}
				return calls * 10
			})
			if calls != 0 {
				t.Fatalf("initialiser ran before the first Get: %d calls", calls)
			}
			func() {
				defer func() {
					if recover() == nil {
						t.Fatal("first Get did not panic")
					}
				}()
				l.Get()
			}()
			for i := 0; i < 3; i++ {
				if got := l.Get(); got != 20 {
					t.Fatalf("Get #%d = %d, want 20", i, got)
				}
			}
			if calls != 2 {
				t.Fatalf("initialiser ran %d times, want 2 (one failed, one computed)", calls)
			}
		})
	}
}

// The unsynchronised Lazy takes no lock: Get runs while the mutex is held by someone else (it would deadlock otherwise).
func TestLazyUnsynchronizedHasNoLock(t *testing.T) {
	tests := []struct {
		name   string
		make   func(init func() int) *Lazy[int]
		locked bool
	}{
		{"NewLazy waits for the lock", NewLazy[int], true},
		{"NewLazyUnsynchronized does not", NewLazyUnsynchronized[int], false},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			l := tt.make(func() int { return 5 })
			l.mu.Lock()
			done := make(chan int, 1)
			go func() { done <- l.Get() }()
			if tt.locked {
				select {
				case <-done:
					t.Fatal("Get did not wait for the lock")
				default:
				}
				l.mu.Unlock()
				if got := <-done; got != 5 {
					t.Fatalf("Get = %d, want 5", got)
				}
				return
			}
			if got := <-done; got != 5 {
				t.Fatalf("Get = %d, want 5", got)
			}
			l.mu.Unlock()
		})
	}
}

// The modes of kotlin.LazyThreadSafetyMode keep Kotlin's ordinals, and each entry is its own value (S3-28); its text is its name.
func TestLazyThreadSafetyModeOrdinals(t *testing.T) {
	cases := []struct {
		name string
		mode LazyThreadSafetyMode
		want int
	}{
		{"SYNCHRONIZED", LazyThreadSafetyModeSynchronized, 0},
		{"PUBLICATION", LazyThreadSafetyModePublication, 1},
		{"NONE", LazyThreadSafetyModeNone, 2},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			if int(c.mode) != c.want {
				t.Fatalf("ordinal = %d, want %d", c.mode, c.want)
			}
			if got := c.mode.String(); got != c.name {
				t.Fatalf("String() = %q, want %q", got, c.name)
			}
		})
	}
}

// The state and the text of a Lazy (P-874): neither runs the initialiser, and a view has those of its source.
func TestLazyText(t *testing.T) {
	const unset = "Lazy value not initialized yet."
	l := NewLazy(func() *Pair[int, float64] { return &Pair[int, float64]{First: 1, Second: 2.0} })
	v := NewLazyView(l, func() any { return l.Get() })
	check := func(initialized bool, want string) {
		t.Helper()
		if l.IsInitialized() != initialized || v.IsInitialized() != initialized {
			t.Fatalf("IsInitialized = %v, %v, want %v", l.IsInitialized(), v.IsInitialized(), initialized)
		}
		if l.String() != want || ToString(v) != want {
			t.Fatalf("text = %q, %q, want %q", l.String(), ToString(v), want)
		}
	}
	check(false, unset)
	if v.Get() != any(l.Get()) {
		t.Fatal("the view has another value")
	}
	check(true, "(1, 2.0)")
	null := NewLazy(func() []int { return nil })
	null.Get()
	if got := null.String(); got != "null" {
		t.Fatalf("text of a null list = %q", got)
	}
}

// The text may be asked for while the initialiser runs, also by the initialiser itself.
func TestLazyTextWhileRunning(t *testing.T) {
	var l *Lazy[string]
	l = NewLazy(func() string { return l.String() })
	if got := l.Get(); got != "Lazy value not initialized yet." {
		t.Fatalf("got %q", got)
	}
}

func BenchmarkLazyGet(b *testing.B) {
	l := NewLazy(func() int { return 1 })
	sum := 0
	for b.Loop() {
		sum += l.Get()
	}
	_ = sum
}

// LazyOf has its value from the start, also a nil one; its state is in the two fields that the debugger view reads (P-878).
func TestLazyOf(t *testing.T) {
	l := LazyOf(3)
	if !l.IsInitialized() || l.Get() != 3 || l.String() != "3" {
		t.Errorf("LazyOf(3): initialized %v, value %d, text %q", l.IsInitialized(), l.Get(), l.String())
	}
	if l.done != 1 || l.value != 3 {
		t.Errorf("fields: done %d, value %d", l.done, l.value)
	}
	if n := LazyOf[*string](nil); !n.IsInitialized() || n.Get() != nil || n.String() != "null" {
		t.Errorf("LazyOf(nil): initialized %v, text %q", n.IsInitialized(), n.String())
	}
	if w := NewLazyView(l, func() any { return l.Get() }); !w.IsInitialized() || w.Get() != 3 || w.String() != "3" {
		t.Errorf("a view: initialized %v, text %q", w.IsInitialized(), w.String())
	}
}
