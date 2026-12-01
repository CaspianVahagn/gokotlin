package rt

import (
	"fmt"
	"testing"
)

type castShape struct{}

func TestCCE(t *testing.T) {
	tests := []struct {
		name     string
		from, to string
		want     string
	}{
		{"class", "*main.Dog", "Circle", "ClassCastException: *main.Dog cannot be cast to Circle"},
		{"primitive", "string", "kotlin.Int", "ClassCastException: string cannot be cast to kotlin.Int"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := CCE(tc.from, tc.to).Error(); got != tc.want {
				t.Fatalf("got %q, want %q", got, tc.want)
			}
		})
	}
}

// mustPanicWith runs f and returns what it panicked with as a string ("" when it did not panic).
func mustPanicWith(f func()) (msg string) {
	defer func() {
		if r := recover(); r != nil {
			msg = fmt.Sprint(r)
		}
	}()
	f()
	return ""
}

func TestAs(t *testing.T) {
	tests := []struct {
		name  string
		f     func()
		panic string
	}{
		{"int holds int", func() { _ = As[int](3, "kotlin.Int") }, ""},
		{"int64 is not int", func() { _ = As[int](int64(3), "kotlin.Int") }, "ClassCastException: int64 cannot be cast to kotlin.Int"},
		{"string holds string", func() { _ = As[string]("kt", "kotlin.String") }, ""},
		{"null", func() { _ = As[int](nil, "kotlin.Int") }, "NullPointerException: null cannot be cast to non-null type kotlin.Int"},
		{"struct pointer mismatch", func() { _ = As[*castShape]("x", "castShape") }, "ClassCastException: string cannot be cast to castShape"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := mustPanicWith(tc.f); got != tc.panic {
				t.Fatalf("panic %q, want %q", got, tc.panic)
			}
		})
	}
}

func TestAsOrNil(t *testing.T) {
	tests := []struct {
		name string
		x    any
		want any
	}{
		{"int", 3, 3},
		{"mismatch", int64(3), nil},
		{"nil", nil, nil},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			switch tc.want {
			case nil:
				if p := AsPtrOrNil[int](tc.x); p != nil {
					t.Fatalf("got %v, want nil", *p)
				}
			default:
				if p := AsPtrOrNil[int](tc.x); p == nil || *p != tc.want {
					t.Fatalf("got %v, want %v", p, tc.want)
				}
			}
		})
	}
}

func TestConst(t *testing.T) {
	tests := []struct {
		name string
		x    any
		r    bool
		want bool
	}{
		{"true answer", 1, true, true},
		{"false answer", "a", false, false},
		{"nil operand", nil, true, true},
		{"struct operand", castShape{}, false, false},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := Const(tc.x, tc.r); got != tc.want {
				t.Errorf("Const(%v, %v) = %v, want %v", tc.x, tc.r, got, tc.want)
			}
		})
	}
}
