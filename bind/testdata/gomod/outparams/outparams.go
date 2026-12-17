// Package outparams holds the cases of the out-parameter spike (P-310,
// bind/internal/outparams): every exported function names its expected
// verdict.
package outparams

import (
	"encoding/json"
	"errors"
	"fmt"
	"reflect"
)

// StoreSwitch: out (a store through a pointer of a type switch).
func StoreSwitch(v any) error {
	switch d := v.(type) {
	case *string:
		*d = "x"
	case *int:
		*d = 1
	}
	return nil
}

// Decode: out (passed on to json.Unmarshal).
func Decode(b []byte, v any) error { return json.Unmarshal(b, v) }

// Wrap: out (passed on to fmt.Sscan through a variadic array built here).
func Wrap(s string, v any) error {
	_, err := fmt.Sscan(s, v)
	return err
}

// ReflectSet: out (reflect Set below Elem).
func ReflectSet(v any) { reflect.ValueOf(v).Elem().SetInt(1) }

// MustPtr: out (an error when the argument is not a pointer).
func MustPtr(v any) error {
	if rv := reflect.ValueOf(v); rv.Kind() != reflect.Pointer || rv.IsNil() {
		return errors.New("not a pointer")
	}
	return nil
}

// TypeCheck: out (a panic when the type is not a pointer).
func TypeCheck(v any) {
	if reflect.TypeOf(v).Kind() != reflect.Pointer {
		panic("pointer wanted")
	}
}

// Print: not out (fmt.Println reads by reflection).
func Print(a ...any) { fmt.Println(a...) }

// Describe: not out (dereferences to read).
func Describe(v any) string {
	rv := reflect.ValueOf(v)
	if rv.Kind() == reflect.Pointer {
		rv = rv.Elem()
	}
	return rv.String()
}

// Kinds: not out (a dispatch over kinds whose default panics).
func Kinds(v any) string {
	switch reflect.ValueOf(v).Kind() {
	case reflect.Struct:
		return "struct"
	case reflect.Map:
		return "map"
	case reflect.Pointer:
		return "pointer"
	}
	panic("unsupported")
}

// SliceSet: not out (writes elements of a slice argument, no pointer).
func SliceSet(x any) { reflect.ValueOf(x).Index(0).Set(reflect.ValueOf(1)) }

func set(v reflect.Value, init bool) {
	if !init {
		return
	}
	v.Elem().SetInt(1)
}

// GuardedOff: not out (the write is behind a flag that is false here).
func GuardedOff(v any) { set(reflect.ValueOf(v), false) }

// GuardedOn: out (the same flag, true).
func GuardedOn(v any) { set(reflect.ValueOf(v), true) }

func scanOne(d any) error {
	if p, ok := d.(*int); ok {
		*p = 7
		return nil
	}
	return errors.New("unsupported")
}

// ScanAll: out (every element of the variadic).
func ScanAll(dest ...any) error {
	for _, d := range dest {
		if err := scanOne(d); err != nil {
			return err
		}
	}
	return nil
}

// Later: out (the write is in a closure).
func Later(v any) func() { return func() { *v.(*int) = 1 } }

// Boxed: out (v is a captured variable that is reassigned: a heap cell).
func Boxed(v any) {
	defer func() { v = nil }()
	*v.(*int) = 3
}

// Even and Odd: out (mutual recursion; the write is in Odd).
func Even(v any, n int) {
	if n > 0 {
		Odd(v, n-1)
	}
}

// Odd: out.
func Odd(v any, n int) {
	if n == 0 {
		*v.(*int) = 1
		return
	}
	Even(v, n-1)
}

// Thing is a struct.
type Thing struct{ N int }

// Touch: not out (mutates a struct, which Kotlin passes as a pointer anyway).
func Touch(v any) {
	if p, ok := v.(*Thing); ok {
		p.N++
	}
}

// Unmarshaler is an interface.
type Unmarshaler interface{ Into(v any) error }

// ViaIface: not out, opaque (an interface method call).
func ViaIface(u Unmarshaler, v any) error { return u.Into(v) }

// FillSlice: not out, fills the variadic slice itself.
func FillSlice(dest ...any) {
	for i := range dest {
		dest[i] = i
	}
}

// Dec has a method.
type Dec struct{}

// Decode: out (a method).
func (d *Dec) Decode(v any) error { return StoreSwitch(v) }

var kept *string

// IntVar: written.
func IntVar(p *int) { *p = 1 }

// Keep: stored.
func Keep(p *string) { kept = p }

// Read: read-only.
func Read(p *int) int { return *p }

// Joined: out (both branches of the failure join before the return).
func Joined(v any, verbose bool) error {
	if reflect.ValueOf(v).Kind() != reflect.Pointer {
		if verbose {
			fmt.Println("not a pointer")
		}
		return errors.New("pointer wanted")
	}
	return nil
}

// Lenient: not out (the non-pointer branch can succeed).
func Lenient(v any, strict bool) error {
	if reflect.ValueOf(v).Kind() != reflect.Pointer {
		if strict {
			return errors.New("pointer wanted")
		}
	}
	return nil
}

// Enc has an error field.
type Enc struct{ err error }

// Encode: not out (the non-pointer path returns a field that may be nil, gob.Encoder.EncodeValue).
func (e *Enc) Encode(v any) error {
	if rv := reflect.ValueOf(v); rv.Kind() == reflect.Pointer && rv.IsNil() {
		panic("nil pointer")
	}
	return e.err
}

var errNotPtr = errors.New("pointer wanted")

// Sentinel: out (returns a sentinel error when the argument is not a pointer).
func Sentinel(v any) error {
	if reflect.ValueOf(v).Kind() != reflect.Pointer {
		return errNotPtr
	}
	return nil
}

// Wrapped: out (returns fmt.Errorf when the argument is not a pointer).
func Wrapped(v any) (int, error) {
	if reflect.ValueOf(v).Kind() != reflect.Pointer {
		return 0, fmt.Errorf("%T is not a pointer", v)
	}
	return 1, nil
}
