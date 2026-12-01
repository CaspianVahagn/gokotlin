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
	}
	for _, c := range cases {
		if got := Equals(c.a, c.b); got != c.equal {
			t.Errorf("%s: Equals = %v, want %v", c.name, got, c.equal)
		}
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
