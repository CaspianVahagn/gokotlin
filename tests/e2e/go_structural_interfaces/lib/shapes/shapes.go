// Package shapes knows nothing of draw.
package shapes

import (
	"errors"
	"example.com/lib/base"
)

// Dog speaks.
type Dog struct{ N string }

func (d *Dog) Speak() string {
	if d == nil {
		return "nil dog"
	}
	return "woof " + d.N
}

// Visit takes an interface and a pointer.
func (d *Dog) Visit(s base.Speaker, p *base.Pen) string {
	r := d.N
	if s != nil {
		r += "+" + s.Speak()
	}
	if p != nil {
		r += "+" + p.Name
	}
	return r
}

// Find may give nil.
func (d *Dog) Find(name string) *base.Pen {
	if name == "" {
		return nil
	}
	return &base.Pen{Name: name}
}

// Load can fail.
func (d *Dog) Load(name string) (*base.Pen, error) {
	if name == "" {
		return nil, errors.New("no name")
	}
	return &base.Pen{Name: name}, nil
}

// Write is a writer.
func (d *Dog) Write(p []byte) (int, error) { d.N += string(p); return len(p), nil }

// Level is a defined int with a value and a pointer method.
type Level int

const (
	Low Level = iota
	High
)

func (l Level) Speak() string       { return "level" }
func (l *Level) Set(s string) error { *l = High; return nil }

// Name is a defined string.
type Name string

// Weight is a defined float.
type Weight float64

// On is a bool.
type On bool

// ID is an array.
type ID [4]byte

// Case has its own Equals.
type Case string

func (c Case) Equals(o any) bool { return true }

// Box is generic.
type Box[T any] struct{ V T }

func (b *Box[T]) Speak() string { return "box" }

// Kennel embeds.
type Kennel struct {
	*Dog
	size int
}

type hidden struct{}

func (hidden) Secret() string { return "s" }

// Safe promotes the method of an unexported type.
type Safe struct{ hidden }

type other struct{}

func (other) Secret() string { return "o" }

// Clash has Secret twice at one depth: Go promotes neither.
type Clash struct {
	hidden
	other
}

// Big is an interface with more methods than draw.Speaker.
type Big interface {
	Speak() string
	Set(s string) error
}

type big struct{}

func (big) Speak() string      { return "big" }
func (big) Set(s string) error { return nil }

func NewBig() Big { return big{} }

func Levels() map[Level]string   { return map[Level]string{Low: "low", High: "high"} }
func Named(m map[Name]int) int   { return m["a"] }
func Weights() map[Weight]string { return map[Weight]string{1.5: "x"} }

func ToName(s string) Name { return Name(s) }

const Yes On = true
const Nm Name = "nm"
