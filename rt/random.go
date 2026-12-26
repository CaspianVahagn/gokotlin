package rt

import (
	"math"
	"math/rand/v2"
	"strconv"
)

// Random is Kotlin's `kotlin.random.Random`. A seeded one (NewRandom) gives the same numbers in every run, other ones than Kotlin's generator, and is not safe
// for goroutines, as in Kotlin. DefaultRandom is the shared source of math/rand/v2, which is safe and takes no global lock.
type Random struct {
	seeded *rand.Rand // nil: the functions of math/rand/v2
}

// DefaultRandom is Kotlin's `Random.Default`.
var DefaultRandom = &Random{}

// NewRandom is Kotlin's `Random(seed)`.
func NewRandom(seed int64) *Random {
	return &Random{seeded: rand.New(rand.NewPCG(uint64(seed), 0))}
}

func (r *Random) uint64() uint64 {
	if r.seeded == nil {
		return rand.Uint64()
	}
	return r.seeded.Uint64()
}

func (r *Random) uint64N(n uint64) uint64 {
	if r.seeded == nil {
		return rand.Uint64N(n)
	}
	return r.seeded.Uint64N(n)
}

// Int is `nextInt()`: any Int (64 bit).
func (r *Random) Int() int { return int(r.uint64()) }

// Long is `nextLong()`: any Long.
func (r *Random) Long() int64 { return int64(r.uint64()) }

// Bool is `nextBoolean()`.
func (r *Random) Bool() bool { return r.uint64()&1 == 1 }

// Double is `nextDouble()`: from 0.0 (inclusive) to 1.0 (exclusive).
func (r *Random) Double() float64 {
	if r.seeded == nil {
		return rand.Float64()
	}
	return r.seeded.Float64()
}

// Float is `nextFloat()`: from 0.0 (inclusive) to 1.0 (exclusive).
func (r *Random) Float() float32 {
	if r.seeded == nil {
		return rand.Float32()
	}
	return r.seeded.Float32()
}

// IntBetween is `nextInt(from, until)`: from from (inclusive) to until (exclusive).
func (r *Random) IntBetween(from, until int) int {
	return int(r.LongBetween(int64(from), int64(until)))
}

// LongBetween is `nextLong(from, until)`.
func (r *Random) LongBetween(from, until int64) int64 {
	if until <= from {
		emptyRandomRange(strconv.FormatInt(from, 10), strconv.FormatInt(until, 10))
	}
	return from + int64(r.uint64N(uint64(until-from)))
}

// DoubleBetween is `nextDouble(from, until)`.
func (r *Random) DoubleBetween(from, until float64) float64 {
	if !(until > from) {
		emptyRandomRange(FormatDouble(from), FormatDouble(until))
	}
	var x float64
	if size := until - from; math.IsInf(size, 1) && !math.IsInf(from, 0) && !math.IsInf(until, 0) {
		half := r.Double() * (until/2 - from/2)
		x = from + half + half
	} else {
		x = from + r.Double()*size
	}
	if x >= until {
		return math.Nextafter(until, math.Inf(-1))
	}
	return x
}

func emptyRandomRange(from, until string) {
	panic(NewIllegalArgumentException(Ptr("Random range is empty: ["+from+", "+until+")."), nil))
}

// Bytes is `nextBytes(size)`.
func (r *Random) Bytes(size int) []int8 {
	return r.Fill(make([]int8, size))
}

// Fill is `nextBytes(array)`: the array with random bytes.
func (r *Random) Fill(a []int8) []int8 {
	for i := range a {
		a[i] = int8(r.uint64())
	}
	return a
}

// inRange is a value of [first, last], which is not empty.
func inRange[T ~int | ~int64 | ~int32](r *Random, first, last T) T {
	if n := uint64(last) - uint64(first) + 1; n != 0 {
		return first + T(r.uint64N(n))
	}
	return T(r.uint64())
}

// RandomInRange is `random.nextInt(range)` / `nextLong(range)`: an element of first..last.
func RandomInRange[T ~int | ~int64 | ~int32](r *Random, first, last T) T {
	if first > last {
		panic(NewIllegalArgumentException(Ptr("Cannot get random in empty range: "+ToString(first)+".."+ToString(last)), nil))
	}
	return inRange(r, first, last)
}

// RandomOfRange is `range.random()`: an element of first..last.
func RandomOfRange[T ~int | ~int64 | ~int32](r *Random, first, last T) T {
	if first > last {
		panic(NewNoSuchElementException(Ptr("Cannot get random in empty range: "+ToString(first)+".."+ToString(last)), nil))
	}
	return inRange(r, first, last)
}

// RandomElement is `list.random()`.
func RandomElement[T any](xs []T, r *Random) T {
	if len(xs) == 0 {
		panic(NewNoSuchElementException(Ptr("Collection is empty."), nil))
	}
	return xs[r.uint64N(uint64(len(xs)))]
}

// RandomRune is `string.random()`: one of its characters.
func RandomRune(s string, r *Random) rune {
	if s == "" {
		panic(NewNoSuchElementException(Ptr("Char sequence is empty."), nil))
	}
	chars := []rune(s)
	return chars[r.uint64N(uint64(len(chars)))]
}

// Shuffle is `list.shuffle()`: in place.
func Shuffle[T any](xs []T, r *Random) {
	for i := len(xs) - 1; i > 0; i-- {
		j := r.uint64N(uint64(i + 1))
		xs[i], xs[j] = xs[j], xs[i]
	}
}
