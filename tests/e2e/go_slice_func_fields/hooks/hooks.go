// Package hooks has the slice fields of Go APIs such as paho.golang: callbacks, errors and options that are structs by value (P-443).
package hooks

import (
	"fmt"
	"strings"
)

// Received is what a callback gets, by value.
type Received struct {
	Topic   string
	Handled bool
}

// Option is one subscription.
type Option struct {
	Topic string
	QoS   byte
}

// Config holds the slices.
type Config struct {
	OnReceived []func(Received) (bool, error)
	OnText     []func(string, []byte) error
	OnClose    []func()
	Rename     []func(string) string
	Errors     []error
	Options    []Option
}

// Default is a package variable.
var Default []Option

// Fire calls every callback.
func (c *Config) Fire(topic string) string {
	var sb strings.Builder
	handled := false
	for _, f := range c.OnReceived {
		ok, err := f(Received{Topic: topic, Handled: handled})
		handled = handled || ok
		fmt.Fprintf(&sb, "%v %v;", ok, err)
	}
	for _, f := range c.OnText {
		fmt.Fprintf(&sb, "%v;", f(topic, []byte("body")))
	}
	for _, f := range c.Rename {
		sb.WriteString(f(topic) + ";")
	}
	for _, f := range c.OnClose {
		f()
	}
	return sb.String()
}

// Text shows the values.
func (c *Config) Text() string { return fmt.Sprint(c.Options, c.Errors, Default) }

// AddGo adds a callback of Go.
func (c *Config) AddGo() {
	c.OnReceived = append(c.OnReceived, func(r Received) (bool, error) { return r.Handled, fmt.Errorf("go saw %s", r.Topic) })
}

// Use adds callbacks.
func (c *Config) Use(fs ...func(Received) (bool, error)) { c.OnReceived = append(c.OnReceived, fs...) }

// Run takes the slices as parameters.
func Run(fs []func(Received) (bool, error), errs []error) string {
	c := Config{OnReceived: fs}
	return fmt.Sprint(c.Fire("run"), errs)
}

// Callbacks returns the slice.
func (c *Config) Callbacks() []func(Received) (bool, error) { return c.OnReceived }

// Failures returns errors, nil for 0.
func Failures(n int) []error {
	var out []error
	for i := range n {
		out = append(out, fmt.Errorf("failure %d", i))
	}
	return out
}

// Join joins errors.
func Join(errs ...error) string { return fmt.Sprint(errs) }
