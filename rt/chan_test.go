package rt

import "testing"

func TestRecvOk(t *testing.T) {
	ch := make(chan int, 2)
	ch <- 7
	close(ch)
	tests := []struct {
		name  string
		want  int
		wantK bool
	}{
		{"value", 7, true},
		{"closed", 0, false},
	}
	for _, tc := range tests {
		got := RecvOk(ch)
		if got.First != tc.want || got.Second != tc.wantK {
			t.Errorf("%s: got (%d, %v), want (%d, %v)", tc.name, got.First, got.Second, tc.want, tc.wantK)
		}
	}
}
