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
