// Package cb is the shape of Bubble Tea's tea.Tick (P-110, Q449): Go functions whose callback takes a struct by value (and returns one).
package cb

import "time"

// Msg is what a command produces.
type Msg = any

// Cmd is a defined function type (tea.Cmd).
type Cmd func() Msg

// Point is a struct that Go passes and returns by value.
type Point struct{ X, Y int }

// Stamp is a fixed time that makes the output deterministic.
var Stamp = time.Date(2026, 12, 7, 10, 30, 0, 0, time.UTC)

// Tick calls fn with the time when the command runs (tea.Tick).
func Tick(d time.Duration, fn func(time.Time) Msg) Cmd {
	return func() Msg { return fn(Stamp.Add(d)) }
}

// Visit calls f with a point by value.
func Visit(p Point, f func(Point) string) string { return f(p) }

// Shift calls f with a point by value and takes a point back.
func Shift(p Point, f func(Point) Point) Point { return f(p) }

// Both has two struct parameters of different kinds.
func Both(p Point, t time.Time, f func(Point, time.Time) string) string { return f(p, t) }

// Handler holds a callback that Kotlin reads.
type Handler struct{ OnPoint func(Point) Point }

// NewHandler doubles a point.
func NewHandler() *Handler {
	return &Handler{OnPoint: func(p Point) Point { return Point{p.X * 2, p.Y * 2} }}
}
