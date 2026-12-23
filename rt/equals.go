package rt

import (
	"fmt"
	"math"
	"reflect"
	"strings"
	"sync"
	"unsafe"
)

// Equaler is a class of the program that overrides Kotlin's equals(): the generated method Equals (S3-12, D20).
type Equaler interface {
	Equals(other any) bool
}

// Equals is Kotlin's `a == b` of two values of type Any or of an interface of the program (S3-12). Null is equal only to null. A value that
// has an Equals method decides itself; any other value is equal to a value of the same comparable Go type that holds the same value (so 1
// and int64(1) differ, as the boxes of Int and Long do in Kotlin, and two class instances without equals are equal only when they are the same
// pointer). A typed nil pointer is null too, so it never reaches the method of a nil receiver. Floats compare by their bits, as Kotlin's boxed
// equals does: NaN equals NaN and -0.0 differs from 0.0 (Q105; the primitive `==` of statically typed Double operands stays IEEE). A Go struct value
// whose type == cannot compare (`slog.Attr`) is equal to one of the same type with the same contents (reflect.DeepEqual, P-270). A function value
// is equal only to itself, by identity as in Kotlin, and a nil one is null (P-461).
func Equals(a, b any) bool {
	a, b = unOpt(a), unOpt(b)
	if isNilValue(a) || isNilValue(b) {
		return isNull(a) && isNull(b)
	}
	if e, ok := a.(Equaler); ok {
		return e.Equals(b)
	}
	// the Go error itself (`e.err`, an `Any`) against a GoError (`eof`, a Go error value read as `GoError?`): the GoError decides, by Go's `==` of the errors (P-388)
	if _, ok := b.(GoError); ok {
		if e, ok := b.(Equaler); ok {
			return e.Equals(a)
		}
	}
	if ca, ok := collectionOf(a); ok {
		cb, ok := collectionOf(b)
		return ok && collectionEquals(ca, cb)
	}
	// the box of a nullable value type (`Int?` is a `*int`, S3-09) compares by its value, also with the value itself (an `Int?` and an `Any` that hold 5
	// are equal, P-195); a class reference compares by identity (a generic `T` may be either, ADR-0003)
	a, b = unbox(a), unbox(b)
	ta, tb := reflect.TypeOf(a), reflect.TypeOf(b)
	if ta != tb {
		return isNull(a) && isNull(b) // two nil functions of different types are both null
	}
	// a Go struct by value that Go cannot compare with == (`slog.Attr`), which Go or Kotlin put into an `any` (P-105, P-270): equal by its contents, so
	// `xs.contains(attr)` of a `List<Any>` finds the struct that Kotlin stored there
	if !ta.Comparable() {
		if ta.Kind() == reflect.Func {
			return funcValue(a) == funcValue(b)
		}
		return ta.Kind() == reflect.Struct && reflect.DeepEqual(a, b)
	}
	return scalarEqual(a, b)
}

// Same is Kotlin's `a === b` of two values of a type parameter (P-447, NG-001), whatever the type argument is. Two references are the same when they are one object:
// one pointer, one list, array or map (the same backing memory and length, as SameArray), one function value. A value type has no identity of its own in Go: numbers,
// strings, enums and value classes, also in the box of a nullable one, are the same when they are equal. Null is the same only as null. A Go error is wrapped each time it is read, so
// two GoErrors are the same when they are the same Go error.
func Same(a, b any) bool {
	a, b = unOpt(a), unOpt(b)
	if isNilValue(a) || isNilValue(b) {
		return isNull(a) && isNull(b)
	}
	if _, ok := a.(GoError); ok {
		return Equals(a, b)
	}
	a, b = unbox(a), unbox(b)
	va, vb := reflect.ValueOf(a), reflect.ValueOf(b)
	if va.Type() != vb.Type() {
		return false
	}
	if isCollectionValueClass(va.Type(), va.Kind()) {
		return Equals(a, b)
	}
	switch va.Kind() {
	case reflect.Pointer, reflect.Chan, reflect.UnsafePointer:
		return a == b
	case reflect.Slice:
		return va.IsNil() == vb.IsNil() && va.Len() == vb.Len() && va.UnsafePointer() == vb.UnsafePointer()
	case reflect.Map:
		return va.UnsafePointer() == vb.UnsafePointer()
	case reflect.Func:
		return funcValue(a) == funcValue(b)
	}
	return Equals(a, b)
}

// funcValue is the closure that the function value f points to, nil for a nil func: two reads of one function value have the same, two closures of one func
// literal that captured their own variables do not (reflect's Pointer is their common code). f must hold a func: it is the data word of the interface.
func funcValue(f any) unsafe.Pointer {
	return (*[2]unsafe.Pointer)(unsafe.Pointer(&f))[1]
}

// isNull reports whether v is Kotlin's null: what isNilValue is, or a nil function (a `(() -> Unit)?` that Go holds in an `any`).
func isNull(v any) bool {
	if isNilValue(v) {
		return true
	}
	rv := reflect.ValueOf(v)
	return rv.Kind() == reflect.Func && rv.IsNil()
}

// unbox is the value in the box v of a nullable value type (a non-nil pointer to a Kotlin primitive or an enum, `*int` for `Int?`), any other v as it is.
func unbox(v any) any {
	if rv := reflect.ValueOf(v); rv.Kind() == reflect.Pointer && !rv.IsNil() && isScalarKind(rv.Elem().Kind()) {
		return rv.Elem().Interface()
	}
	return v
}

// scalarEqual is `a == b` of two values of the same comparable type, with floats compared by their bits (Q105).
func scalarEqual(a, b any) bool {
	switch reflect.ValueOf(a).Kind() {
	case reflect.Float64:
		return math.Float64bits(reflect.ValueOf(a).Float()) == math.Float64bits(reflect.ValueOf(b).Float())
	case reflect.Float32:
		return math.Float32bits(float32(reflect.ValueOf(a).Float())) == math.Float32bits(float32(reflect.ValueOf(b).Float()))
	}
	return a == b
}

// isScalarKind reports whether k is the kind of a Kotlin primitive or of an enum (an integer): what a box of a nullable value type holds.
func isScalarKind(k reflect.Kind) bool {
	switch k {
	case reflect.Bool, reflect.String, reflect.Int, reflect.Int8, reflect.Int16, reflect.Int32, reflect.Int64,
		reflect.Uint, reflect.Uint8, reflect.Uint16, reflect.Uint32, reflect.Uint64, reflect.Float32, reflect.Float64:
		return true
	}
	return false
}

// isCollectionValueClass reports whether e (of the kind k) is a value class whose value is no Go scalar (S3-14, P-228, Q579): a named slice, map,
// function or channel type (`type Ids []int` of `value class Ids(val xs: List<Int>)`) with methods on its value (its generated String, HashCode and
// Equals), so that a pointer to it is the box of a nullable value type (`Ids?`, a `*Ids`) as a `*int` is. An unnamed or method-less slice or map
// type is no value class, and no box of Kotlin points to one.
func isCollectionValueClass(e reflect.Type, k reflect.Kind) bool {
	return (k == reflect.Slice || k == reflect.Map || k == reflect.Func || k == reflect.Chan) && e.NumMethod() > 0
}

// EqualsRef is `a == b` of two nullable class references, the Go pointers of classes of the program (S3-12): null is equal only to null, and
// otherwise the Equals of the class decides (a class without equals compares the pointers).
func EqualsRef[T comparable](a, b T) bool {
	var zero T
	if a == zero || b == zero {
		return a == zero && b == zero
	}
	return Equals(a, b)
}

// ToString is Kotlin's `x.toString()` and `"$x"` of a value of type Any or of an interface of the program (S3-12): "null" for null, the String
// method of a value that has one, and the Kotlin text of the primitive types (a Double prints `5.0`, a Char its character). A class instance
// without a toString prints `ClassName@hash` as Kotlin does, with the hex of HashCode (the identity hash, the address of the object, so it differs per run).
func ToString(v any) string {
	v = unOpt(v)
	if isNilValue(v) {
		return "null"
	}
	switch x := v.(type) {
	case fmt.Stringer:
		return x.String()
	case float64:
		return FormatDouble(x)
	case float32:
		return FormatFloat(x)
	case rune:
		return string(x)
	case struct{}:
		return "kotlin.Unit" // Unit as a type argument is struct{} (D9, ADR-0003)
	}
	if rv, ok := collectionOf(v); ok {
		return collectionString(rv)
	}
	if rv := reflect.ValueOf(v); rv.Kind() == reflect.Pointer {
		switch {
		case rv.Elem().Kind() == reflect.Struct:
			return fmt.Sprintf("%s@%x", className(rv.Elem().Type()), uint32(HashCode(v)))
		case isScalarKind(rv.Elem().Kind()):
			return ToString(rv.Elem().Interface()) // the box of `Int?` prints its value (a generic `T` instantiated by `Int?`, ADR-0003)
		}
	}
	// a defined float type without String() and Error() (P-444): the text of its underlying value, `1.0` as Kotlin's Double
	if _, isErr := v.(error); !isErr {
		switch rv := reflect.ValueOf(v); rv.Kind() {
		case reflect.Float64:
			return FormatDouble(rv.Float())
		case reflect.Float32:
			return FormatFloat(float32(rv.Float()))
		}
	}
	return fmt.Sprint(v)
}

// classNames maps the Go struct of a class whose Go name is not its Kotlin name (an open class `AnimalBase`, an object `counter`, a nested class `BoxItem`)
// to the Kotlin name that `ClassName@hash` prints (Q194). It is filled by the generated `init` functions and only read where ToString prints a class
// without a toString, never on a hot path.
var classNames sync.Map // reflect.Type -> string

// RegisterClassName tells ToString that the struct that p points to (`new(AnimalBase)`) is the Kotlin class [name]. The generated code calls it at program start,
// only for a class whose Go name differs from its Kotlin name.
func RegisterClassName(p any, name string) {
	classNames.Store(reflect.TypeOf(p).Elem(), name)
}

// className is the Kotlin simple name of the class whose struct is t: the registered name, else the name of the Go type without its type arguments.
func className(t reflect.Type) string {
	if n, ok := classNames.Load(t); ok {
		return n.(string)
	}
	n := t.Name()
	if i := strings.IndexByte(n, '['); i >= 0 {
		n = n[:i]
	}
	return n
}

// isNilValue reports whether v is the nil interface or an interface holding a nil pointer, which both are Kotlin's null.
func isNilValue(v any) bool {
	v = unOpt(v)
	if v == nil {
		return true
	}
	rv := reflect.ValueOf(v)
	return rv.Kind() == reflect.Pointer && rv.IsNil()
}

// unOpt is the value inside an Opt (nil when null), the value that a view such as WidenIterable or PtrIterable shows (P-208, P-215: equals, hashCode
// and toString are those of the object itself, also through a view of a view), any other value as it is.
func unOpt(v any) any {
	switch o := v.(type) {
	case optValue:
		return o.optAny()
	case viewOf:
		return Unview(o)
	}
	return v
}
