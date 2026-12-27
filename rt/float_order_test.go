package rt

import (
	"math"
	"math/rand"
	"slices"
	"testing"
)

// The order of Doubles and Floats (P-664): each function against a stable sort by CompareDoubles, over every arrangement of a few special values and long random slices.
func TestFloatOrder(t *testing.T) {
	special := []float64{math.NaN(), math.Copysign(0, -1), 0, -1.5, 2, math.Inf(1), math.Inf(-1)}
	r := rand.New(rand.NewSource(1))
	var cases [][]float64
	for n := 0; n <= 4; n++ {
		total := int(math.Pow(float64(len(special)), float64(n)))
		for k := range total {
			xs := make([]float64, 0, n)
			for range n {
				xs = append(xs, special[k%len(special)])
				k /= len(special)
			}
			cases = append(cases, xs)
		}
	}
	for n := 5; n < 200; n += 7 {
		xs := make([]float64, n)
		for i := range xs {
			if xs[i] = r.Float64() - 0.5; r.Intn(3) == 0 {
				xs[i] = special[r.Intn(len(special))]
			}
		}
		cases = append(cases, xs)
	}
	for _, xs := range cases {
		checkFloatOrder(t, xs)
		narrow := make([]float32, len(xs))
		for i, x := range xs {
			narrow[i] = float32(x)
		}
		checkFloatOrder(t, narrow)
	}
}

func checkFloatOrder[F float32 | float64](t *testing.T, xs []F) {
	t.Helper()
	same := func(a, b F) bool { return EqDouble(float64(a), float64(b)) }
	want := slices.Clone(xs)
	slices.SortStableFunc(want, func(a, b F) int { return CompareDoubles(float64(a), float64(b)) })
	falling := slices.Clone(want)
	slices.Reverse(falling)
	up, down := slices.Clone(xs), slices.Clone(xs)
	SortInPlace(up)
	SortDescendingFunc(down)
	for _, c := range []struct {
		name      string
		got, want []F
	}{{"SortInPlace", up, want}, {"Sorted", Sorted(xs), want}, {"SortDescendingFunc", down, falling}, {"SortedDescending", SortedDescending(xs), falling}} {
		if !slices.EqualFunc(c.got, c.want, same) {
			t.Fatalf("%s(%v) = %v, want %v", c.name, xs, c.got, c.want)
		}
	}
	if len(xs) == 0 {
		return
	}
	least, greatest := xs[0], xs[0]
	for _, x := range xs {
		least, greatest = min(least, x), max(greatest, x)
	}
	if got := MinFloats(xs); !same(got, least) {
		t.Fatalf("MinFloats(%v) = %v, want %v", xs, got, least)
	}
	if got := MaxFloats(xs); !same(got, greatest) {
		t.Fatalf("MaxFloats(%v) = %v, want %v", xs, got, greatest)
	}
}
