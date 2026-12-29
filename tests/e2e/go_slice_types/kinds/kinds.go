// Package kinds has one defined slice type with methods for every kind of element that Kotlin holds in its own way.
package kinds

import (
	"errors"
	"fmt"
	"strings"
)

// Names has plain elements.
type Names []string

// Join joins the names.
func (n Names) Join(sep string) string { return strings.Join(n, sep) }

// Upper changes the elements in place.
func (n Names) Upper() {
	for i, x := range n {
		n[i] = strings.ToUpper(x)
	}
}

// Drop consumes the first element.
func (n *Names) Drop() { *n = (*n)[1:] }

// Pop takes the last element out.
func (n *Names) Pop() string {
	x := (*n)[len(*n)-1]
	*n = (*n)[:len(*n)-1]
	return x
}

// IsNil tells whether the slice is nil.
func (n Names) IsNil() bool { return n == nil }

// Codes has elements that Kotlin holds wider.
type Codes []uint32

// Sum adds them.
func (c Codes) Sum() int {
	s := 0
	for _, x := range c {
		s += int(x)
	}
	return s
}

// Point is a struct held by value.
type Point struct{ X, Y int }

// Path has structs by value.
type Path []Point

// Text prints it.
func (p Path) Text() string { return fmt.Sprint([]Point(p)) }

// Refs has pointers to structs.
type Refs []*Point

// Shift changes the points themselves.
func (r Refs) Shift() {
	for _, p := range r {
		p.X++
	}
}

// Errs has errors.
type Errs []error

// Joined joins them.
func (e Errs) Joined() string { return errors.Join(e...).Error() }

// Shape is an interface.
type Shape interface{ Area() int }

// Shapes has interface values.
type Shapes []Shape

// Total adds the areas.
func (s Shapes) Total() int {
	t := 0
	for _, x := range s {
		t += x.Area()
	}
	return t
}

// Raw has bytes.
type Raw []byte

// Text is the text.
func (r Raw) Text() string { return string(r) }

// Chunks has byte slices.
type Chunks [][]byte

// Fill writes into the chunks.
func (c Chunks) Fill(b byte) {
	for _, x := range c {
		for i := range x {
			x[i] = b
		}
	}
}

// Clear sets the elements to nil, as net.Buffers.WriteTo does.
func (c *Chunks) Clear() {
	for i := range *c {
		(*c)[i] = nil
	}
	*c = (*c)[:0]
}

// Hooks has functions that can fail.
type Hooks []func(string) error

// Run calls them until one fails.
func (h Hooks) Run(s string) error {
	for _, f := range h {
		if err := f(s); err != nil {
			return err
		}
	}
	return nil
}

// Set is generic.
type Set[T comparable] []T

// Has tells whether x is in the set.
func (s Set[T]) Has(x T) bool {
	for _, y := range s {
		if x == y {
			return true
		}
	}
	return false
}

// Any has values of any type.
type Any []any

// Show prints them with their types.
func (a Any) Show() string {
	var b strings.Builder
	for _, x := range a {
		fmt.Fprintf(&b, "%T;", x)
	}
	return b.String()
}

// Holder has a field of a defined slice type.
type Holder struct{ Out Chunks }

// Total takes the type as a parameter and gives it back.
func Total(c Chunks) (Chunks, int) {
	n := 0
	for _, x := range c {
		n += len(x)
	}
	return c, n
}
