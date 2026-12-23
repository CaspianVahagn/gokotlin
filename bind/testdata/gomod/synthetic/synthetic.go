// Package synthetic is the S5-02 fixture for interface satisfaction.
package synthetic

import "unsafe"

// Speaker is satisfied through value receivers.
type Speaker interface{ Speak() string }

// Closer is satisfied through pointer receivers only.
type Closer interface{ Close() error }

// Empty is skipped (every type satisfies it).
type Empty interface{}

// Number is a constraint-only interface and is skipped.
type Number interface{ ~int | ~float64 }

// Sealed has an unexported method.
type Sealed interface{ sealed() }

// Generic interfaces are skipped.
type Getter[T any] interface{ Get() T }

// Dog speaks via a value receiver, so T and *T satisfy Speaker.
type Dog struct{}

func (Dog) Speak() string { return "woof" }

// File closes via a pointer receiver, so only *File satisfies Closer.
type File struct{}

func (*File) Close() error { return nil }

// Rock satisfies nothing.
type Rock struct{}

func (Rock) Weight() int { return 1 }

// Both satisfies Speaker by value and Closer by pointer.
type Both struct{}

func (Both) Speak() string { return "" }
func (*Both) Close() error { return nil }

// Impl satisfies the sealed interface (same package).
type Impl struct{}

func (Impl) sealed() {}

// Box is generic; its method set does not mention T beyond Get, so it satisfies no interface here.
type Box[T any] struct{ V T }

func (b Box[T]) Get() T { return b.V }

// Name is a non-struct named type with a value method.
type Name string

func (n Name) Speak() string { return string(n) }

// RawPtr is untranslatable but still recorded.
var RawPtr unsafe.Pointer

// Sum is generic and variadic.
func Sum[T Number](xs ...T) T {
	var s T
	for _, x := range xs {
		s += x
	}
	return s
}

// Pen is generic and speaks through a pointer receiver for every T: it is a Speaker, via the pointer (P-108).
type Pen[T comparable] struct{ v T }

func (p *Pen[T]) Speak() string { return "pen" }

// Set mentions T, which does not matter for Speaker.
func (p *Pen[T]) Set(v T) *Pen[T] { p.v = v; return p }

// Slot is generic and Speaks with a value receiver; Speak returns T's string for T = string only, so no interface is satisfied by every T.
type Slot[T any] struct{ v T }

func (s Slot[T]) Speak() T { return s.v }

// Peek names the type parameter of its receiver differently from the declaration of Slot (P-441).
func (s Slot[Elem]) Peek(def Elem) []Elem { return []Elem{s.v, def} }
