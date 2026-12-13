// Package opts has the two shapes of functional options with an error (P-304, GK-112): one whose signature names an unexported type (moby's client.Opt)
// and one whose signature is exported (a P-287 alias in Kotlin).
package opts

import (
	"errors"
	"fmt"
)

// Config is what an Option changes.
type Config struct {
	Host string
	Port int
}

// Option changes a Config; its signature is exported.
type Option func(*Config) error

// WithHost sets the host.
func WithHost(h string) Option { return func(c *Config) error { c.Host = h; return nil } }

// WithPort sets the port.
func WithPort(p int) Option { return func(c *Config) error { c.Port = p; return nil } }

// Fail is an option that fails.
func Fail(msg string) Option { return func(*Config) error { return errors.New(msg) } }

// Connect applies the options to a new Config.
func Connect(opts ...Option) (*Config, error) {
	c := &Config{Host: "default", Port: 1}
	for _, o := range opts {
		if o == nil {
			return nil, errors.New("nil option")
		}
		if err := o(c); err != nil {
			return nil, fmt.Errorf("connect: %w", err)
		}
	}
	return c, nil
}

// Apply applies one option.
func Apply(c *Config, o Option) error { return o(c) }

// Client holds an option that Go set.
type Client struct{ OnConnect Option }

// NewClient makes a client whose OnConnect Go sets.
func NewClient() *Client { return &Client{OnConnect: WithPort(443)} }

// Run applies OnConnect.
func (c *Client) Run(cfg *Config) error { return c.OnConnect(cfg) }

type state struct{ n int }

// Hook changes an unexported state; Kotlin cannot write one, only pass Go's on.
type Hook func(*state) error

// Add adds n.
func Add(n int) Hook { return func(s *state) error { s.n += n; return nil } }

// Sum applies the hooks.
func Sum(hooks ...Hook) (int, error) {
	s := &state{}
	for _, h := range hooks {
		if err := h(s); err != nil {
			return 0, err
		}
	}
	return s.n, nil
}

// Twice applies one hook twice.
func Twice(h Hook) int {
	s := &state{}
	_ = h(s)
	_ = h(s)
	return s.n
}
