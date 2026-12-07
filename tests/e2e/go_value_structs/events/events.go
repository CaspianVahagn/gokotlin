// Package events is the shape of Bubble Tea's messages (P-105, Q446, Q447): a named empty interface, structs that Go sends by value, and a struct that it sends as a pointer.
package events

import "fmt"

// Event is a named empty interface (uv.Event).
type Event interface{}

// Msg is an alias of it (tea.Msg).
type Msg = Event

// Key is sent by value; its methods have value receivers (tea.KeyPressMsg).
type Key struct{ Code string }

// String implements fmt.Stringer.
func (k Key) String() string { return "key " + k.Code }

// Tick is sent by value (spinner.TickMsg).
type Tick struct{ N int }

// Rune is a struct with a pointer-receiver method: Go sends it as a pointer.
type Rune struct{ R string }

// Show has a pointer receiver.
func (r *Rune) Show() string { return "rune " + r.R }

// Messages is what a program receives: values and a pointer, in one slice.
func Messages() []Msg { return []Msg{Key{"a"}, Tick{1}, &Rune{"x"}, "text", 42} }

// Describe is what Go itself says about a message.
func Describe(m Msg) string {
	switch v := m.(type) {
	case Key:
		return "Key " + v.Code
	case Tick:
		return fmt.Sprint("Tick ", v.N)
	case *Rune:
		return "*Rune " + v.R
	default:
		return fmt.Sprintf("other %v", v)
	}
}

// NewKey returns a message that Go holds by value.
func NewKey(code string) Msg { return Key{code} }

// Pass hands a message back.
func Pass(m Msg) Msg { return m }

// Names describes every message of a slice (a []Msg parameter, Q471).
func Names(ms []Msg) []string {
	out := make([]string, 0, len(ms))
	for _, m := range ms {
		out = append(out, Describe(m))
	}
	return out
}

// Run calls a command, a func() Msg (tea.Cmd), and describes what it returns.
func Run(cmd func() Msg) string { return Describe(cmd()) }

// Batch is what a program returns: a func that produces several messages.
func Batch(cmd func() []Msg) []string { return Names(cmd()) }

// Holder keeps a message in a field of the empty interface type.
type Holder struct{ Last Msg }

// Say describes the held message.
func (h *Holder) Say() string { return Describe(h.Last) }
