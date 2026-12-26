// Package base declares the types that package shapes has aliases of.
package base

// Point is a struct of another package.
type Point struct{ X, Y int }

// Sum adds the coordinates.
func (p *Point) Sum() int { return p.X + p.Y }

// Dot is an alias in the package of its type.
type Dot = Point

// Namer is an interface.
type Namer interface{ Name() string }

// Ticks is a defined number.
type Ticks int

// Twice doubles t.
func (t Ticks) Twice() Ticks { return t * 2 }
