package rt

import "testing"

func TestPairString(t *testing.T) {
	var nilStr *string
	cases := []struct {
		name string
		got  string
		want string
	}{
		{"ints", (&Pair[int, int]{First: 1, Second: 2}).String(), "(1, 2)"},
		{"mixed", (&Pair[string, float64]{First: "a", Second: 5}).String(), "(a, 5.0)"},
		{"null", (&Pair[*string, int]{First: nilStr, Second: 1}).String(), "(null, 1)"},
		{"nested", (&Pair[*Pair[int, int], bool]{First: &Pair[int, int]{First: 1, Second: 2}, Second: true}).String(), "((1, 2), true)"},
		{"triple", (&Triple[int, string, rune]{First: 1, Second: "b", Third: 'c'}).String(), "(1, b, c)"},
	}
	for _, c := range cases {
		if c.got != c.want {
			t.Errorf("%s: got %q, want %q", c.name, c.got, c.want)
		}
	}
}

func TestPairEquals(t *testing.T) {
	p := &Pair[int, string]{First: 1, Second: "x"}
	cases := []struct {
		name  string
		a, b  any
		equal bool
	}{
		{"same values", p, &Pair[int, string]{First: 1, Second: "x"}, true},
		{"other second", p, &Pair[int, string]{First: 1, Second: "y"}, false},
		{"other type", p, &Pair[int, int]{First: 1, Second: 1}, false},
		{"null", p, (*Pair[int, string])(nil), false},
		{"nested", &Pair[*Pair[int, int], int]{First: &Pair[int, int]{First: 1, Second: 2}}, &Pair[*Pair[int, int], int]{First: &Pair[int, int]{First: 1, Second: 2}}, true},
		{"triple", &Triple[int, int, int]{First: 1, Second: 2, Third: 3}, &Triple[int, int, int]{First: 1, Second: 2, Third: 3}, true},
		{"triple differs", &Triple[int, int, int]{First: 1, Second: 2, Third: 3}, &Triple[int, int, int]{First: 1, Second: 2, Third: 4}, false},
		// P-195: Kotlin's tuples compare by components whatever their type arguments
		{"widened copy", p, &Pair[any, any]{First: 1, Second: "x"}, true},
		{"widened copy, other way round", &Pair[any, any]{First: 1, Second: "x"}, p, true},
		{"widened copy with another component", p, &Pair[any, any]{First: 1, Second: "y"}, false},
		{"box and its value", &Pair[*int, string]{First: Ptr(5), Second: "five"}, &Pair[any, any]{First: 5, Second: "five"}, true},
		{"box and value types", &Pair[*int, string]{First: Ptr(5), Second: "five"}, &Pair[int, string]{First: 5, Second: "five"}, true},
		{"null boxes", &Pair[*int, string]{Second: "a"}, &Pair[any, any]{First: nil, Second: "a"}, true},
		{"null box and a value", &Pair[*int, string]{Second: "a"}, &Pair[any, any]{First: 0, Second: "a"}, false},
		{"Int and Long of the same value differ", &Pair[int, int]{First: 1, Second: 1}, &Pair[int64, int]{First: 1, Second: 1}, false},
		{"nested widened", &Pair[*Pair[int, string], int]{First: &Pair[int, string]{First: 1, Second: "a"}, Second: 2}, &Pair[any, any]{First: &Pair[any, any]{First: 1, Second: "a"}, Second: 2}, true},
		{"pair and triple", p, &Triple[int, string, int]{First: 1, Second: "x"}, false},
		{"pair and a nil pair of other type arguments", p, (*Pair[any, any])(nil), false},
		{"triple widened", &Triple[int, *int, string]{First: 1, Second: Ptr(2), Third: "c"}, &Triple[any, any, any]{First: 1, Second: 2, Third: "c"}, true},
		{"triple widened with another component", &Triple[int, *int, string]{First: 1, Second: Ptr(2), Third: "c"}, &Triple[any, any, any]{First: 1, Second: 3, Third: "c"}, false},
	}
	for _, c := range cases {
		if got := Equals(c.a, c.b); got != c.equal {
			t.Errorf("%s: Equals = %v, want %v", c.name, got, c.equal)
		}
	}
}

// Equal tuples of other type arguments hash equally (P-195): a box hashes as its value.
func TestPairHashCodeAcrossTypeArguments(t *testing.T) {
	cases := []struct {
		name string
		a, b Hasher
	}{
		{"box and its value", &Pair[*int, string]{First: Ptr(5), Second: "five"}, &Pair[any, any]{First: 5, Second: "five"}},
		{"box and value types", &Pair[*float64, *string]{First: Ptr(1.5), Second: Ptr("s")}, &Pair[float64, string]{First: 1.5, Second: "s"}},
		{"null box", &Pair[*int, string]{Second: "a"}, &Pair[any, any]{Second: "a"}},
		{"triple", &Triple[*int, *bool, int64]{First: Ptr(1), Second: Ptr(true), Third: 3}, &Triple[any, any, any]{First: 1, Second: true, Third: int64(3)}},
	}
	for _, c := range cases {
		if !Equals(c.a, c.b) {
			t.Errorf("%s: not equal", c.name)
		}
		if ha, hb := c.a.HashCode(), c.b.HashCode(); ha != hb {
			t.Errorf("%s: hash %d != %d", c.name, ha, hb)
		}
	}
	// Kotlin: Pair<Int?, String>(5, "five").hashCode() == 31 * 5 + "five".hashCode()
	if got, want := (&Pair[*int, string]{First: Ptr(5), Second: "five"}).HashCode(), HashCombine(5, HashString("five")); got != want {
		t.Errorf("hash of a box component = %d, want %d", got, want)
	}
}

func TestPairHashCode(t *testing.T) {
	// Kotlin: Pair(1, "a").hashCode() == 31 * 1 + "a".hashCode() == 31 + 97
	if got := (&Pair[int, string]{First: 1, Second: "a"}).HashCode(); got != 31+97 {
		t.Errorf("Pair hash = %d, want %d", got, 31+97)
	}
	a := &Pair[int, int]{First: 1, Second: 2}
	b := &Pair[int, int]{First: 1, Second: 2}
	if a.HashCode() != b.HashCode() {
		t.Errorf("equal pairs hash differently")
	}
	if got := (&Triple[int, int, int]{First: 1, Second: 2, Third: 3}).HashCode(); got != (31*1+2)*31+3 {
		t.Errorf("Triple hash = %d, want %d", got, (31*1+2)*31+3)
	}
}

// IsPair / IsTriple answer `x is Pair<*, *>` for any type arguments, and never for a nil value (S3-27).
func TestIsPairAndTriple(t *testing.T) {
	var nilPair *Pair[int, string]
	var nilTriple *Triple[int, int, int]
	cases := []struct {
		name   string
		v      any
		isPair bool
		isTrip bool
	}{
		{"Pair of ints", &Pair[int, int]{1, 2}, true, false},
		{"Pair of Any", &Pair[any, any]{nil, nil}, true, false},
		{"Triple", &Triple[int, int, int]{1, 2, 3}, false, true},
		{"nil interface", nil, false, false},
		{"typed nil Pair", nilPair, false, false},
		{"typed nil Triple", nilTriple, false, false},
		{"string", "x", false, false},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			if got := IsPair(c.v); got != c.isPair {
				t.Fatalf("IsPair = %v, want %v", got, c.isPair)
			}
			if got := IsTriple(c.v); got != c.isTrip {
				t.Fatalf("IsTriple = %v, want %v", got, c.isTrip)
			}
		})
	}
}

// WidenPair / WidenTriple copy a tuple of narrower type arguments into one of wider ones (Kotlin's covariance, S3-27): an interface
// element holds the value, and a nil element stays nil.
func TestWidenPair(t *testing.T) {
	dog := &testAnimalDog{}
	cases := []struct {
		name string
		got  *Pair[any, testAnimal]
		want *Pair[any, testAnimal]
	}{
		{"element copied", WidenPair[any, testAnimal](&Pair[int, *testAnimalDog]{1, dog}), &Pair[any, testAnimal]{1, dog}},
		{"nil pair", WidenPair[any, testAnimal]((*Pair[int, *testAnimalDog])(nil)), nil},
		{"nil element is a nil interface", WidenPair[any, testAnimal](&Pair[int, *testAnimalDog]{2, nil}), &Pair[any, testAnimal]{2, nil}},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			if c.got == nil || c.want == nil {
				if c.got != c.want {
					t.Fatalf("got %v, want %v", c.got, c.want)
				}
				return
			}
			if c.got.First != c.want.First || c.got.Second != c.want.Second {
				t.Fatalf("got (%v, %v), want (%v, %v)", c.got.First, c.got.Second, c.want.First, c.want.Second)
			}
		})
	}
}

func TestWidenTriple(t *testing.T) {
	got := WidenTriple[any, any, testAnimal](&Triple[int, string, *testAnimalDog]{1, "b", nil})
	if got.First != 1 || got.Second != "b" || got.Third != nil { // a nil element of a Triple is a nil interface
		t.Fatalf("got (%v, %v, %v)", got.First, got.Second, got.Third)
	}
}

// A component widened to its nullable form that is a box (`String` to `String?`, `Int` to `Int?`, ADR-0019) is a pointer to a copy of the value;
// a class (already a pointer) is the same pointer, and a nil component stays nil (P-190).
func TestWidenToBox(t *testing.T) {
	dog := &testAnimalDog{}
	type plan struct{ n int }
	p := &plan{1}
	pair := WidenPair[*plan, *string](&Pair[*plan, string]{nil, "refused"})
	if pair.First != nil || pair.Second == nil || *pair.Second != "refused" {
		t.Fatalf("Pair(null, \"refused\") as Pair<Plan?, String?>: got (%v, %v)", pair.First, pair.Second)
	}
	ints := []struct {
		name string
		got  *Pair[*int, *string]
		want [2]any // the values behind the boxes, nil for none
	}{
		{"Int and String boxed", WidenPair[*int, *string](&Pair[int, string]{3, "x"}), [2]any{3, "x"}},
		{"zero values boxed, not null", WidenPair[*int, *string](&Pair[int, string]{0, ""}), [2]any{0, ""}},
		{"a box stays the box", WidenPair[*int, *string](&Pair[*int, string]{nil, "y"}), [2]any{nil, "y"}},
	}
	for _, c := range ints {
		t.Run(c.name, func(t *testing.T) {
			var first, second any
			if c.got.First != nil {
				first = *c.got.First
			}
			if c.got.Second != nil {
				second = *c.got.Second
			}
			if first != c.want[0] || second != c.want[1] {
				t.Fatalf("got (%v, %v), want (%v, %v)", first, second, c.want[0], c.want[1])
			}
		})
	}
	src := &Triple[int, string, *plan]{1, "two", p}
	tri := WidenTriple[*int, *string, *plan](src)
	if *tri.First != 1 || *tri.Second != "two" || tri.Third != p {
		t.Fatalf("Triple(1, \"two\", plan) as Triple<Int?, String?, Plan?>: got (%v, %v, %v)", tri.First, tri.Second, tri.Third)
	}
	// the box is a copy: the tuples are immutable, but the widened one must not alias the narrow one's fields
	if any(tri.First) == any(&src.First) {
		t.Fatal("the box aliases the component of the source tuple")
	}
	// a class to an interface still asserts; a value with no Kotlin conversion still panics
	if got := Widen[testAnimal](dog); got != dog {
		t.Fatalf("Widen[testAnimal](dog) = %v", got)
	}
	defer func() {
		if recover() == nil {
			t.Fatal("Widen[*string](3) did not panic")
		}
	}()
	Widen[*string](3)
}

// Widen keeps a nil pointer as the nil interface of the wider type (S3-05).
func TestWidenNilPointerIsNilInterface(t *testing.T) {
	var p *testAnimalDog
	if Widen[testAnimal](p) != nil {
		t.Fatal("a typed nil pointer widened to an interface is not nil")
	}
}

type testAnimal interface{ Name() string }

type testAnimalDog struct{}

func (*testAnimalDog) Name() string { return "dog" }

type testLabel string

func (l testLabel) Name() string { return string(l) }

// testCounter has its method on the pointer only: its box is a testAnimal, its value is not.
type testCounter int

func (*testCounter) Name() string { return "counter" }

// A value widened to an interface (`Any`, an interface of the program) is what Kotlin holds there (P-222, Q569): the value of a box, the value of an
// Opt, nil for a typed nil or a null Opt; a class reference stays the pointer.
func TestWidenToInterface(t *testing.T) {
	n := 7
	s := "s"
	label := testLabel("l")
	counter := testCounter(1)
	dog := &testAnimalDog{}
	var nilDog *testAnimalDog
	var nilLabel *testLabel
	cases := []struct {
		name string
		got  any
		want any
	}{
		{"box of an Int as Any", Widen[any](&n), 7},
		{"box of a String as Any", Widen[any](&s), "s"},
		{"nil box as Any", Widen[any]((*int)(nil)), nil},
		{"value as Any", Widen[any](3), 3},
		{"class as Any", Widen[any](dog), dog},
		{"typed nil as Any", Widen[any](nilDog), nil},
		{"opt as Any", Widen[any](Some(3)), 3},
		{"opt of a box as Any", Widen[any](Some(&n)), 7},
		{"null opt as Any", Widen[any](None[int]()), nil},
		{"box of a value class as its interface", Widen[testAnimal](&label), label},
		{"nil box of a value class as its interface", Widen[testAnimal](nilLabel), nil},
		{"value class as its interface", Widen[testAnimal](label), label},
		{"opt of a value class as its interface", Widen[testAnimal](Some(label)), label},
		{"opt of a class as its interface", Widen[testAnimal](Some(dog)), dog},
		{"null opt as an interface", Widen[testAnimal](None[*testAnimalDog]()), nil},
		{"typed nil as an interface", Widen[testAnimal](nilDog), nil},
		{"pointer-only methods keep the pointer", Widen[testAnimal](&counter), &counter},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if tc.got != tc.want {
				t.Fatalf("got %#v, want %#v", tc.got, tc.want)
			}
		})
	}
	// a list widened to `List<Any>` holds the values, not the boxes
	got := WidenList[any]([]*int{&n, nil})
	if len(got) != 2 || got[0] != 7 || got[1] != nil {
		t.Fatalf("WidenList[any] of boxes: got %#v", got)
	}
	// the way back (the smart cast of an `Any?` variable to a type parameter): nil is the typed nil, a value goes into its box again
	if p := Widen[*int](any(7)); p == nil || *p != 7 {
		t.Fatalf("Widen[*int](7) = %v", p)
	}
	if p := Widen[*testLabel](any(label)); p == nil || *p != label {
		t.Fatalf("Widen[*testLabel](label) = %v", p)
	}
	if p := Widen[*testAnimalDog](nil); p != nil {
		t.Fatalf("Widen[*testAnimalDog](nil) = %v", p)
	}
}

// testIds is a value class whose value is no Go scalar (`value class Ids(val xs: List<Int>) : Named`), with its methods on the value (P-228).
type testIds []int

func (i testIds) Name() string { return "ids" }

// testFn is a value class over a function type; testMap one over a map.
type testFn func() int

func (f testFn) Name() string { return "fn" }

type testMap map[string]int

func (m testMap) Name() string { return "map" }

// The box of a value class whose value is no Go scalar (a slice, a map, a function) widened to an interface it implements is its value too (P-228, Q579),
// for Widen and so for WidenList; a box whose value has no methods (no value class) or does not implement the target stays the pointer.
func TestWidenNonScalarBox(t *testing.T) {
	ids := testIds{1, 2}
	fn := testFn(func() int { return 1 })
	m := testMap{"a": 1}
	plain := []int{1}
	var nilIds *testIds
	cases := []struct {
		name     string
		got      any
		wantNil  bool
		wantType string
	}{
		{"box of a list value class as its interface", Widen[testAnimal](&ids), false, "testIds"},
		{"box of a list value class as Any", Widen[any](&ids), false, "testIds"},
		{"nil box of a list value class as its interface", Widen[testAnimal](nilIds), true, ""},
		{"box of a function value class as its interface", Widen[testAnimal](&fn), false, "testFn"},
		{"box of a map value class as its interface", Widen[testAnimal](&m), false, "testMap"},
		{"opt of a box of a list value class", Widen[testAnimal](Some(&ids)), false, "testIds"},
		{"pointer to a slice without methods as Any stays the pointer", Widen[any](&plain), false, "*[]int"},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if (tc.got == nil) != tc.wantNil {
				t.Fatalf("got %#v, nil wanted: %v", tc.got, tc.wantNil)
			}
			if tc.wantNil {
				return
			}
			got := ""
			switch tc.got.(type) {
			case testIds:
				got = "testIds"
			case *testIds:
				got = "*testIds"
			case testFn:
				got = "testFn"
			case testMap:
				got = "testMap"
			case *[]int:
				got = "*[]int"
			}
			if got != tc.wantType {
				t.Fatalf("holds %T, want %s", tc.got, tc.wantType)
			}
		})
	}
	list := WidenList[testAnimal]([]*testIds{&ids, nil})
	if len(list) != 2 || list[1] != nil {
		t.Fatalf("WidenList[testAnimal] of boxes: got %#v", list)
	}
	if v, ok := list[0].(testIds); !ok || len(v) != 2 {
		t.Fatalf("WidenList[testAnimal] element 0 holds %T, want testIds", list[0])
	}
	// the way back (`rt.Widen[T](n)` of the interface variable): the value goes into its box again
	if p := Widen[*testIds](any(ids)); p == nil || len(*p) != 2 {
		t.Fatalf("Widen[*testIds](ids) = %v", p)
	}
}

var widenSink any

// BenchmarkWiden is the cost of rt.Widen on the forms it meets (P-222, P-228): a class pointer must stay cheap, it is every element of a widened list.
func BenchmarkWiden(b *testing.B) {
	dog := &testAnimalDog{}
	var nilDog *testAnimalDog
	n := 7
	label := testLabel("l")
	ids := testIds{1, 2}
	b.Run("class to interface", func(b *testing.B) {
		for b.Loop() {
			widenSink = Widen[testAnimal](dog)
		}
	})
	b.Run("class to Any", func(b *testing.B) {
		for b.Loop() {
			widenSink = Widen[any](dog)
		}
	})
	b.Run("typed nil to interface", func(b *testing.B) {
		for b.Loop() {
			widenSink = Widen[testAnimal](nilDog)
		}
	})
	b.Run("int to Any", func(b *testing.B) {
		for b.Loop() {
			widenSink = Widen[any](n)
		}
	})
	b.Run("box of an Int to Any", func(b *testing.B) {
		for b.Loop() {
			widenSink = Widen[any](&n)
		}
	})
	b.Run("box of a string value class to interface", func(b *testing.B) {
		for b.Loop() {
			widenSink = Widen[testAnimal](&label)
		}
	})
	b.Run("box of a list value class to interface", func(b *testing.B) {
		for b.Loop() {
			widenSink = Widen[testAnimal](&ids)
		}
	})
}

// TestTupleNullCollectionComponent (P-346): a component of a slice or map type that is nil is the null of a `Pair<List<Int>?, ...>`: it prints `null`,
// equals only null and hashes as 0; an `Any` component (an interface) that holds a nil slice is the empty list (ADR-0019).
func TestTupleNullCollectionComponent(t *testing.T) {
	var none []int
	var noMap map[string]int
	p := &Pair[[]int, int]{First: none, Second: 1}
	if got := p.String(); got != "(null, 1)" {
		t.Errorf("String = %q", got)
	}
	if p.Equals(&Pair[[]int, int]{First: []int{}, Second: 1}) || !p.Equals(&Pair[[]int, int]{First: nil, Second: 1}) {
		t.Error("a null list component equals only null")
	}
	if !p.Equals(&Pair[any, any]{First: nil, Second: 1}) {
		t.Error("a null list component equals the null of a widened pair")
	}
	if p.HashCode() != (&Pair[any, int]{First: nil, Second: 1}).HashCode() {
		t.Error("a null list component hashes as null")
	}
	tr := &Triple[[]int, map[string]int, int]{First: none, Second: noMap, Third: 1}
	if got := tr.String(); got != "(null, null, 1)" {
		t.Errorf("Triple String = %q", got)
	}
	if tr.Equals(&Triple[[]int, map[string]int, int]{First: none, Second: map[string]int{}, Third: 1}) {
		t.Error("a null map component equals only null")
	}
	held := &Pair[any, int]{First: none, Second: 1}
	if got := held.String(); got != "([], 1)" {
		t.Errorf("an Any component that holds a nil slice: String = %q", got)
	}
}

type indexedShape interface{ side() int }

type indexedSquare struct{ n int }

func (s *indexedSquare) side() int { return s.n }

func (s *indexedSquare) Equals(other any) bool {
	o, ok := other.(*indexedSquare)
	return ok && o.n == s.n
}

func (s *indexedSquare) HashCode() int { return s.n }

func TestIndexedValueEquals(t *testing.T) {
	square := func(n int) *indexedSquare { return &indexedSquare{n: n} }
	tests := []struct {
		name string
		a, b any
		want bool
	}{
		{"same", IndexedValue[int]{1, 2}, IndexedValue[int]{1, 2}, true},
		{"other index", IndexedValue[int]{1, 2}, IndexedValue[int]{0, 2}, false},
		{"other value", IndexedValue[int]{1, 2}, IndexedValue[int]{1, 3}, false},
		{"class with equals", IndexedValue[*indexedSquare]{1, square(2)}, IndexedValue[*indexedSquare]{1, square(2)}, true},
		{"wider type argument", IndexedValue[indexedShape]{1, square(2)}, IndexedValue[*indexedSquare]{1, square(2)}, true},
		{"box of the value", IndexedValue[*int]{1, Ptr(2)}, IndexedValue[int]{1, 2}, true},
		{"list", IndexedValue[[]int]{1, []int{2}}, IndexedValue[[]int]{1, []int{2}}, true},
		{"null is no empty list", IndexedValue[[]int]{1, nil}, IndexedValue[[]int]{1, []int{}}, false},
		{"box of the pair", &IndexedValue[int]{1, 2}, IndexedValue[int]{1, 2}, true},
		{"null", IndexedValue[int]{1, 2}, (*IndexedValue[int])(nil), false},
		{"both null", (*IndexedValue[int])(nil), (*IndexedValue[string])(nil), true},
		{"another class", IndexedValue[int]{1, 2}, &Pair[int, int]{1, 2}, false},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			if got := Equals(tt.a, tt.b); got != tt.want {
				t.Errorf("Equals(a, b) = %t, want %t", got, tt.want)
			}
			if got := Equals(tt.b, tt.a); got != tt.want {
				t.Errorf("Equals(b, a) = %t, want %t", got, tt.want)
			}
			if tt.want && HashCode(tt.a) != HashCode(tt.b) {
				t.Errorf("equal values with the hashes %d and %d", HashCode(tt.a), HashCode(tt.b))
			}
		})
	}
}

func TestIndexedValueTextAndHash(t *testing.T) {
	if got := HashCode(IndexedValue[string]{3, "a"}); got != 190 {
		t.Errorf("HashCode = %d, want 190", got)
	}
	if got := HashCode(IndexedValue[*int]{1 << 20, nil}); got != 32505856 {
		t.Errorf("HashCode of a null value = %d, want 32505856", got)
	}
	if got := ToString(IndexedValue[[]int]{1, nil}); got != "IndexedValue(index=1, value=null)" {
		t.Errorf("text of a null list: %s", got)
	}
}

func TestWidenIndexedValue(t *testing.T) {
	v := IndexedValue[*indexedSquare]{4, &indexedSquare{n: 5}}
	if got := Widen[IndexedValue[indexedShape]](v); got.Index != 4 || got.Value.side() != 5 {
		t.Errorf("Widen = %v", got)
	}
	if got := Widen[*IndexedValue[indexedShape]](v); got == nil || got.Value.side() != 5 {
		t.Errorf("Widen to the box = %v", got)
	}
	if got := Widen[*IndexedValue[indexedShape]]((*IndexedValue[*indexedSquare])(nil)); got != nil {
		t.Errorf("Widen of null = %v", got)
	}
	if got := Widen[IndexedValue[*int]](IndexedValue[int]{1, 2}); got.Value == nil || *got.Value != 2 {
		t.Errorf("Widen to a nullable value = %v", got)
	}
}
