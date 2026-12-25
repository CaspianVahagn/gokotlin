// Package methodsets is the P-540 fixture for method sets as text.
package methodsets

import "io"

// Bytes is an alias: identical to []byte.
type Bytes = []byte

// Plain has no methods.
type Plain struct{ N int }

// Shapes has a type of every form in its signatures.
type Shapes struct{}

func (*Shapes) Alias(b Bytes, r rune) (v any, err error)                                   { return nil, nil }
func (*Shapes) Chans(a chan int, b <-chan int, c chan<- chan int)                          {}
func (*Shapes) Funcs(yield func(n int, rest ...string) (ok bool), m map[string][4]*Shapes) {}
func (*Shapes) Lit(s struct {
	A int `k:"k"`
	Plain
	b string
}) interface {
	x()
	io.Closer
} {
	return nil
}
func (*Shapes) hidden() {}

// Level is a defined type with a value and a pointer receiver.
type Level int

func (l Level) String() string      { return "" }
func (l *Level) Set(s string) error { return nil }

// Both is the same as a struct.
type Both struct{}

func (Both) String() string      { return "" }
func (*Both) Set(s string) error { return nil }

type inner struct{ Both }

func (inner) only() {}

// Promoted has the methods of an unexported embedded struct and of what that embeds.
type Promoted struct{ inner }

type other struct{}

func (other) only()               {}
func (other) String() string      { return "" }
func (*other) Set(s string) error { return nil }

type flat struct{}

func (flat) only()               {}
func (flat) String() string      { return "" }
func (*flat) Set(s string) error { return nil }

// Ambiguous has every method twice at one depth: Go promotes none.
type Ambiguous struct {
	flat
	other
}

// Pair is generic.
type Pair[A, B any] struct {
	a A
	b B
}

func (p *Pair[X, Y]) First() X          { return p.a }
func (p *Pair[X, Y]) Second(x X, y Y) Y { return p.b }

// Number is a constraint.
type Number interface{ ~int }

// Getter is generic.
type Getter[T any] interface{ Get() T }

// Wide embeds an interface of another package and is sealed.
type Wide interface {
	io.ReadCloser
	seal()
}
