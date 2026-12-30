package rt

import (
	"fmt"
	"math"
	"reflect"
	"slices"
	"unicode/utf16"
	"unicode/utf8"
)

// Comparer is a class of the program that implements Kotlin's Comparable<T>: the generated method CompareTo (S3-11).
type Comparer[T any] interface {
	CompareTo(other T) int
}

// Compare is `a.compareTo(b)` and `a < b` of a value whose type is a type parameter with the bound `Comparable<T>` (ADR-0003). Go has no constraint
// that admits both `int` and a class with a CompareTo method, so the bound is not a Go constraint and the order is decided here, at run time:
// the CompareTo of a class of the program, else the order of the primitive types (the numbers, String, Char and Boolean as Kotlin orders them) and
// of an enum (the Go integer behind it). The result is negative, zero or positive, as in Kotlin.
func Compare[T any](a, b T) int {
	switch x := any(a).(type) {
	case int:
		return cmpOrdered(x, any(b).(int))
	case string:
		return cmpOrdered(x, any(b).(string))
	case int64:
		return cmpOrdered(x, any(b).(int64))
	case float64:
		return cmpFloat(x, any(b).(float64))
	case rune:
		return cmpOrdered(x, any(b).(rune))
	case bool:
		return CompareBools(x, any(b).(bool))
	case int8:
		return cmpOrdered(x, any(b).(int8))
	case int16:
		return cmpOrdered(x, any(b).(int16))
	case uint:
		return cmpOrdered(x, any(b).(uint))
	case uint8:
		return cmpOrdered(x, any(b).(uint8))
	case uint16:
		return cmpOrdered(x, any(b).(uint16))
	case uint32:
		return cmpOrdered(x, any(b).(uint32))
	case uint64:
		return cmpOrdered(x, any(b).(uint64))
	case float32:
		return cmpFloat(float64(x), float64(any(b).(float32)))
	case Comparer[T]:
		return x.CompareTo(b)
	case Hasher: // a value class whose CompareTo takes a supertype: never the order of the number in it (an enum is no Hasher)
		if n, ok := compareToWider(any(a), Erase(b)); ok {
			return n
		}
	}
	va, vb := reflect.ValueOf(a), reflect.ValueOf(b)
	switch va.Kind() {
	case reflect.Int, reflect.Int8, reflect.Int16, reflect.Int32, reflect.Int64:
		return cmpOrdered(va.Int(), vb.Int())
	case reflect.Uint, reflect.Uint8, reflect.Uint16, reflect.Uint32, reflect.Uint64:
		return cmpOrdered(va.Uint(), vb.Uint())
	case reflect.Float32, reflect.Float64:
		return cmpFloat(va.Float(), vb.Float())
	case reflect.String:
		return cmpOrdered(va.String(), vb.String())
	case reflect.Bool:
		return cmpOrdered(boolInt(va.Bool()), boolInt(vb.Bool()))
	}
	if n, ok := compareToWider(any(a), Erase(b)); ok {
		return n
	}
	panic(fmt.Sprintf("ClassCastException: %T cannot be cast to kotlin.Comparable", a))
}

// CompareTo is `c.compareTo(b)` and `c < b` of a value that is only known as a `Comparable<T>` (P-856), which Go holds as an `any`: the CompareTo of a class of the
// program, else the order of Compare. The result is the number that Kotlin gives: the difference of two Strings, Chars, Bytes, Shorts or enums.
func CompareTo[T any](c any, b T) int {
	switch x := c.(type) {
	case Comparer[T]:
		return x.CompareTo(b)
	case Comparer[any]: // a class that compares itself with anything: b is what an `Any?` holds
		return x.CompareTo(Erase(b))
	case string:
		if y, ok := any(b).(string); ok {
			return CompareStrings(x, y)
		}
	case rune:
		if y, ok := any(b).(rune); ok {
			return int(x) - int(y)
		}
	case int8:
		if y, ok := any(b).(int8); ok {
			return int(x) - int(y)
		}
	case int16:
		if y, ok := any(b).(int16); ok {
			return int(x) - int(y)
		}
	case T: // any other number, an enum: not boxed
		n := Compare(x, b)
		if n != 0 {
			if v := reflect.ValueOf(x); v.Kind() == reflect.Int && v.Type() != reflect.TypeFor[int]() && !isHasher(x) {
				return int(v.Int() - reflect.ValueOf(b).Int()) // of an enum: the ordinals
			}
		}
		return n
	}
	return Compare(c, any(b))
}

// isHasher is true for a value class, whose number is no ordinal.
func isHasher(x any) bool {
	_, ok := x.(Hasher)
	return ok
}

// compareToWider is `a.compareTo(b)` of a class whose CompareTo takes a supertype of what it is compared with: a `Derived` that inherits the compareTo of
// `Base : Comparable<Base>`, or a `Comparable<Any>` used as a `Comparable<Int>`. Go has no interface for a method with any parameter type, so the method is looked up
// at run time; everything else is decided before.
func compareToWider(a, b any) (int, bool) {
	m := reflect.ValueOf(a).MethodByName("CompareTo")
	if !m.IsValid() || m.Type().NumIn() != 1 || m.Type().NumOut() != 1 || m.Type().Out(0).Kind() != reflect.Int {
		return 0, false
	}
	in, other := m.Type().In(0), reflect.ValueOf(b)
	switch {
	case b == nil && (in.Kind() == reflect.Interface || in.Kind() == reflect.Pointer):
		other = reflect.Zero(in)
	case b == nil || !other.Type().AssignableTo(in):
		return 0, false
	}
	return int(m.Call([]reflect.Value{other})[0].Int()), true
}

type ordered interface {
	~int | ~int8 | ~int16 | ~int32 | ~int64 | ~uint | ~uint8 | ~uint16 | ~uint32 | ~uint64 | ~string
}

func cmpOrdered[T ordered](a, b T) int {
	switch {
	case a < b:
		return -1
	case a > b:
		return 1
	}
	return 0
}

// CompareBools is `a.compareTo(b)` of two Booleans: false is less than true (P-496; a Go bool has no `<`).
func CompareBools(a, b bool) int {
	switch {
	case a == b:
		return 0
	case b:
		return -1
	}
	return 1
}

// CompareDoubles is `compareValues(a, b)` of two Doubles (or Floats) without boxing them: -1, 0 or 1 in Kotlin's order, NaN greatest and -0.0 < 0.0 (P-468).
// Go inlines it, so that `CompareDoubles(a, b) < 0` in a loop costs little more than `a < b` (P-664).
func CompareDoubles(a, b float64) int {
	if a < b {
		return -1
	}
	if a > b {
		return 1
	}
	return cmpEqualOrNaN(a, b)
}

// CompareRefs is `compareValues(a, b)` of two keys `T?` of a class whose compareTo takes a T (P-468): null (the zero value, nil) is the least, else the
// result of CompareTo. The type is known at the call, so nothing is decided at run time.
func CompareRefs[T interface {
	comparable
	CompareTo(T) int
}](a, b T) int {
	var null T
	switch {
	case a == null && b == null:
		return 0
	case a == null:
		return -1
	case b == null:
		return 1
	}
	return a.CompareTo(b)
}

// CompareBoxed is CompareRefs of two boxes: the `V?` of a value class V, a *V that is nil for null (P-468).
func CompareBoxed[T interface{ CompareTo(T) int }](a, b *T) int {
	switch {
	case a == nil && b == nil:
		return 0
	case a == nil:
		return -1
	case b == nil:
		return 1
	}
	return (*a).CompareTo(*b)
}

// CompareOpts is `compareValues(a, b)` of two `T?` of a type parameter T (P-583): null is the least, else the order of Compare, which has the Go type T that the
// CompareTo of a class takes.
func CompareOpts[T any](a, b Opt[T]) int {
	switch {
	case !a.ok && !b.ok:
		return 0
	case !a.ok:
		return -1
	case !b.ok:
		return 1
	}
	return Compare(a.v, b.v)
}

// cmpFloat is the order of Kotlin's Double.compareTo: NaN is greater than everything (and equal to itself), -0.0 is less than 0.0.
func cmpFloat(a, b float64) int { return CompareDoubles(a, b) }

// cmpEqualOrNaN is cmpFloat of two numbers of which none is less than the other.
func cmpEqualOrNaN(a, b float64) int {
	if a == b && a != 0 {
		return 0
	}
	an, bn := a != a, b != b
	switch {
	case an && bn:
		return 0
	case an:
		return 1
	case bn:
		return -1
	}
	// both are zeros of possibly different sign
	sa, sb := signbit(a), signbit(b)
	return cmpOrdered(boolInt(!sa), boolInt(!sb))
}

func signbit(f float64) bool { return 1/f < 0 }

// EqDouble is Kotlin's equals of two Doubles, in the generated equals of a data class (S3-25, Q117) and for an inlined `a == b` of a type parameter (P-650),
// which Kotlin/JVM compares by bits as Double.compare does: NaN equals NaN (every NaN is the canonical one), and 0.0 is not -0.0. The `==` of two values declared Double stays IEEE (NaN != NaN, 0.0 == -0.0).
func EqDouble(a, b float64) bool {
	return math.Float64bits(a) == math.Float64bits(b) || a != a && b != b
}

// EqFloat is EqDouble for two Floats.
func EqFloat(a, b float32) bool {
	return math.Float32bits(a) == math.Float32bits(b) || a != a && b != b
}

func boolInt(b bool) int {
	if b {
		return 1
	}
	return 0
}

// Sorted is `xs.sorted()` of a list whose element type is a type parameter with the bound `Comparable<T>` or a class of the program: a new, stably sorted
// slice in the order of Compare (S3-23). The elements of a Go ordered type use `slices.Sorted` in the generated code instead.
func Sorted[T any](xs []T) []T {
	out := slices.Clone(xs)
	if out == nil {
		out = []T{}
	}
	SortInPlace(out)
	return out
}

// CompareStrings is `a.compareTo(b)` of two Strings (P-423): the difference of the first two differing code points (the JVM's value for every pair below U+E000,
// and the same sign as Go's `<`, which orders by UTF-8 bytes = code points), else the difference of the lengths in UTF-16 code units. An invalid byte is U+FFFD,
// as in a `[]rune` conversion. [CompareUTF16] is the JVM's UTF-16 order.
func CompareStrings(a, b string) int {
	if a == b {
		return 0
	}
	n := min(len(a), len(b))
	i := 0
	for i < n && a[i] == b[i] {
		i++
	}
	if i == n {
		short := a
		if len(b) < len(a) {
			short = b
		}
		// the shorter one ends on a character boundary: the longer one continues with whole characters
		if utf8.ValidString(short) {
			return utf16Len(a[i:]) - utf16Len(b[i:])
		}
		return compareStringsRunes(a, b)
	}
	if a[i] < utf8.RuneSelf && b[i] < utf8.RuneSelf {
		// two ASCII bytes after the same bytes: the characters are these bytes
		return int(a[i]) - int(b[i])
	}
	// the first byte of the character that holds the difference
	start := i
	for start > 0 && i-start < 3 && !utf8.RuneStart(a[start]) {
		start--
	}
	ra, _ := utf8.DecodeRuneInString(a[start:])
	rb, _ := utf8.DecodeRuneInString(b[start:])
	if ra != rb && utf8.ValidString(a[:start]) {
		return int(ra) - int(rb)
	}
	return compareStringsRunes(a, b)
}

// utf16Len is the length of s in UTF-16 code units, an invalid byte being U+FFFD (one unit).
func utf16Len(s string) int {
	n := 0
	for _, r := range s {
		n++
		if r >= 0x10000 {
			n++
		}
	}
	return n
}

// compareStringsRunes is CompareStrings by the definition, over the runes of both strings.
func compareStringsRunes(a, b string) int {
	ra, rb := []rune(a), []rune(b)
	n := min(len(ra), len(rb))
	for i := 0; i < n; i++ {
		if ra[i] != rb[i] {
			return int(ra[i]) - int(rb[i])
		}
	}
	return len(utf16.Encode(ra)) - len(utf16.Encode(rb))
}

// compareStringsUTF16 is `a.compareTo(b)` as Kotlin/JVM computes it: the difference of the first two differing UTF-16 code units, else the difference of the
// lengths in UTF-16 code units. It is the oracle of [CompareUTF16].
func compareStringsUTF16(a, b string) int {
	if a == b {
		return 0
	}
	ua, ub := utf16.Encode([]rune(a)), utf16.Encode([]rune(b))
	n := min(len(ua), len(ub))
	for i := 0; i < n; i++ {
		if ua[i] != ub[i] {
			return int(ua[i]) - int(ub[i])
		}
	}
	return len(ua) - len(ub)
}

// CompareValues is Kotlin's `compareValues(a, b)` of two values of any Comparable type (P-129): null is the least, else the order of Compare.
func CompareValues(a, b any) int {
	switch {
	case a == nil && b == nil:
		return 0
	case a == nil:
		return -1
	case b == nil:
		return 1
	}
	return Compare(a, b)
}
