// Package shapes has functions with pointers to type aliases (P-643).
package shapes

import (
	"errors"
	"strings"

	"example.com/lib/base"
	"example.com/lib/internal/buf"
)

// Own is a struct of this package, OwnAlias another name of it.
type Own struct{ N int }

type OwnAlias = Own

// Aliases of a type of another package, one of them through an alias of that package.
type (
	Far     = base.Point
	Farther = base.Dot
)

// Buffer is the only name that another module has for the type.
type Buffer = buf.Buffer

type secret struct{ code int }

// Secret is the only name that another package has for the type.
type Secret = secret

// Aliases of types that are no struct.
type (
	Text  = string
	Row   = []int
	Ticks = base.Ticks
	Namer = base.Namer
	Ptr   = *Own
)

// Pair is generic, Both an alias with the same type parameter, Ints one instance.
type Pair[T any] struct{ A, B T }

type Both[T any] = Pair[T]

type Ints = Pair[int]

func NewOwn() *OwnAlias { return &Own{N: 1} }

func NewFar(x, y int) *Far { return &base.Point{X: x, Y: y} }

func Move(p *Farther, dx int) *Farther {
	if p == nil {
		return nil
	}
	return &base.Point{X: p.X + dx, Y: p.Y}
}

func NewBuffer(size int) *Buffer { return buf.New(size) }

// OpenBuffer fails for an empty name.
func OpenBuffer(name string) (*Buffer, error) {
	if name == "" {
		return nil, errors.New("no name")
	}
	return buf.New(len(name)), nil
}

func SizeOf(b *Buffer) int {
	if b == nil {
		return -1
	}
	return buf.Size(b)
}

func Buffers(n int) []*Buffer {
	var out []*Buffer
	for i := range n {
		out = append(out, buf.New(i))
	}
	return out
}

func EachBuffer(bs []*Buffer, f func(*Buffer) int) int {
	sum := 0
	for _, b := range bs {
		sum += f(b)
	}
	return sum
}

func NewSecret(code int) *Secret { return &secret{code: code} }

func CodeOf(s *Secret) int { return s.code }

func NewText(s string) *Text { return &s }

func Shout(s *Text) string {
	if s == nil {
		return "nothing"
	}
	return strings.ToUpper(*s)
}

func Grow(r *Row) { *r = append(*r, len(*r)) }

func NewTicks(n int) *Ticks {
	t := base.Ticks(n)
	return &t
}

func NewInts(a, b int) *Ints { return &Pair[int]{A: a, B: b} }

func Swap(p *Both[int]) *Both[int] { return &Pair[int]{A: p.B, B: p.A} }

// Rename has no Kotlin form: a pointer to an interface.
func Rename(n *Namer) {}

// Retake has no Kotlin form: a pointer to a pointer.
func Retake(p *Ptr) {}

// Holder has fields that are pointers to aliases.
type Holder struct {
	Own    *OwnAlias
	Far    *Farther
	Buffer *Buffer
	Name   *Text
}

func NewHolder() *Holder { return &Holder{Own: NewOwn(), Buffer: buf.New(7)} }

// With is a builder step whose result is an alias of its receiver.
func (o *Own) With(n int) *OwnAlias { o.N += n; return o }

// Loan has no Kotlin form: a pointer to an interface.
func (o *Own) Loan(n *Namer) {}

// Badge gets the fields and methods of Own through its alias.
type Badge struct {
	*OwnAlias
	Title string
}

func NewBadge(title string) *Badge { return &Badge{OwnAlias: NewOwn(), Title: title} }

// Painter is implemented by Kotlin.
type Painter interface {
	Paint(b *Buffer, at *Far) *OwnAlias
}

func Run(p Painter) int { return p.Paint(buf.New(5), &base.Point{X: 2, Y: 3}).N }
