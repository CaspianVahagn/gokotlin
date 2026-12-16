package rt

import (
	"io"
	"testing"
)

// P-345 (MK-34): the two ways a Kotlin call reaches the `write` of a Kotlin class that implements io.Writer through a Kotlin interface
// (`interface BufWriter : Writer`). Bridged (P-334): the caller converts and checks the error, the Go method runs the member under TryImpl
// (closure + defer). Direct: the Kotlin interface has the member's Kotlin twin `Write_`, which Kotlin callers call. The shapes are the generated ones.

type twinBufWriter interface {
	Write_(p []int8) int
	io.Writer
}

type twinBuf struct{ n int }

func (b *twinBuf) Write_(p []int8) int {
	b.n += len(p)
	return len(p)
}

func (b *twinBuf) Write(p []byte) (int, error) {
	return TryImpl(func() int {
		return b.Write_(Int8s(p))
	})
}

var _ twinBufWriter = (*twinBuf)(nil)

// the alternative of amendment P-329 (a deferred rt.CaughtValue with named results, no closure): still a defer and the conversions per call
type twinBufDeferred struct{ twinBuf }

func (b *twinBufDeferred) Write(p []byte) (_ int, err error) {
	defer CaughtValue(&err)
	return b.Write_(Int8s(p)), nil
}

//go:noinline
func twinBridged(w twinBufWriter, p []int8) int { return Must(w.Write(Bytes(p))) }

//go:noinline
func twinDirect(w twinBufWriter, p []int8) int { return w.Write_(p) }

var twinPayload = Int8s([]byte("hello world"))

func BenchmarkGoIfaceCallBridged(b *testing.B) {
	var w twinBufWriter = &twinBuf{}
	for range b.N {
		twinBridged(w, twinPayload)
	}
}

func BenchmarkGoIfaceCallDirect(b *testing.B) {
	var w twinBufWriter = &twinBuf{}
	for range b.N {
		twinDirect(w, twinPayload)
	}
}

func BenchmarkGoIfaceCallBridgedNoClosure(b *testing.B) {
	var w twinBufWriter = &twinBufDeferred{}
	for range b.N {
		twinBridged(w, twinPayload)
	}
}

// Neither form allocates: the closure of TryImpl stays on the stack, the twin is a plain interface call.
func TestGoIfaceTwinCallAllocatesNothing(t *testing.T) {
	var w twinBufWriter = &twinBuf{}
	tests := []struct {
		name string
		call func()
	}{
		{"bridged", func() { twinBridged(w, twinPayload) }},
		{"direct", func() { twinDirect(w, twinPayload) }},
	}
	for _, tt := range tests {
		if got := testing.AllocsPerRun(100, tt.call); got != 0 {
			t.Errorf("%s: %v allocs per call, want 0", tt.name, got)
		}
	}
}
