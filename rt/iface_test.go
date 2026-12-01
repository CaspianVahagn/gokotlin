package rt

import "testing"

type shape interface{ Area() int }

type square struct{ side int }

func (s *square) Area() int { return s.side * s.side }

func TestIfaceOrNil(t *testing.T) {
	var none *square
	tests := []struct {
		name    string
		in      *square
		wantNil bool
	}{
		{"nil pointer becomes the nil interface", none, true},
		{"live pointer stays an interface value", &square{3}, false},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			got := IfaceOrNil[shape](tc.in)
			if (got == nil) != tc.wantNil {
				t.Fatalf("IfaceOrNil(%v) == nil is %v, want %v", tc.in, got == nil, tc.wantNil)
			}
			if !tc.wantNil && got.Area() != 9 {
				t.Fatalf("Area() = %d, want 9", got.Area())
			}
		})
	}
}
