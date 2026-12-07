// Package clock has a `/v2` element and a package name that is not the element before it (P-103: `clock-go/v2` is `clock`).
package clock

// Ticker counts.
type Ticker interface {
	Tick() int
}

// Count asks a ticker three times.
func Count(t Ticker) int { return t.Tick() + t.Tick() + t.Tick() }

// Step is a Ticker that counts by its own step.
type Step struct{ By int }

// Tick implements Ticker.
func (s *Step) Tick() int { return s.By }
