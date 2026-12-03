package rt

import "testing"

func TestPairKey(t *testing.T) {
	m := map[PairKey[int, string]]int{}
	m[KeyOfPair(&Pair[int, string]{1, "a"})] = 1
	m[KeyOfPair(&Pair[int, string]{1, "a"})]++
	m[KeyOfPair(&Pair[int, string]{2, "a"})] = 5
	if len(m) != 2 || m[KeyOfPair(&Pair[int, string]{1, "a"})] != 2 {
		t.Fatalf("pairs with equal components must be one key: %v", m)
	}
	k := KeyOfPair(&Pair[int, string]{3, "x"})
	for _, tc := range []struct{ name, got, want string }{
		{"String", k.String(), "(3, x)"},
		{"AsValue", k.AsValue().String(), "(3, x)"},
	} {
		if tc.got != tc.want {
			t.Errorf("%s: got %q, want %q", tc.name, tc.got, tc.want)
		}
	}
	if k.HashCode() != (&Pair[int, string]{3, "x"}).HashCode() {
		t.Errorf("HashCode of the key differs from the pair's")
	}
}

func TestTripleKey(t *testing.T) {
	m := map[TripleKey[int, int, bool]]string{}
	m[KeyOfTriple(&Triple[int, int, bool]{1, 2, true})] = "a"
	m[KeyOfTriple(&Triple[int, int, bool]{1, 2, true})] = "b"
	m[KeyOfTriple(&Triple[int, int, bool]{1, 2, false})] = "c"
	if len(m) != 2 || m[KeyOfTriple(&Triple[int, int, bool]{1, 2, true})] != "b" {
		t.Fatalf("triples with equal components must be one key: %v", m)
	}
	k := KeyOfTriple(&Triple[int, int, bool]{1, 2, true})
	if got := k.String(); got != "(1, 2, true)" {
		t.Errorf("String = %q", got)
	}
	if k.HashCode() != k.AsValue().HashCode() {
		t.Errorf("HashCode of the key differs from the triple's")
	}
}
