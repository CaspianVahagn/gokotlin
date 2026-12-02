package rt

import (
	"sync"
	"testing"
)

func TestClassInitRunsOnce(t *testing.T) {
	var ci ClassInit
	n := 0
	for range 3 {
		ci.Run(func() { n++ })
	}
	if n != 1 {
		t.Errorf("the initialiser ran %d times, want 1", n)
	}
}

func TestClassInitReentrant(t *testing.T) {
	// the initialiser uses the class again (a property that reads another one): Kotlin sees the half-initialised class, there is no deadlock
	var ci ClassInit
	var order []string
	var init func()
	init = func() {
		order = append(order, "start")
		ci.Run(init)
		order = append(order, "end")
	}
	ci.Run(init)
	if got := len(order); got != 2 || order[0] != "start" || order[1] != "end" {
		t.Errorf("order = %v, want [start end]", order)
	}
}

func TestClassInitConcurrentUsesWait(t *testing.T) {
	var ci ClassInit
	var runs atomic32
	value := 0
	var wg sync.WaitGroup
	for range 8 {
		wg.Add(1)
		go func() {
			defer wg.Done()
			ci.Run(func() { runs.add(); value = 42 })
			if value != 42 {
				t.Errorf("a use saw the class before its initialiser was done")
			}
		}()
	}
	wg.Wait()
	if runs.get() != 1 {
		t.Errorf("the initialiser ran %d times, want 1", runs.get())
	}
}

func TestClassInitPanicRetries(t *testing.T) {
	var ci ClassInit
	n := 0
	func() {
		defer func() { _ = recover() }()
		ci.Run(func() { n++; panic("boom") })
	}()
	ci.Run(func() { n++ })
	ci.Run(func() { n++ })
	if n != 2 {
		t.Errorf("ran %d times, want 2 (the panic left the class uninitialised, the retry finished it)", n)
	}
}

type atomic32 struct {
	mu sync.Mutex
	n  int
}

func (a *atomic32) add()     { a.mu.Lock(); a.n++; a.mu.Unlock() }
func (a *atomic32) get() int { a.mu.Lock(); defer a.mu.Unlock(); return a.n }
