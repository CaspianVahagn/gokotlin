package rt

import (
	"maps"
	"math"
	"slices"
	"testing"
)

// The typed comparisons and hashes that the generated code writes where it knows the static type (P-472) give the answers of Equals, EqualsNull and HashCode, which
// find the type at run time: every pair of a table of values of one type is compared both ways.

type (
	typedColor  int
	typedMillis int64
	typedMode   uint32
	typedFlags  uint64
	typedName   string
	typedOn     bool
	typedRate   float64
)

// typedDog is a class with an equals and a hashCode of its own that extends another one (Go: the embedded eqPoint).
type typedDog struct {
	eqPoint
	age int
}

// typedNever is a class whose equals is not reflexive: only the class decides, also for one object compared with itself.
type typedNever struct{ n int }

func (*typedNever) Equals(any) bool { return false }

func samePairs[T any](t *testing.T, name string, values []T, typed func(a, b T) bool, dynamic func(a, b any) bool) {
	t.Helper()
	for i, a := range values {
		for j, b := range values {
			if got, want := typed(a, b), dynamic(a, b); got != want {
				t.Errorf("%s: values %d and %d (%v, %v): typed %v, at run time %v", name, i, j, a, b, got, want)
			}
		}
	}
}

// otherNaN is what 0.0/0.0 is at run time on amd64: a NaN whose bits are not those of math.NaN().
func otherNaN() float64 { return math.Float64frombits(0xFFF8000000000000) }

func TestTypedEqualityIsEquals(t *testing.T) {
	nan, zero, minus := math.NaN(), 0.0, math.Copysign(0, -1)
	p1, p1b, p2 := &eqPoint{1}, &eqPoint{1}, &eqPoint{2}
	never := &typedNever{1}

	strs := [][]string{nil, {}, {"a"}, {"a"}, {"a", "b"}, {"b", "a"}, {""}}
	samePairs(t, "List<String>", strs, slices.Equal[[]string], Equals)
	samePairs(t, "List<String>?", strs, func(a, b []string) bool { return (a == nil) == (b == nil) && slices.Equal(a, b) }, EqualsNull)
	samePairs(t, "List<Color>", [][]typedColor{nil, {}, {0}, {0, 1}, {1, 0}}, slices.Equal[[]typedColor], Equals)
	samePairs(t, "List<Duration>", [][]typedMillis{nil, {}, {0}, {-1}, {1 << 40}}, slices.Equal[[]typedMillis], Equals)
	samePairs(t, "List<Byte>", [][]int8{nil, {}, {-1}, {1}}, slices.Equal[[]int8], Equals)
	samePairs(t, "List<UByte>", [][]uint8{nil, {}, {255}, {1}}, slices.Equal[[]uint8], Equals)
	samePairs(t, "List<Double>", [][]float64{nil, {}, {nan}, {otherNaN()}, {zero}, {minus}, {1, nan}, {1, nan}}, func(a, b []float64) bool { return slices.EqualFunc(a, b, EqDouble) }, Equals)
	samePairs(t, "List<Float>", [][]float32{nil, {}, {float32(nan)}, {-float32(nan)}, {0}, {float32(minus)}}, func(a, b []float32) bool { return slices.EqualFunc(a, b, EqFloat) }, Equals)
	samePairs(t, "List<Int?>", [][]*int{nil, {}, {nil}, {Ptr(0)}, {Ptr(1), nil}, {Ptr(1), nil}, {nil, Ptr(1)}}, func(a, b []*int) bool { return slices.EqualFunc(a, b, EqPtr) }, Equals)
	samePairs(t, "List<Color?>", [][]*typedColor{nil, {nil}, {Ptr(typedColor(0))}, {Ptr(typedColor(1))}}, func(a, b []*typedColor) bool { return slices.EqualFunc(a, b, EqPtr) }, Equals)
	samePairs(t, "List<Point?>", [][]*eqPoint{nil, {}, {nil}, {p1}, {p1b}, {p2}, {p1, nil}, {p1b, nil}}, func(a, b []*eqPoint) bool { return slices.EqualFunc(a, b, EqualsRef) }, Equals)
	samePairs(t, "List<Never>", [][]*typedNever{nil, {}, {never}, {never}}, func(a, b []*typedNever) bool { return slices.EqualFunc(a, b, EqualsRef) }, Equals)
	samePairs(t, "List<Pair>", [][]*Pair[int, float64]{nil, {}, {MakePair(1, nan)}, {MakePair(1, nan)}, {MakePair(1, minus)}, {MakePair(1, zero)}}, func(a, b []*Pair[int, float64]) bool { return slices.EqualFunc(a, b, EqualsRef) }, Equals)
	// nil inside a list of non-null lists is a Go value that Kotlin reads as the empty list: the static type says so (the Nulls 0), an `Any` would read null
	deep := func(a, b any) bool { return EqualsNulls(a, b, 0, 0) }
	samePairs(t, "List<List<String>>", [][][]string{nil, {}, {nil}, {{}}, {{"a"}}, {{"a"}, {}}, {{"a"}, nil}}, func(a, b [][]string) bool { return slices.EqualFunc(a, b, slices.Equal) }, deep)

	samePairs(t, "Set<Int>", []map[int]struct{}{nil, {}, {1: {}}, {1: {}, 2: {}}, {2: {}, 1: {}}}, maps.Equal[map[int]struct{}], Equals)
	counts := []map[string]int{nil, {}, {"a": 0}, {"b": 0}, {"a": 1, "b": 2}, {"b": 2, "a": 1}, {"a": 2, "b": 1}}
	samePairs(t, "Map<String, Int>", counts, maps.Equal[map[string]int], Equals)
	samePairs(t, "Map<String, Int>?", counts, func(a, b map[string]int) bool { return (a == nil) == (b == nil) && maps.Equal(a, b) }, EqualsNull)
	samePairs(t, "Map<String, Double>", []map[string]float64{nil, {"a": nan}, {"a": otherNaN()}, {"a": zero}, {"a": minus}}, func(a, b map[string]float64) bool { return maps.EqualFunc(a, b, EqDouble) }, Equals)
	samePairs(t, "Map<String, Point?>", []map[string]*eqPoint{nil, {"a": nil}, {"b": nil}, {"a": p1}, {"a": p1b}}, func(a, b map[string]*eqPoint) bool { return maps.EqualFunc(a, b, EqualsRef) }, Equals)
	samePairs(t, "Map<String, List<Int>>", []map[string][]int{nil, {"a": nil}, {"a": {}}, {"a": {1}}, {"b": {1}}}, func(a, b map[string][]int) bool { return maps.EqualFunc(a, b, slices.Equal) }, deep)

	samePairs(t, "Point?", []*eqPoint{nil, p1, p1b, p2}, EqualsRef[*eqPoint], Equals)
	samePairs(t, "Never", []*typedNever{nil, never, {1}}, EqualsRef[*typedNever], Equals)
	samePairs(t, "Dog", []*typedDog{nil, {eqPoint{1}, 1}, {eqPoint{1}, 2}, {eqPoint{2}, 1}}, EqualsRef[*typedDog], Equals)
	samePairs(t, "Duration?", []*typedMillis{nil, Ptr(typedMillis(0)), Ptr(typedMillis(1)), Ptr(typedMillis(1))}, EqPtr[typedMillis], Equals)
	samePairs(t, "Map<List<Int>, Int>", []*HashMap[[]int, int]{nil, HashMapOf[[]int, int](), HashMapOf(Entry[[]int, int]{Key: []int{1}, Value: 2}), HashMapOf(Entry[[]int, int]{Key: []int{1}, Value: 2})}, EqualsRef[*HashMap[[]int, int]], Equals)
}

func sameHashes[T any](t *testing.T, name string, values []T, typed func(T) int) {
	t.Helper()
	for i, v := range values {
		if got, want := typed(v), HashCode(v); got != want {
			t.Errorf("%s: value %d (%v): typed %d, at run time %d", name, i, v, got, want)
		}
	}
}

func TestTypedHashIsHashCode(t *testing.T) {
	sameHashes(t, "Color", []typedColor{0, 1, -1, math.MaxInt64, 1 << 32}, func(v typedColor) int { return HashInt(int(v)) })
	sameHashes(t, "Duration", []typedMillis{0, 1, -1, math.MaxInt64, math.MinInt64, 1 << 32}, func(v typedMillis) int { return HashLong(int64(v)) })
	sameHashes(t, "FileMode", []typedMode{0, 1, math.MaxUint32}, func(v typedMode) int { return HashUInt(uint(v)) })
	sameHashes(t, "uint64", []typedFlags{0, 1, math.MaxUint64, 1 << 32}, func(v typedFlags) int { return HashULong(uint64(v)) })
	sameHashes(t, "string", []typedName{"", "a", "\U0001F600é"}, func(v typedName) int { return HashString(string(v)) })
	sameHashes(t, "bool", []typedOn{true, false}, func(v typedOn) int { return HashBool(bool(v)) })
	sameHashes(t, "float64", []typedRate{0, typedRate(math.NaN()), typedRate(otherNaN()), typedRate(math.Copysign(0, -1)), 1.5}, func(v typedRate) int { return HashDouble(float64(v)) })

	sameHashes(t, "Int?", []*int{nil, Ptr(0), Ptr(-1), Ptr(1 << 40)}, func(p *int) int { return HashPtr(p, HashInt) })
	sameHashes(t, "String?", []*string{nil, Ptr(""), Ptr("a")}, func(p *string) int { return HashPtr(p, HashString) })
	sameHashes(t, "Double?", []*float64{nil, Ptr(math.NaN()), Ptr(otherNaN()), Ptr(math.Copysign(0, -1))}, func(p *float64) int { return HashPtr(p, HashDouble) })
	sameHashes(t, "Color?", []*typedColor{nil, Ptr(typedColor(0)), Ptr(typedColor(2))}, func(p *typedColor) int { return HashPtr((*int)(p), HashInt) })
	sameHashes(t, "Duration?", []*typedMillis{nil, Ptr(typedMillis(-1)), Ptr(typedMillis(1 << 40))}, func(p *typedMillis) int { return HashPtr((*int64)(p), HashLong) })
	sameHashes(t, "Pair?", []*Pair[int, string]{nil, MakePair(1, "a")}, HashRef[*Pair[int, string]])
}

// A comparison of two lists by the element type allocates nothing (Equals makes a reflect.Value and an interface per element).
func TestTypedEqualityDoesNotAllocate(t *testing.T) {
	a, b := []*eqPoint{{1}, {2}, nil}, []*eqPoint{{1}, {2}, nil}
	n := Ptr(7)
	if got := testing.AllocsPerRun(100, func() {
		if !slices.EqualFunc(a, b, EqualsRef) || HashPtr(n, HashInt) != 7 {
			t.Fatal("wrong answer")
		}
	}); got != 0 {
		t.Errorf("%v allocations, want 0", got)
	}
}

var (
	sink     bool
	sinkHash int
)

func BenchmarkListEquals(b *testing.B) {
	xs, ys := []string{"orders.*", "audit.>", "metrics.cpu"}, []string{"orders.*", "audit.>", "metrics.cpu"}
	ps, qs := []*eqPoint{{1}, {2}, {3}}, []*eqPoint{{1}, {2}, {3}}
	b.Run("strings/rt.Equals", func(b *testing.B) {
		for b.Loop() {
			sink = Equals(xs, ys)
		}
	})
	b.Run("strings/slices.Equal", func(b *testing.B) {
		for b.Loop() {
			sink = slices.Equal(xs, ys)
		}
	})
	b.Run("classes/rt.Equals", func(b *testing.B) {
		for b.Loop() {
			sink = Equals(ps, qs)
		}
	})
	b.Run("classes/EqualsRef", func(b *testing.B) {
		for b.Loop() {
			sink = slices.EqualFunc(ps, qs, EqualsRef)
		}
	})
	d := typedMillis(1e9)
	b.Run("duration/rt.HashCode", func(b *testing.B) {
		for b.Loop() {
			sinkHash = HashCode(d)
		}
	})
	b.Run("duration/HashLong", func(b *testing.B) {
		for b.Loop() {
			sinkHash = HashLong(int64(d))
		}
	})
}
