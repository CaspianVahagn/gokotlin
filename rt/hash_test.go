package rt

import (
	"math"
	"reflect"
	"testing"
)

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
		{"UInt is its value", HashUInt(42), 42},
		{"UInt wraps to 32 bits", HashUInt(1<<32 | 9), 9},
		{"ULong folds its high half", HashULong(1<<32 | 5), 4},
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

// hashed has a HashCode method, as a class of the program that overrides hashCode does (S3-20).
type hashed struct{ h int }

func (x hashed) HashCode() int { return x.h }

// TestHashWidth: a hash that rt combines has 32 bits, also of a hashCode of the program with more (P-806).
func TestHashWidth(t *testing.T) {
	wide := hashed{62000000007} // 1870457863 in 32 bits
	for _, c := range []struct {
		name string
		got  int
		want int
	}{
		{"the value itself", HashCode(wide), 62000000007},
		{"entry", Entry[int, any]{Key: 1, Value: wide}.HashCode(), 1870457862},
		{"entry in an Any", HashCode(Entry[any, any]{Key: wide, Value: 1}), 1870457862},
		{"result", ResultSuccess[any](wide).HashCode(), 1870457863},
		{"pair", (&Pair[any, int]{First: wide, Second: 1}).HashCode(), HashCombine(1870457863, 1)},
		{"list", HashCode([]any{wide}), 1870457894},
		{"set", HashSetOf[any](wide).HashCode(), 1870457863},
		{"map", HashMapOf(Entry[any, any]{Key: wide, Value: 1}).HashCode(), 1870457862},
	} {
		if c.got != c.want {
			t.Errorf("%s: hash %d, want %d", c.name, c.got, c.want)
		}
	}
}

// plainHashed has no HashCode method: its hash is its address.
type plainHashed struct{ v int }

func TestHashCode(t *testing.T) {
	nilPtr := (*plainHashed)(nil)
	cases := []struct {
		name string
		v    any
		want int
	}{
		{"null is 0", nil, 0},
		{"typed nil pointer is 0", nilPtr, 0},
		{"Unit", struct{}{}, 1},
		{"Int", 1, 1},
		{"negative Int", -1, -1},
		{"Long of a small value", int64(7), 7},
		{"Long folds its high half", int64(1<<32 | 5), 4},
		{"Short", int16(-3), -3},
		{"Byte", int8(7), 7},
		{"UInt", uint(7), 7},
		{"UInt wraps to 32 bits", uint(1<<32 | 3), 3},
		{"ULong folds its high half", uint64(1<<32 | 5), 4},
		{"ULong of all bits", uint64(math.MaxUint64), 0},
		{"UShort", uint16(65535), -1},
		{"UByte", uint8(200), -56},
		{"Char is its code", rune('A'), 65},
		{"Boolean true", true, 1231},
		{"Boolean false", false, 1237},
		{"Double 1.0", 1.0, 1072693248},
		{"Float 1.0", float32(1), 1065353216},
		{"String a", "a", 97},
		{"String abc", "abc", 96354},
		{"empty String", "", 0},
		{"HashCode method decides", hashed{42}, 42},
		{"box of Int? hashes its value", rt1(9), 9},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			if got := HashCode(c.v); got != c.want {
				t.Fatalf("HashCode(%v) = %d, want %d", c.v, got, c.want)
			}
		})
	}
}

func TestHashCodeOfClassWithoutMethod(t *testing.T) {
	p := &plainHashed{1}
	want := HashLong(int64(reflect.ValueOf(p).Pointer()))
	if got := HashCode(p); got != want {
		t.Fatalf("HashCode of an instance = %d, want its address hash %d", got, want)
	}
}

func TestHashCodeUnsupportedPanics(t *testing.T) {
	cases := []struct {
		name string
		v    any
	}{
		{"a channel", make(chan int)},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			defer func() {
				if recover() == nil {
					t.Fatalf("HashCode(%s) did not panic", c.name)
				}
			}()
			HashCode(c.v)
		})
	}
}

type definedInt int64

type definedName string

type definedArray [2]byte

type definedFloat float64

func TestHashCodeOfDefinedTypes(t *testing.T) {
	d := definedInt(-7)
	cases := []struct {
		name      string
		got, want int
	}{
		{"int64", HashCode(d), HashLong(-7)},
		{"box", HashCode(&d), HashLong(-7)},
		{"string", HashCode(definedName("ab")), HashString("ab")},
		{"array", HashCode(definedArray{1, 2}), HashCombine(HashCombine(1, 1), 2)},
		{"component", HashAny(d), HashLong(-7)},
	}
	for _, c := range cases {
		if c.got != c.want {
			t.Errorf("%s: hash = %d, want %d", c.name, c.got, c.want)
		}
	}
	if got := ToString(definedFloat(2)); got != "2.0" {
		t.Errorf("ToString of a defined float = %q, want 2.0", got)
	}
}
