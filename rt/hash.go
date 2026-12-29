package rt

import (
	"fmt"
	"math"
	"reflect"
	"unicode/utf16"
)

// The hash helpers of the generated hashCode of a data class (S3-02). Kotlin's hashCode of a value is a 32-bit int; a Go int holds it
// without the sign of the Kotlin Int, so every helper returns the 32-bit value sign-extended. The values are Kotlin's (Java's) hashes so that
// the output of a program does not depend on the Go representation, though D21 does not promise them.

// HashInt is `x.hashCode()` of an Int: the value itself, wrapped to 32 bits.
func HashInt(v int) int { return int(int32(v)) }

// HashLong is `x.hashCode()` of a Long: `(x xor (x ushr 32)).toInt()`.
func HashLong(v int64) int { return int(int32(v ^ int64(uint64(v)>>32))) }

// HashUInt is `x.hashCode()` of a UInt (P-07): the value wrapped to 32 bits, as the Int of the same bits.
func HashUInt(v uint) int { return int(int32(v)) }

// HashUByte is `x.hashCode()` of a UByte: the hash of the Byte of the same bits, as Kotlin's (`200.toUByte().hashCode()` is -56, P-481).
func HashUByte(v uint8) int { return int(int8(v)) }

// HashUShort is `x.hashCode()` of a UShort: the hash of the Short of the same bits (see HashUByte).
func HashUShort(v uint16) int { return int(int16(v)) }

// HashULong is `x.hashCode()` of a ULong: the hash of the Long of the same bits.
func HashULong(v uint64) int { return HashLong(int64(v)) }

// HashChar is `c.hashCode()` of a Char: its code.
func HashChar(c rune) int { return int(c) }

// HashBool is `b.hashCode()` of a Boolean: 1231 for true, 1237 for false (Java's constants).
func HashBool(b bool) int {
	if b {
		return 1231
	}
	return 1237
}

// HashDouble is `d.hashCode()` of a Double: the bits of the value (every NaN has the canonical bits, as in Kotlin), folded to 32 bits.
func HashDouble(d float64) int {
	bits := math.Float64bits(d)
	if d != d {
		bits = 0x7ff8000000000000 // the canonical NaN
	}
	return int(int32(bits ^ bits>>32))
}

// HashFloat is `f.hashCode()` of a Float: the bits of the value (the canonical NaN included).
func HashFloat(f float32) int {
	bits := math.Float32bits(f)
	if f != f {
		bits = 0x7fc00000
	}
	return int(int32(bits))
}

// HashString is `s.hashCode()` of a String: Java's hash over the UTF-16 code units, `s[0]*31^(n-1) + ... + s[n-1]` in 32-bit arithmetic.
func HashString(s string) int {
	var h int32
	for _, u := range utf16.Encode([]rune(s)) {
		h = 31*h + int32(u)
	}
	return int(h)
}

// HashCombine is the step of a hash over several fields (`31 * result + h`, the combination of Kotlin's data classes), in 32-bit arithmetic. A generated hashCode writes the step
// out in 64 bits and cuts once at the end, which gives the same number (P-806).
func HashCombine(result, h int) int { return int(int32(31*int32(result) + int32(h))) }

// HashPtr is `x?.hashCode() ?: 0` of a nullable value type (P-472), the box p of `Int?`, `String?`, an enum or a value class: 0 for null, else the hash of the
// value: `rt.HashPtr(p.Age, rt.HashInt)`, `rt.HashPtr(p.Id, UserId.HashCode)`.
func HashPtr[T any](p *T, hash func(T) int) int {
	if p == nil {
		return 0
	}
	return hash(*p)
}

// HashRef is `x?.hashCode() ?: 0` of a nullable reference of a class of the program that has a hashCode, the Go pointer *T (P-472): 0 for null.
func HashRef[T interface {
	comparable
	Hasher
}](x T) int {
	var zero T
	if x == zero {
		return 0
	}
	return x.HashCode()
}

// Hasher is a class of the program that overrides Kotlin's hashCode(): the generated method HashCode (S3-20).
type Hasher interface {
	HashCode() int
}

// HashCode is Kotlin's `x.hashCode()` of a value of type Any or of an interface of the program (S3-20). The result is Kotlin's 32-bit hash
// held in the 64-bit Int, sign-extended like the helpers above, so `println(x.hashCode())` prints what Kotlin prints for the same value.
// Null hashes to 0 (`Any?.hashCode()`). A value that has a HashCode method decides itself; the primitive types hash as the helpers above
// (`int` is an Int, `int64` a Long, `int16` / `int8` a Short / Byte, `rune` a Char, `float64` / `float32` a Double / Float) and a `string` as a
// String. A value of a defined Go type (`time.Duration`, a named string or array) hashes as its underlying value (P-444). A class instance without hashCode hashes its address, the Go form of Kotlin's identity hash (Q107: it differs per run, as in
// Kotlin). Any other value panics, rather than returning a hash Kotlin would not.
func HashCode(v any) int {
	v = unOpt(v)
	if isNilValue(v) {
		return 0
	}
	switch x := v.(type) {
	case Hasher:
		return x.HashCode()
	case struct{}:
		return 1 // the object Unit: Kotlin's identity hash, one number per run (P-648)
	case int:
		return HashInt(x)
	case int64:
		return HashLong(x)
	case uint:
		return HashUInt(x)
	case uint64:
		return HashULong(x)
	case uint16:
		return HashUShort(x)
	case uint8:
		return HashUByte(x)
	case int16:
		return HashInt(int(x))
	case int8:
		return HashInt(int(x))
	case rune:
		return HashChar(x)
	case bool:
		return HashBool(x)
	case float64:
		return HashDouble(x)
	case float32:
		return HashFloat(x)
	case string:
		return HashString(x)
	}
	if rv, ok := collectionOf(v); ok {
		return collectionHash(rv, NullsAll)
	}
	if h, ok := definedHash(reflect.ValueOf(v)); ok {
		return h
	}
	// the box of a nullable value type (`Int?` is a `*int`, S3-09) hashes its value; a class instance hashes its address
	if rv := reflect.ValueOf(v); rv.Kind() == reflect.Pointer {
		switch {
		case isScalarKind(rv.Elem().Kind()):
			return HashCode(rv.Elem().Interface())
		case rv.Elem().Kind() == reflect.Struct:
			return IdentityHashCode(v)
		}
	}
	panic(fmt.Sprintf("hashCode of a value of type %T is not supported (Q107)", v))
}

// IdentityHashCode is Kotlin's `super.hashCode()` of a class without a hashCode above it (P-726): the hash of the address of the instance that the pointer v
// holds, also when its class has a HashCode method.
func IdentityHashCode(v any) int {
	return HashLong(int64(reflect.ValueOf(v).Pointer()))
}

// definedHash is the hash of a value of a defined Go number, string, bool or array type (`time.Duration`, `[16]byte`): the hash of the underlying
// value, that of the elements for an array, that of its text for a struct with fields (P-444). A function value hashes its identity, as Equals compares
// it, a nil one as null (P-461). False for every other kind (Unit among them).
func definedHash(rv reflect.Value) (int, bool) {
	switch rv.Kind() {
	case reflect.Int:
		return HashInt(int(rv.Int())), true
	case reflect.Int64:
		return HashLong(rv.Int()), true
	case reflect.Int8, reflect.Int16:
		return HashInt(int(rv.Int())), true
	case reflect.Int32:
		return HashChar(rune(rv.Int())), true
	case reflect.Uint, reflect.Uint32:
		return HashUInt(uint(rv.Uint())), true
	case reflect.Uint16:
		return HashUShort(uint16(rv.Uint())), true
	case reflect.Uint8:
		return HashUByte(uint8(rv.Uint())), true
	case reflect.Uint64, reflect.Uintptr:
		return HashULong(rv.Uint()), true
	case reflect.Float64:
		return HashDouble(rv.Float()), true
	case reflect.Float32:
		return HashFloat(float32(rv.Float())), true
	case reflect.String:
		return HashString(rv.String()), true
	case reflect.Bool:
		return HashBool(rv.Bool()), true
	case reflect.Func:
		return HashLong(int64(uintptr(funcValue(rv.Interface())))), true
	case reflect.Array:
		h := 1
		for i := 0; i < rv.Len(); i++ {
			h = HashCombine(h, HashCode(rv.Index(i).Interface()))
		}
		return h, true
	case reflect.Struct:
		// a Go struct held by value in an interface (`context.Background()`): the hash of its text, the same for two equal values
		if rv.NumField() > 0 {
			return HashString(fmt.Sprintf("%v", rv.Interface())), true
		}
	}
	return 0, false
}
