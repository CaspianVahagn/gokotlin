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

func TestNullableCasts(t *testing.T) {
	type cls struct{}
	c := &cls{}
	tests := []struct {
		name string
		got  any
		want any
	}{
		{"IsOrNil of nil", IsOrNil[int](nil), true},
		{"IsOrNil of a value", IsOrNil[int](3), true},
		{"IsOrNil of another type", IsOrNil[int]("s"), false},
		{"AsOrNilCast of nil", AsOrNilCast[*cls](nil, "cls"), (*cls)(nil)},
		{"AsOrNilCast of a value", AsOrNilCast[*cls](c, "cls"), c},
		{"AsPtrOrNilCast of nil", AsPtrOrNilCast[int](nil, "kotlin.Int"), (*int)(nil)},
		{"AsPtrOrNilCast of a value", *AsPtrOrNilCast[int](4, "kotlin.Int"), 4},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			if tt.got != tt.want {
				t.Fatalf("got %v, want %v", tt.got, tt.want)
			}
		})
	}
	if r := recovered(func() { AsOrNilCast[*cls]("s", "cls") }); r == nil {
		t.Fatal("a value of another type must be a ClassCastException")
	}
}

func TestAsList(t *testing.T) {
	ints := []int{1, 2}
	box := &[]int{3}
	tests := []struct {
		name  string
		f     func() []int
		want  []int
		panic string
	}{
		{"slice", func() []int { return AsList[int](ints, "List") }, ints, ""},
		{"box of a MutableList", func() []int { return AsList[int](box, "List") }, *box, ""},
		{"other element type", func() []int { return AsList[int]([]string{"a"}, "List") }, nil, "ClassCastException: []string cannot be cast to List"},
		{"map", func() []int { return AsList[int](map[string]int{}, "List") }, nil, "ClassCastException: map[string]int cannot be cast to List"},
		{"Iterable of a list", func() []int { return AsList[int](SliceIterable[int](ints), "List") }, ints, ""},
		{"Iterable of a MutableList", func() []int { return AsList[int](PtrIterable(box), "List") }, *box, ""},
		{"Iterable of other elements", func() []int { return AsList[int](SliceIterable[string]{"a"}, "List") }, nil, "ClassCastException: rt.SliceIterable[string] cannot be cast to List"},
		{"safe Iterable", func() []int { return AsListOrNil[int](SliceIterable[int](ints)) }, ints, ""},
		{"nullable Iterable", func() []int { return AsListOrNilCast[int](SliceIterable[int](ints), "List") }, ints, ""},
		{"null", func() []int { return AsList[int](nil, "List") }, nil, "NullPointerException: null cannot be cast to non-null type List"},
		{"nil box", func() []int { return AsList[int]((*[]int)(nil), "List") }, nil, "NullPointerException: null cannot be cast to non-null type List"},
		{"safe slice", func() []int { return AsListOrNil[int](ints) }, ints, ""},
		{"safe box", func() []int { return AsListOrNil[int](box) }, *box, ""},
		{"safe mismatch", func() []int { return AsListOrNil[int]("s") }, nil, ""},
		{"safe nil box", func() []int { return AsListOrNil[int]((*[]int)(nil)) }, nil, ""},
		{"nullable null", func() []int { return AsListOrNilCast[int](nil, "List") }, nil, ""},
		{"nullable nil box", func() []int { return AsListOrNilCast[int]((*[]int)(nil), "List") }, nil, ""},
		{"nullable box", func() []int { return AsListOrNilCast[int](box, "List") }, *box, ""},
		{"nullable mismatch", func() []int { return AsListOrNilCast[int](3, "List") }, nil, "ClassCastException: int cannot be cast to List"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			var got []int
			if p := mustPanicWith(func() { got = tc.f() }); p != tc.panic {
				t.Fatalf("panic %q, want %q", p, tc.panic)
			}
			if fmt.Sprint(got) != fmt.Sprint(tc.want) || (got == nil) != (tc.want == nil) {
				t.Fatalf("got %v, want %v", got, tc.want)
			}
		})
	}
}

type structMsg struct{ N int }

func TestStructOf(t *testing.T) {
	v := structMsg{1}
	p := &structMsg{2}
	var nilp *structMsg
	tests := []struct {
		name string
		x    any
		ok   bool
		n    int
	}{
		{"value", v, true, 1},
		{"pointer", p, true, 2},
		{"nil pointer", nilp, false, 0},
		{"nil", nil, false, 0},
		{"other", "s", false, 0},
	}
	for _, tc := range tests {
		got, ok := StructOf[structMsg](tc.x)
		if ok != tc.ok || (ok && got.N != tc.n) {
			t.Errorf("%s: StructOf = %v, %v", tc.name, got, ok)
		}
		if IsStruct[structMsg](tc.x) != tc.ok {
			t.Errorf("%s: IsStruct", tc.name)
		}
		if (AsStructOrNil[structMsg](tc.x) != nil) != tc.ok {
			t.Errorf("%s: AsStructOrNil", tc.name)
		}
	}
	if StructPtr[structMsg](p) != p {
		t.Error("a pointer stays the same pointer")
	}
	defer func() {
		if recover() == nil {
			t.Error("AsStruct of a string did not panic")
		}
	}()
	AsStruct[structMsg]("s", "structMsg")
}

func TestStructOrNil(t *testing.T) {
	v := structMsg{1}
	p := &structMsg{2}
	tests := []struct {
		name  string
		x     any
		is    bool
		n     int // the N of the cast, 0 for nil
		fails string
	}{
		{"value", v, true, 1, ""},
		{"pointer", p, true, 2, ""},
		{"nil", nil, true, 0, ""},
		{"other", "s", false, 0, "ClassCastException: string cannot be cast to structMsg"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := IsStructOrNil[structMsg](tc.x); got != tc.is {
				t.Fatalf("IsStructOrNil = %v, want %v", got, tc.is)
			}
			var got *structMsg
			r := recovered(func() { got = AsStructOrNilCast[structMsg](tc.x, "structMsg") })
			if tc.fails != "" {
				th, ok := r.(Throwable)
				if !ok || th.Error() != tc.fails {
					t.Fatalf("AsStructOrNilCast panicked with %v, want %q", r, tc.fails)
				}
				return
			}
			if r != nil {
				t.Fatalf("AsStructOrNilCast panicked: %v", r)
			}
			if (got == nil) != (tc.n == 0) || (got != nil && got.N != tc.n) {
				t.Fatalf("AsStructOrNilCast = %v, want N %d", got, tc.n)
			}
		})
	}
}

type pName string

type pNames []int

func (n pNames) Len() int { return len(n) }

// P-582: a cast to a type parameter takes the value that an `any` holds where the type argument is a box (`String?` is a `*string`), and a MutableList as its List.
func TestAsParam(t *testing.T) {
	panics := func(f func()) (p bool) {
		defer func() { p = recover() != nil }()
		f()
		return false
	}
	s := AsParam[*string]("a", "T")
	if s == nil || *s != "a" {
		t.Fatalf("string as *string = %v", s)
	}
	if v := AsParam[*pName](pName("n"), "T"); v == nil || *v != "n" {
		t.Fatalf("value class as its box = %v", v)
	}
	if v := AsParam[*pNames](pNames{1}, "T"); v == nil || len(*v) != 1 {
		t.Fatalf("value class over a list as its box = %v", v)
	}
	if v := AsParam[[]int](&[]int{1, 2}, "T"); len(v) != 2 {
		t.Fatalf("MutableList as List = %v", v)
	}
	if AsParam[*string](nil, "T") != nil || AsParam[any](nil, "T") != nil || AsParam[[]int](nil, "T") != nil || AsParam[func()](nil, "T") != nil {
		t.Fatal("null is the nil of a type that has one")
	}
	for name, f := range map[string]func(){
		"null as Int":           func() { AsParam[int](nil, "T") },
		"another type":          func() { AsParam[*string](1, "T") },
		"a List as MutableList": func() { AsParam[*[]int]([]int{1}, "T") },
		"null as T : Any":       func() { AsView[*string](nil, "T") },
	} {
		if !panics(f) {
			t.Errorf("%s did not panic", name)
		}
	}
	if !IsView[*int](3) || IsView[*int]("a") || IsView[*int](nil) {
		t.Error("IsView of a box")
	}
	if v := AsOpt[*int](3); v.IsNull() || **v.Ptr() != 3 {
		t.Error("AsOpt of a box")
	}
	if v := AsOrNilCast[*int](3, "T"); v == nil || *v != 3 {
		t.Error("AsOrNilCast of a box")
	}
}

func TestOptCast(t *testing.T) {
	n := 1
	if Some(3).Cast() != 3 || OptNil(&n).Cast() != &n || None[*int]().Cast() != nil {
		t.Error("Cast of a value or of a T with a nil")
	}
	defer func() {
		if recover() == nil {
			t.Error("null as Int did not panic")
		}
	}()
	None[int]().Cast()
}
