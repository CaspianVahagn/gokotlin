// Package sigs is the target of a generic alias (coregx/signals): Signal is an interface.
package sigs

// Signal holds a value.
type Signal[T any] interface {
	Get() T
	Set(v T)
}

type signal[T any] struct{ v T }

func (s *signal[T]) Get() T  { return s.v }
func (s *signal[T]) Set(v T) { s.v = v }

// New makes a signal.
func New[T any](v T) Signal[T] { return &signal[T]{v: v} }
