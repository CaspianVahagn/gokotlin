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

type circle struct{ r int }

func (c *circle) Area() int { return 3 * c.r * c.r }

func TestIsAndAsOrNil(t *testing.T) {
	var nilShape shape
	tests := []struct {
		name   string
		in     shape
		isSq   bool
		isShp  bool
		asCirc bool
	}{
		{"square", &square{2}, true, true, false},
		{"circle", &circle{1}, false, true, true},
		{"nil interface is of no type", nilShape, false, false, false},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := Is[*square](tc.in); got != tc.isSq {
				t.Errorf("Is[*square] = %v, want %v", got, tc.isSq)
			}
			if got := Is[shape](tc.in); got != tc.isShp {
				t.Errorf("Is[shape] = %v, want %v", got, tc.isShp)
			}
			if got := AsOrNil[*circle](tc.in); (got != nil) != tc.asCirc {
				t.Errorf("AsOrNil[*circle] = %v, want non-nil %v", got, tc.asCirc)
			}
			if got := AsOrNil[shape](tc.in); (got != nil) != tc.isShp {
				t.Errorf("AsOrNil[shape] = %v, want non-nil %v", got, tc.isShp)
			}
		})
	}
}

func TestAnyOrNil(t *testing.T) {
	n := 5
	var none *int
	if got := AnyOrNil(&n); got != any(5) {
		t.Fatalf("AnyOrNil(&5) = %v, want the value 5", got)
	}
	if got := AnyOrNil(none); got != nil {
		t.Fatalf("AnyOrNil(nil) = %v, want nil", got)
	}
}

type pt struct{ n int }

func TestStructValue(t *testing.T) {
	if got := StructValue[any, pt](nil); got != nil {
		t.Fatalf("StructValue(nil) = %v, want the nil interface", got)
	}
	switch v := StructValue[any](&pt{3}).(type) {
	case pt:
		if v.n != 3 {
			t.Fatalf("n = %d", v.n)
		}
	default:
		t.Fatalf("StructValue gave %T, want pt", v)
	}
	got := WidenStructList[any]([]*pt{{1}, nil})
	if _, ok := got[0].(pt); !ok || got[1] != nil || len(got) != 2 {
		t.Fatalf("WidenStructList = %#v", got)
	}
	if WidenStructList[any, pt](nil) != nil {
		t.Fatal("nil list must stay nil")
	}
}
