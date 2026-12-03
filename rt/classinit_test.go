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

func TestClassInitPanicIsExceptionInInitializerError(t *testing.T) {
	ci := ClassInit{Name: "Config"}
	n := 0
	boom := NewIllegalStateException(Ptr("boom"), nil)
	// the first use: ExceptionInInitializerError, the exception is its cause and there is no message
	first, ok := recovered(func() { ci.Run(func() { n++; panic(boom) }) }).(ExceptionInInitializerError)
	if !ok {
		t.Fatalf("the first use did not panic with ExceptionInInitializerError")
	}
	if first.Cause() != Throwable(boom) || first.Message() != nil {
		t.Errorf("cause = %v, message = %v; want the thrown exception and no message", first.Cause(), first.Message())
	}
	// every later use: NoClassDefFoundError, and the initialiser is not run again
	for range 2 {
		second, ok := recovered(func() { ci.Run(func() { n++ }) }).(NoClassDefFoundError)
		if !ok {
			t.Fatalf("a later use did not panic with NoClassDefFoundError")
		}
		if got, want := second.Error(), "NoClassDefFoundError: Could not initialize class Config"; got != want {
			t.Errorf("message = %q, want %q", got, want)
		}
	}
	if n != 1 {
		t.Errorf("the initialiser ran %d times, want 1", n)
	}
}

func TestClassInitErrorIsNotWrapped(t *testing.T) {
	var ci ClassInit
	e := NewNotImplementedErrorDefault()
	if got := recovered(func() { ci.Run(func() { panic(e) }) }); got != any(e) {
		t.Errorf("an Error of the initialiser was thrown as %v, want itself", got)
	}
	// a Go runtime error is the Kotlin exception of its kind, wrapped
	var ci2 ClassInit
	if _, ok := recovered(func() { ci2.Run(func() { var p *int; _ = *p }) }).(ExceptionInInitializerError); !ok {
		t.Errorf("a nil dereference in the initialiser is not an ExceptionInInitializerError")
	}
}

func TestClassInitConcurrentUseAfterFailure(t *testing.T) {
	// the goroutines that wait for a failing initialiser see NoClassDefFoundError, not a second run
	ci := ClassInit{Name: "C"}
	var runs atomic32
	var wg sync.WaitGroup
	results := make([]any, 6)
	for i := range results {
		wg.Add(1)
		go func() {
			defer wg.Done()
			results[i] = recovered(func() { ci.Run(func() { runs.add(); panic(NewIllegalStateException(nil, nil)) }) })
		}()
	}
	wg.Wait()
	first := 0
	for _, r := range results {
		switch r.(type) {
		case ExceptionInInitializerError:
			first++
		case NoClassDefFoundError:
		default:
			t.Errorf("a use panicked with %T", r)
		}
	}
	if first != 1 || runs.get() != 1 {
		t.Errorf("%d uses saw ExceptionInInitializerError and the initialiser ran %d times, want 1 and 1", first, runs.get())
	}
}

func TestClassInitSelfUseDuringFailingInitialiser(t *testing.T) {
	// the initialising goroutine that uses the class again is not blocked, and its failure is still the one of the initialiser
	var ci ClassInit
	var init func()
	init = func() {
		ci.Run(init)
		panic(NewIllegalStateException(nil, nil))
	}
	if _, ok := recovered(func() { ci.Run(init) }).(ExceptionInInitializerError); !ok {
		t.Errorf("the failing initialiser that used its own class did not give ExceptionInInitializerError")
	}
}

func BenchmarkClassInitInitialised(b *testing.B) {
	var ci ClassInit
	ci.Run(func() {})
	for range b.N {
		ci.Run(func() {})
	}
}

type atomic32 struct {
	mu sync.Mutex
	n  int
}

func (a *atomic32) add()     { a.mu.Lock(); a.n++; a.mu.Unlock() }
func (a *atomic32) get() int { a.mu.Lock(); defer a.mu.Unlock(); return a.n }
