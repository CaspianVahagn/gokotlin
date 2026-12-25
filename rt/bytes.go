package rt

import (
	"bytes"
	"reflect"
	"unsafe"
)

// Kotlin's ByteArray (and `List<Byte>`) is the Go `[]int8` (D3, P-166): Kotlin's Byte is signed. Go code reads bytes as `[]byte`, so the two meet here,
// always as a view of the same memory, never as a copy: a typed `[]byte` parameter or result of a Go function (`rt.Bytes` / `rt.Int8s`, ADR-0009), and,
// since P-235, every place where a ByteArray becomes an `any` (`Any`, a Go `...any`, `ptr(bytes)` given to `rows.Scan`) and the way back (`a is ByteArray`,
// `a as ByteArray`). The two functions with `unsafe` are view and BytesPtr; `int8` and `byte` have the same size and alignment, a slice header of either
// is the same three words.

// view is s as a slice of the other byte type: the same array, length and capacity; nil stays nil.
func view[To, From int8 | byte](s []From) []To {
	if s == nil {
		return nil
	}
	return unsafe.Slice((*To)(unsafe.Pointer(unsafe.SliceData(s))), cap(s))[:len(s)]
}

// BytesPtr is `ptr(b)` of a ByteArray variable given to a Go `any` (P-235): the `*[]byte` at the same address, so a Go function that assigns the slice
// (`rows.Scan` of a BLOB, `json.Unmarshal`) assigns the Kotlin variable. nil stays nil.
func BytesPtr(p *[]int8) *[]byte { return (*[]byte)(unsafe.Pointer(p)) }

// Int8sPtr is `ptr(m.body)` of a ByteArray property whose Go field is a `[]byte` (P-419: a public property of a class with struct tags): the `*[]int8`
// at the same address, so a store through the pointer assigns the field. nil stays nil.
func Int8sPtr(p *[]byte) *[]int8 { return (*[]int8)(unsafe.Pointer(p)) }

// Int8s is the Go `[]byte` b as the `List<Byte>` / `ByteArray` of Kotlin, a `[]int8` (the same memory: the stubs of the Go packages say `[]byte`, Kotlin's Byte is signed).
func Int8s(b []byte) []int8 { return view[int8](b) }

// Bytes is the Kotlin `List<Byte>` / `ByteArray` b, a `[]int8`, as a Go `[]byte` (the same memory). It is also a ByteArray given to `Any` (P-235): Go
// code that takes an `any` (`fmt`, `encoding/json`, `database/sql`) sees a `[]byte`.
func Bytes(b []int8) []byte { return view[byte](b) }

// BytesOrNil is a `ByteArray?` given to `Any?` (P-235): the `[]byte` view, or the nil interface for null (a nil slice), which `== null` sees.
func BytesOrNil(b []int8) any {
	if b == nil {
		return nil
	}
	return Bytes(b)
}

// BytesValues is a `Map<K, ByteArray>` given to `Any` (P-235): a map of the `[]byte` views (the map is a copy, the arrays are shared). nil stays nil.
func BytesValues[K comparable](m map[K][]int8) map[K][]byte {
	if m == nil {
		return nil
	}
	out := make(map[K][]byte, len(m))
	for k, b := range m {
		out[k] = Bytes(b)
	}
	return out
}

// Unbytes is the operand of a type test or cast to ByteArray (`a is ByteArray`, `a as ByteArray`, a `when` branch `is ByteArray`, P-235): a Go `[]byte`
// that an `Any` holds (a ByteArray given to Go, or what Go put there: `rows.Scan` into an `Any?`, a value of a `map[string]any`) is the `[]int8` view that
// Kotlin reads; any other value as it is.
func Unbytes(x any) any {
	if b, ok := x.([]byte); ok {
		return Int8s(b)
	}
	return x
}

// assert is the Go type assertion x.(T) of a Kotlin type test or cast (`rt.Is`, `rt.As`, `rt.AsOrNil`, ...), where a Go `[]byte` is also the ByteArray
// that it stands for (P-235): a cast to a type parameter `T` whose argument is ByteArray (`a as T`, the `[]int8`) of an `Any` that holds the `[]byte`
// view succeeds with the `[]int8` view, as it does on the JVM. The fallback costs nothing where the assertion succeeds.
func assert[T any](x any) (T, bool) {
	v, ok := x.(T)
	if !ok {
		v, ok = assertForm[T](x)
	}
	return v, ok
}

// assertForm is the T that x holds in another Go form than T itself (P-582). The generic code of a type parameter meets them: the `[]byte` view of a ByteArray; the box of
// a T, or a MutableList (`*[]int`) where T is the read-only list (`[]int`); and, where T is a nullable type argument whose Go type is a box (`String?` is a
// `*string`), the value, which is what an `any` holds of it: a new box. A read-only list is no MutableList.
func assertForm[T any](x any) (T, bool) {
	var zero T
	if x == nil {
		return zero, false
	}
	if b, isBytes := x.([]byte); isBytes {
		if v, ok := any(Int8s(b)).(T); ok {
			return v, true
		}
	}
	if p, isBox := x.(*T); isBox && p != nil {
		return *p, true
	}
	box := reflect.TypeFor[T]()
	if box.Kind() != reflect.Pointer || reflect.TypeOf(x) != box.Elem() {
		return zero, false
	}
	if k := box.Elem().Kind(); (k == reflect.Slice || k == reflect.Map) && !isCollectionValueClass(box.Elem(), k) {
		return zero, false
	}
	p := reflect.New(box.Elem())
	p.Elem().Set(reflect.ValueOf(x))
	return p.Interface().(T), true
}

// UnsafeString is `ByteArray.unsafeString()` (P-333, MK-01, ADR-0053): the bytes of b as a string without a copy, Go's `unsafe.String`. The string shares b's
// memory: changing b afterwards changes the string, which Go forbids for a string. The caller promises that b is not written again.
func UnsafeString(b []int8) string {
	if len(b) == 0 {
		return ""
	}
	return unsafe.String((*byte)(unsafe.Pointer(unsafe.SliceData(b))), len(b))
}

// UnsafeBytes is `String.unsafeBytes()` (P-333, MK-01): the bytes of s as a ByteArray without a copy, Go's `unsafe.Slice(unsafe.StringData(s), len(s))`. The
// memory of a string is read-only (a literal lives in read-only data): a write to the array is undefined (a crash, or a changed string). The capacity is the length.
func UnsafeBytes(s string) []int8 {
	if s == "" {
		return []int8{}
	}
	return unsafe.Slice((*int8)(unsafe.Pointer(unsafe.StringData(s))), len(s))
}

// AppendString is `ByteBuilder.append(String)` (P-333, MK-02): the UTF-8 bytes of s appended to b, Go's `append(b, s...)` without a temporary `[]byte`.
func AppendString(b []int8, s string) []int8 { return Int8s(append(Bytes(b), s...)) }

// IndexByte is Kotlin's `ByteArray.indexOf(c)`: the index of the first element equal to c, or -1 (`bytes.IndexByte` over the same memory, P-382).
func IndexByte(b []int8, c int8) int { return bytes.IndexByte(view[byte](b), byte(c)) }

// LastIndexByte is Kotlin's `ByteArray.lastIndexOf(c)`: the index of the last element equal to c, or -1 (`bytes.LastIndexByte`, P-382).
func LastIndexByte(b []int8, c int8) int { return bytes.LastIndexByte(view[byte](b), byte(c)) }

// EqualBytes is Kotlin's `a.contentEquals(b)` of two ByteArrays: the same length and elements; nil and empty are equal (`bytes.Equal`, P-382).
func EqualBytes(a, b []int8) bool { return bytes.Equal(view[byte](a), view[byte](b)) }
