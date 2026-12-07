// Package widgets is the shape of a builder library such as charm.land/huh: generic struct types that are used as
// values (P-108), a non-generic interface that they implement for every type argument, and a generic interface.
package widgets

import "fmt"

// Field is what a form holds.
type Field interface {
	GetTitle() string
	Run() error
}

// Accessor reads and writes a value (huh.Accessor).
type Accessor[T any] interface {
	Get() T
	Set(value T)
}

// Option is one choice of a Select.
type Option[T any] struct {
	Key   string
	Value T
}

// NewOption returns an option.
func NewOption[T any](key string, value T) Option[T] { return Option[T]{Key: key, Value: value} }

// NewOptions returns an option for each value (huh.NewOptions): a result that is a slice of structs by value.
func NewOptions[T comparable](values ...T) []Option[T] {
	out := make([]Option[T], len(values))
	for i, v := range values {
		out[i] = Option[T]{Key: fmt.Sprint(v), Value: v}
	}
	return out
}

// Select picks one of its options.
type Select[T comparable] struct {
	title    string
	options  []Option[T]
	value    *T
	accessor Accessor[T]
	validate func(T) error
	pick     int
}

// NewSelect returns an empty select.
func NewSelect[T comparable]() *Select[T] { return &Select[T]{} }

// Title sets the title.
func (s *Select[T]) Title(title string) *Select[T] { s.title = title; return s }

// Options sets the options.
func (s *Select[T]) Options(options ...Option[T]) *Select[T] { s.options = options; return s }

// OptionsFunc sets the options from a function (huh's OptionsFunc): a func whose result is a slice of structs by value.
func (s *Select[T]) OptionsFunc(f func() []Option[T]) *Select[T] { s.options = f(); return s }

// Count is the number of options.
func (s *Select[T]) Count() int { return len(s.options) }

// Value binds the picked value to a variable.
func (s *Select[T]) Value(value *T) *Select[T] { s.value = value; return s }

// Accessor binds the picked value to an accessor.
func (s *Select[T]) Accessor(accessor Accessor[T]) *Select[T] { s.accessor = accessor; return s }

// Validate sets the check of the picked value.
func (s *Select[T]) Validate(validate func(T) error) *Select[T] { s.validate = validate; return s }

// Pick chooses the option at index (a user would press keys).
func (s *Select[T]) Pick(index int) *Select[T] { s.pick = index; return s }

// GetTitle is the title.
func (s *Select[T]) GetTitle() string { return s.title }

// Run picks the chosen option into the variable or the accessor.
func (s *Select[T]) Run() error {
	if s.pick < 0 || s.pick >= len(s.options) {
		return fmt.Errorf("%s: no option %d", s.title, s.pick)
	}
	v := s.options[s.pick].Value
	if s.validate != nil {
		if err := s.validate(v); err != nil {
			return err
		}
	}
	if s.value != nil {
		*s.value = v
	}
	if s.accessor != nil {
		s.accessor.Set(v)
	}
	return nil
}

// Text is a field that is no generic.
type Text struct{ title string }

// NewText returns a text field.
func NewText(title string) *Text { return &Text{title: title} }

// GetTitle is the title.
func (t *Text) GetTitle() string { return t.title }

// Run does nothing.
func (t *Text) Run() error { return nil }

// Form runs its fields.
type Form struct{ fields []Field }

// NewForm returns a form of fields.
func NewForm(fields ...Field) *Form { return &Form{fields: fields} }

// Run runs every field and stops at the first error.
func (f *Form) Run() error {
	for _, field := range f.fields {
		if err := field.Run(); err != nil {
			return err
		}
	}
	return nil
}
