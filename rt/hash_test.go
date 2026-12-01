package rt

import "testing"

func TestHashPrimitives(t *testing.T) {
	cases := []struct {
		name string
		got  int
		want int
	}{
		{"Int is its value", HashInt(42), 42},
		{"Int wraps to 32 bits", HashInt(1 << 32), 0},
		{"negative Int", HashInt(-1), -1},
		{"Long folds its high half", HashLong(1<<32 | 5), 4},
		{"Long of a small value", HashLong(7), 7},
		{"Long of a negative value", HashLong(-1), 0},
		{"Char is its code", HashChar('A'), 65},
		{"Boolean true", HashBool(true), 1231},
		{"Boolean false", HashBool(false), 1237},
		{"Double 1.0", HashDouble(1.0), 1072693248},
		{"Double 0.0", HashDouble(0.0), 0},
		{"Float 1.0", HashFloat(1.0), 1065353216},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			if c.got != c.want {
				t.Fatalf("got %d, want %d", c.got, c.want)
			}
		})
	}
}

func TestHashNaNIsCanonical(t *testing.T) {
	nan := HashDouble(0.0 / zero())
	if nan != HashDouble(-(0.0/zero())) || nan != 2146959360 {
		t.Fatalf("NaN hash %d, want the canonical bits", nan)
	}
	if HashFloat(float32(0.0/zero())) != 2143289344 {
		t.Fatalf("Float NaN hash %d", HashFloat(float32(0.0/zero())))
	}
}

// zero is a non-constant zero, so that 0.0/zero() is a NaN at run time (Go rejects a constant division by zero).
func zero() float64 { return 0 }

func TestHashString(t *testing.T) {
	cases := []struct {
		in   string
		want int
	}{
		{"", 0},
		{"a", 97},
		{"abc", 96354},
		{"hello", 99162322},
		{"é", 233},                       // one UTF-16 unit
		{"\U0001F600", 55357*31 + 56832}, // a surrogate pair: two units, as in Java
	}
	for _, c := range cases {
		t.Run(c.in, func(t *testing.T) {
			if got := HashString(c.in); got != c.want {
				t.Fatalf("HashString(%q) = %d, want %d", c.in, got, c.want)
			}
		})
	}
}

func TestHashCombine(t *testing.T) {
	cases := []struct {
		name      string
		result, h int
		want      int
	}{
		{"start", 0, 1, 1},
		{"two fields", 1, 2, 33},
		{"wraps to 32 bits", 1 << 30, 0, -1073741824},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			if got := HashCombine(c.result, c.h); got != c.want {
				t.Fatalf("HashCombine(%d, %d) = %d, want %d", c.result, c.h, got, c.want)
			}
		})
	}
}
