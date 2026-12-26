package rt

import (
	"fmt"
	"math"
	"slices"
	"testing"
)

type color int

func (c color) String() string { return [...]string{"RED", "GREEN"}[c] }

type node struct{ id int }

// mustPanic runs f and reports the value it panicked with ("" when it did not).
func mustPanic(f func()) (msg string) {
	defer func() {
		if r := recover(); r != nil {
			msg = fmt.Sprint(r)
		}
	}()
	f()
	return ""
}

func TestPtrAndDeref(t *testing.T) {
	tests := []struct {
		name string
		got  func() any
		want any
	}{
		{"int", func() any { return Deref(Ptr(41)) + 1 }, 42},
		{"string", func() any { return Deref(Ptr("kt")) }, "kt"},
		{"float", func() any { return Deref(Ptr(1.5)) }, 1.5},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := tc.got(); got != tc.want {
				t.Fatalf("got %v, want %v", got, tc.want)
			}
		})
	}
}

func TestPtrBoxesAreIndependent(t *testing.T) {
	x := 5
	a := Ptr(x)
	x = 6
	if *a != 5 {
		t.Fatalf("the box follows the variable: %d", *a)
	}
}

func TestNPE(t *testing.T) {
	var none *int
	var none2 *node
	tests := []struct {
		name string
		f    func()
	}{
		{"NPE", func() { NPE() }},
		{"Deref of nil", func() { Deref(none) }},
		{"NotNil of nil pointer", func() { NotNil(none2) }},
		{"NotNil of nil interface", func() { NotNil[fmt.Stringer](nil) }},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := mustPanic(tc.f); got != "NullPointerException" {
				t.Fatalf("panic = %q, want NullPointerException", got)
			}
		})
	}
	n := &node{}
	if NotNil(n) != n {
		t.Fatal("NotNil changed its operand")
	}
}

// P-331 (MK-23): the typed forms of NotNil for a slice, a map and a pointer: the same NullPointerException for nil, the operand itself otherwise (an empty
// slice or map is a value), and no allocation (NotNil converts a slice to an `any`, which copies its header to the heap).
func TestNotNilTyped(t *testing.T) {
	var noBytes []int8
	var noMap map[string]int
	var noList *[]int
	tests := []struct {
		name string
		f    func()
		npe  bool
	}{
		{"nil slice", func() { NotNilSlice(noBytes) }, true},
		{"empty slice", func() { NotNilSlice([]int8{}) }, false},
		{"slice", func() { NotNilSlice([]string{"a"}) }, false},
		{"nil map", func() { NotNilMap(noMap) }, true},
		{"empty map", func() { NotNilMap(map[string]struct{}{}) }, false},
		{"nil pointer", func() { NotNilPtr(noList) }, true},
		{"pointer", func() { NotNilPtr(&[]int{}) }, false},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			got := mustPanic(tc.f)
			if tc.npe && got != "NullPointerException" || !tc.npe && got != "" {
				t.Fatalf("panic = %q, want NullPointerException: %v", got, tc.npe)
			}
		})
	}
	xs := []int{1, 2}
	if got := NotNilSlice(xs); &got[0] != &xs[0] || len(got) != 2 {
		t.Fatal("NotNilSlice changed its operand")
	}
	m := map[string]int{"k": 1}
	if NotNilMap(m)["k"] != 1 {
		t.Fatal("NotNilMap changed its operand")
	}
	p := &[]int{3}
	if NotNilPtr(p) != p {
		t.Fatal("NotNilPtr changed its operand")
	}
}

var notNilSink []int8

func TestNotNilTypedDoesNotAllocate(t *testing.T) {
	bs := []int8{1, 2, 3}
	if n := testing.AllocsPerRun(100, func() { notNilSink = NotNilSlice(bs) }); n != 0 {
		t.Fatalf("NotNilSlice: %v allocations, want 0", n)
	}
	if n := testing.AllocsPerRun(100, func() { m := map[int]int{1: 1}; _ = NotNilMap(m)[1] }); n != 0 {
		t.Fatalf("NotNilMap of a local map: %v allocations, want 0", n)
	}
	if n := testing.AllocsPerRun(100, func() { l := &[]int{}; _ = len(*NotNilPtr(l)) }); n != 0 {
		t.Fatalf("NotNilPtr of a local list: %v allocations, want 0", n)
	}
}

// byEquals stands for a value class whose Go == is not Kotlin's equals (P-327): a slice inside, compared by its elements.
type byEquals struct{ xs []int }

func (b byEquals) Equals(other any) bool {
	o, ok := other.(byEquals)
	return ok && slices.Equal(b.xs, o.xs)
}

func TestEquality(t *testing.T) {
	tests := []struct {
		name string
		got  bool
		want bool
	}{
		{"both null", EqPtr[int](nil, nil), true},
		{"null and value", EqPtr(nil, Ptr(1)), false},
		{"value and null", EqPtr(Ptr(1), nil), false},
		{"equal values in different boxes", EqPtr(Ptr(3), Ptr(3)), true},
		{"different values", EqPtr(Ptr(3), Ptr(4)), false},
		{"box and equal value", EqVal(Ptr("a"), "a"), true},
		{"box and other value", EqVal(Ptr("a"), "b"), false},
		{"null and value", EqVal[int](nil, 0), false},
		{"enum box", EqVal(Ptr(color(1)), color(1)), true},
		{"NaN box and NaN", EqValDouble(Ptr(math.NaN()), math.NaN()), true},
		{"zeros of two signs", EqValDouble(Ptr(0.0), math.Copysign(0, -1)), false},
		{"box and equal Double", EqValDouble(Ptr(1.5), 1.5), true},
		{"null and Double", EqValDouble(nil, 0), false},
		{"NaN box and NaN, Float", EqValFloat(Ptr(float32(math.NaN())), float32(math.NaN())), true},
		{"null and Float", EqValFloat(nil, 0), false},
		{"Equals: both null", EqPtrEquals[byEquals](nil, nil), true},
		{"Equals: null and value", EqPtrEquals(nil, Ptr(byEquals{[]int{1}})), false},
		{"Equals: value and null", EqPtrEquals(Ptr(byEquals{[]int{1}}), nil), false},
		{"Equals: equal contents in different boxes", EqPtrEquals(Ptr(byEquals{[]int{1, 2}}), Ptr(byEquals{[]int{1, 2}})), true},
		{"Equals: different contents", EqPtrEquals(Ptr(byEquals{[]int{1}}), Ptr(byEquals{[]int{2}})), false},
		{"Equals: box and equal value", EqValEquals(Ptr(byEquals{[]int{3}}), byEquals{[]int{3}}), true},
		{"Equals: null and value", EqValEquals[byEquals](nil, byEquals{}), false},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if tc.got != tc.want {
				t.Fatalf("got %v, want %v", tc.got, tc.want)
			}
		})
	}
}

// strPtrErr is a struct with a pointer-receiver Error, as *fs.PathError is.
type strPtrErr struct{ op string }

func (e *strPtrErr) Error() string { return "op " + e.op }

func TestStrAny(t *testing.T) {
	var nilIface fmt.Stringer
	tests := []struct {
		name string
		got  string
		want string
	}{
		{"nil interface", StrAny(nilIface), "null"},
		{"non-nil interface prints what fmt prints", StrAny(color(1)), "GREEN"},
		{"nil any", StrAny(nil), "null"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if tc.got != tc.want {
				t.Fatalf("got %q, want %q", tc.got, tc.want)
			}
		})
	}
}

func TestStrPtr(t *testing.T) {
	var noErr *strPtrErr
	pe := &strPtrErr{op: "open"}
	tests := []struct {
		name string
		got  string
		want string
	}{
		{"null struct pointer", StrPtr(noErr), "null"},
		{"struct pointer prints what fmt prints for it (its Error)", StrPtr(pe), "op open"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if tc.got != tc.want {
				t.Fatalf("got %q, want %q", tc.got, tc.want)
			}
		})
	}
}

func TestStr(t *testing.T) {
	var noInt *int
	var noDouble *float64
	var noFloat *float32
	var noChar *rune
	var noColor *color
	f32, d, r, c := float32(2), 5.0, 'x', color(1)
	tests := []struct {
		name string
		got  string
		want string
	}{
		{"int", Str(Ptr(7)), "7"},
		{"null int", Str(noInt), "null"},
		{"bool", Str(Ptr(true)), "true"},
		{"string", Str(Ptr("s")), "s"},
		{"enum prints its entry", Str(&c), "GREEN"},
		{"null enum", Str(noColor), "null"},
		{"double", StrDouble(&d), "5.0"},
		{"null double", StrDouble(noDouble), "null"},
		{"float", StrFloat(&f32), "2.0"},
		{"null float", StrFloat(noFloat), "null"},
		{"char", StrChar(&r), "x"},
		{"null char", StrChar(noChar), "null"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if tc.got != tc.want {
				t.Fatalf("got %q, want %q", tc.got, tc.want)
			}
		})
	}
}

func TestLookup(t *testing.T) {
	m := map[string]int{"a": 1, "z": 0}
	tests := []struct {
		key  string
		want *int
	}{
		{"a", Ptr(1)},
		{"z", Ptr(0)}, // a present zero is not null
		{"q", nil},
	}
	for _, tc := range tests {
		t.Run(tc.key, func(t *testing.T) {
			if got := Lookup(m, tc.key); !EqPtr(got, tc.want) {
				t.Fatalf("Lookup(%q) = %v, want %v", tc.key, got, tc.want)
			}
		})
	}
}

func TestErase(t *testing.T) {
	n := 7
	var nilPtr *int
	var nilShape *struct{}
	cases := []struct {
		name string
		got  any
		want any
	}{
		{"int", Erase(3), 3},
		{"string", Erase("a"), "a"},
		{"box", Erase(&n), 7},
		{"nil box", Erase(nilPtr), nil},
		{"typed nil", Erase(nilShape), nil},
		{"nil any", Erase[any](nil), nil},
		{"opt", Erase(Some(3)), 3},
		{"opt none", Erase(None[int]()), nil},
		{"opt of a box", Erase(Some(&n)), 7},
		{"opt of a typed nil", Erase(Some(nilShape)), nil},
		// P-343: a nil slice or map is the null of a `T` instantiated by a nullable collection or array
		{"nil slice", Erase([]int(nil)), nil},
		{"nil map", Erase(map[string]int(nil)), nil},
		{"nil set", Erase(map[string]struct{}(nil)), nil},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if tc.got != tc.want {
				t.Fatalf("got %#v, want %#v", tc.got, tc.want)
			}
		})
	}
}

// Erase of the box of a value class whose value is no Go scalar (`Ids?` of `value class Ids(val xs: List<Int>)`, a `*testIds`) is the value too (P-228,
// Q579), so that `t is Ids` holds for a `T = Ids?`; a pointer to an unnamed slice (no box of Kotlin) and a class stay what they are.
func TestEraseValueClassBox(t *testing.T) {
	ids := testIds{1, 2}
	m := testMap{"a": 1}
	plain := []int{1}
	var nilIds *testIds
	cases := []struct {
		name     string
		got      any
		wantType string
	}{
		{"box of a list value class", Erase(&ids), "testIds"},
		{"box of a map value class", Erase(&m), "testMap"},
		{"nil box of a list value class", Erase(nilIds), "nil"},
		{"opt of a box of a list value class", Erase(Some(&ids)), "testIds"},
		{"pointer to an unnamed slice", Erase(&plain), "*[]int"},
		{"class", Erase(&tile{1}), "*tile"},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			got := "other"
			switch tc.got.(type) {
			case nil:
				got = "nil"
			case testIds:
				got = "testIds"
			case testMap:
				got = "testMap"
			case *[]int:
				got = "*[]int"
			case *tile:
				got = "*tile"
			}
			if got != tc.wantType {
				t.Fatalf("holds %T, want %s", tc.got, tc.wantType)
			}
		})
	}
}

type areaer interface{ area() int }

type tile struct{ side int }

func (s *tile) area() int { return s.side * s.side }

func TestNonNil(t *testing.T) {
	var nilShape areaer
	var nilSquare *tile
	var nilFunc func() int
	var nilChan chan int
	var nilSlice []int
	var nilMap map[string]int
	tests := []struct {
		name  string
		f     func()
		panic string
	}{
		{"pointer", func() { NonNil(&tile{2}, "pkg.New") }, ""},
		{"interface", func() { NonNil[areaer](&tile{2}, "pkg.Shape") }, ""},
		{"func", func() { NonNil(func() int { return 1 }, "pkg.Option") }, ""},
		{"value", func() { NonNil(0, "pkg.Zero") }, ""},
		{"nil slice is a value", func() { NonNil(nilSlice, "pkg.Slice") }, ""},
		{"nil map is a value", func() { NonNil(nilMap, "pkg.Map") }, ""},
		{"nil interface", func() { NonNil(nilShape, "pkg.Background") }, "NullPointerException: pkg.Background returned nil where its binding declares a non-null result"},
		{"typed nil in an interface", func() { NonNil[areaer](nilSquare, "pkg.Shape") }, "NullPointerException: pkg.Shape returned nil where its binding declares a non-null result"},
		{"nil pointer", func() { NonNil(nilSquare, "pkg.Open") }, "NullPointerException: pkg.Open returned nil where its binding declares a non-null result"},
		{"nil func", func() { NonNil(nilFunc, "pkg.WithWidth") }, "NullPointerException: pkg.WithWidth returned nil where its binding declares a non-null result"},
		{"nil chan", func() { NonNil(nilChan, "pkg.After") }, "NullPointerException: pkg.After returned nil where its binding declares a non-null result"},
		{"results", func() { NonNilResults("pkg.WithCancel", &tile{1}, func() {}) }, ""},
		{"second result nil", func() { NonNilResults("pkg.WithCancel", &tile{1}, nilFunc) }, "NullPointerException: pkg.WithCancel returned nil where its binding declares a non-null result"},
		{"elements", func() { NonNil([]areaer{&tile{1}, &tile{2}}, "os.ReadDir") }, ""},
		{"empty elements", func() { NonNil([]areaer{}, "os.ReadDir") }, ""},
		{"nil slice of interfaces is a value", func() { NonNil([]areaer(nil), "os.ReadDir") }, ""},
		{"slice of values", func() { NonNil([]int{0, 0}, "pkg.Ints") }, ""},
		{"nil interface element", func() { NonNil([]areaer{&tile{1}, nil}, "os.ReadDir") }, "NullPointerException: os.ReadDir returned a nil element where its binding declares non-null elements"},
		{"typed nil element", func() { NonNil([]areaer{nilSquare}, "fs.ReadDir") }, "NullPointerException: fs.ReadDir returned a nil element where its binding declares non-null elements"},
		{"nil pointer element", func() { NonNil([]*tile{nil}, "pkg.Tiles") }, "NullPointerException: pkg.Tiles returned a nil element where its binding declares non-null elements"},
		{"results with a nil element", func() { NonNilResults("pkg.Pair", &tile{1}, []areaer{nil}) }, "NullPointerException: pkg.Pair returned a nil element where its binding declares non-null elements"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := mustPanic(tc.f); got != tc.panic {
				t.Fatalf("got panic %q, want %q", got, tc.panic)
			}
		})
	}
}

// P-343: Erase of a slice or map that is not nil is the collection itself, also an empty one (an empty list is no null).
func TestEraseCollection(t *testing.T) {
	cases := []struct {
		name     string
		got      any
		wantType string
	}{
		{"empty slice", Erase([]int{}), "[]int"},
		{"slice", Erase([]string{"a"}), "[]string"},
		{"empty map", Erase(map[string]int{}), "map[string]int"},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if tc.got == nil {
				t.Fatal("got nil")
			}
			if typ := fmt.Sprintf("%T", tc.got); typ != tc.wantType {
				t.Fatalf("type %s, want %s", typ, tc.wantType)
			}
		})
	}
}

// TestStrValueTypes pins the Str helpers of the value types that convert directly (P-356): the text is what Kotlin prints, and a nil pointer is "null".
func TestStrValueTypes(t *testing.T) {
	var (
		noInt    *int
		noLong   *int64
		noShort  *int16
		noByte   *int8
		noUInt   *uint
		noULong  *uint64
		noUShort *uint16
		noUByte  *uint8
		noBool   *bool
		noString *string
	)
	i, l, s, b := 1000, int64(-1<<40), int16(-7), int8(-128)
	ui, ul, us, ub := uint(4000000000), ^uint64(0), uint16(65535), uint8(255)
	bo, str := false, ""
	tests := []struct {
		name string
		got  string
		want string
	}{
		{"int", StrInt(&i), "1000"},
		{"int zero", StrInt(Ptr(0)), "0"},
		{"null int", StrInt(noInt), "null"},
		{"long", StrLong(&l), "-1099511627776"},
		{"null long", StrLong(noLong), "null"},
		{"short", StrShort(&s), "-7"},
		{"null short", StrShort(noShort), "null"},
		{"byte", StrByte(&b), "-128"},
		{"null byte", StrByte(noByte), "null"},
		{"uint", StrUInt(&ui), "4000000000"},
		{"null uint", StrUInt(noUInt), "null"},
		{"ulong", StrULong(&ul), "18446744073709551615"},
		{"null ulong", StrULong(noULong), "null"},
		{"ushort", StrUShort(&us), "65535"},
		{"null ushort", StrUShort(noUShort), "null"},
		{"ubyte", StrUByte(&ub), "255"},
		{"null ubyte", StrUByte(noUByte), "null"},
		{"bool", StrBool(&bo), "false"},
		{"null bool", StrBool(noBool), "null"},
		{"string", StrString(&str), ""},
		{"string text", StrString(Ptr("kt")), "kt"},
		{"null string", StrString(noString), "null"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if tc.got != tc.want {
				t.Fatalf("got %q, want %q", tc.got, tc.want)
			}
		})
	}
}

var strSink string

// TestStrValueTypesAllocs: a string is returned as it is, and an int costs only the string it returns (its box, which fmt.Sprint made, is gone).
func TestStrValueTypesAllocs(t *testing.T) {
	n := 1000
	str := "kotlin"
	tests := []struct {
		name string
		f    func()
		want float64
	}{
		{"string", func() { strSink = StrString(&str) }, 0},
		{"int above 255", func() { strSink = StrInt(&n) }, 1},
		{"Str of an int above 255 boxes it", func() { strSink = Str(&n) }, 2},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := testing.AllocsPerRun(100, tc.f); got != tc.want {
				t.Fatalf("allocs per run = %v, want %v", got, tc.want)
			}
		})
	}
}

type nodeIface interface{ id() int }
type nodeImpl struct{ n int }

func (n *nodeImpl) id() int { return n.n }

// P-371: NotNilIface of a Kotlin interface value: the value itself, NullPointerException for the nil interface, no allocation.
func TestNotNilIface(t *testing.T) {
	var none nodeIface
	if got := mustPanic(func() { NotNilIface(none) }); got != "NullPointerException" {
		t.Fatalf("panic = %q, want NullPointerException", got)
	}
	n := nodeIface(&nodeImpl{n: 7})
	if got := NotNilIface(n); got != n || got.id() != 7 {
		t.Fatal("NotNilIface changed its operand")
	}
	var sink int
	if a := testing.AllocsPerRun(100, func() { sink += NotNilIface(n).id() }); a != 0 {
		t.Fatalf("NotNilIface: %v allocations, want 0", a)
	}
	// the typed nil of a Go value is the job of NotNil, which stays for interfaces that come from Go
	var typedNil *nodeImpl
	if got := mustPanic(func() { NotNil(nodeIface(typedNil)) }); got != "NullPointerException" {
		t.Fatalf("NotNil of a typed nil: panic = %q", got)
	}
}
