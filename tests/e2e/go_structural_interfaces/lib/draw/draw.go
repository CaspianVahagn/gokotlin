// Package draw declares interfaces that the types of shapes satisfy; neither package imports the other.
package draw

// Speaker has the method set of base.Speaker.
type Speaker interface{ Speak() string }

// Setter is a flag.Value-like interface.
type Setter interface{ Set(s string) error }

// Secret is met by promotion.
type Secret interface{ Secret() string }

// Sealed has an unexported method.
type Sealed interface {
	Speak() string
	sealed()
}

// Writer2 has two methods of shapes.Dog.
type Writer2 interface {
	Write(p []byte) (int, error)
	Speak() string
}

// Say calls the interface.
func Say(s Speaker) string {
	if s == nil {
		return "nil"
	}
	return s.Speak()
}

func SetIt(s Setter) error { return s.Set("x") }

type Accessor[T any] interface{ Get() T }
