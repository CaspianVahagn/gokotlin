// Package tui is the shape of charm.land/bubbletea/v2 (package tea): the import path ends in `tui-go`, the package is called `tui` (P-103).
package tui

// Model is what a program shows.
type Model interface {
	View() string
}

// Render shows a model.
func Render(m Model) string { return "[" + m.View() + "]" }

// Banner is a Model.
type Banner struct{ Text string }

// NewBanner returns a banner.
func NewBanner(text string) *Banner { return &Banner{Text: text} }

// View implements Model.
func (b *Banner) View() string { return b.Text }
