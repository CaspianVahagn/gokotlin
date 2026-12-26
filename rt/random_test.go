package rt

import "testing"

func TestSeededRandomIsDeterministic(t *testing.T) {
	a, b := NewRandom(7), NewRandom(7)
	for range 100 {
		if a.Int() != b.Int() || a.IntBetween(-5, 5) != b.IntBetween(-5, 5) || a.Double() != b.Double() {
			t.Fatal("two generators of one seed differ")
		}
	}
}

func TestRandomBounds(t *testing.T) {
	r := NewRandom(1)
	for range 1000 {
		if x := r.IntBetween(-3, 3); x < -3 || x >= 3 {
			t.Fatalf("IntBetween: %d", x)
		}
		if x := RandomOfRange(DefaultRandom, 'a', 'c'); x < 'a' || x > 'c' {
			t.Fatalf("RandomOfRange: %c", x)
		}
		if x := r.DoubleBetween(1, 2); x < 1 || x >= 2 {
			t.Fatalf("DoubleBetween: %v", x)
		}
	}
	RandomOfRange(r, int64(-1<<63), int64(1<<63-1))
	for name, f := range map[string]func(){
		"empty range":   func() { r.IntBetween(1, 1) },
		"empty list":    func() { RandomElement([]int{}, r) },
		"empty string":  func() { RandomRune("", r) },
		"empty doubles": func() { r.DoubleBetween(1, 1) },
	} {
		func() {
			defer func() {
				if recover() == nil {
					t.Errorf("%s did not panic", name)
				}
			}()
			f()
		}()
	}
}
