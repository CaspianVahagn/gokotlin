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

func TestRecvOkPtr(t *testing.T) {
	type point struct{ X, Y int }
	ch := make(chan point, 2)
	ch <- point{1, 2}
	close(ch)
	tests := []struct {
		name  string
		want  point
		wantK bool
	}{
		{"value", point{1, 2}, true},
		{"closed", point{}, false},
	}
	for _, tc := range tests {
		got := RecvOkPtr(ch)
		if got.First == nil || *got.First != tc.want || got.Second != tc.wantK {
			t.Errorf("%s: got (%v, %v), want (%v, %v)", tc.name, got.First, got.Second, tc.want, tc.wantK)
		}
	}
}
