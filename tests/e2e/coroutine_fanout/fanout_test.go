package fanout_test

import (
	"testing"

	"example.com/coroutine_fanout/gen/fanout"
)

// The Kotlin program runs a fan-out against an httptest server; `go test -race` is the gate for the goroutines behind it.
func TestFanOut(t *testing.T) {
	want := "fan-out: [shard-1, shard-2, shard-3]\n" +
		"slow shard: null, server saw: the client went away\n" +
		"failed: the shard answered 500\n" +
		"sibling request: the client went away"
	for i := 0; i < 3; i++ {
		if got := fanout.Report(); got != want {
			t.Fatalf("run %d: got\n%s\nwant\n%s", i, got, want)
		}
	}
}
