// Package fluent has the builder convention (P-111, Q456): methods that return their receiver, a constructor, and the methods that can return nil.
package fluent

import (
	"fmt"
	"strings"
)

// Builder collects words.
type Builder struct {
	words []string
	next  *Builder
}

// NewBuilder returns an empty builder.
func NewBuilder() *Builder { return &Builder{} }

// Add appends a word and returns the builder.
func (b *Builder) Add(w string) *Builder { b.words = append(b.words, w); return b }

// Sep adds a separator word and returns the builder.
func (b *Builder) Sep(w string) *Builder { return b.Add(w) }

// Chain sets the builder that Follow returns.
func (b *Builder) Chain(n *Builder) *Builder { b.next = n; return b }

// Follow returns the chained builder, or nil when there is none.
func (b *Builder) Follow(skip int) *Builder { return b.next }

// Parent has no parameter and no promise: it stays nullable.
func (b *Builder) Parent() *Builder { return b.next }

// String joins the words.
func (b *Builder) String() string { return strings.Join(b.words, " ") }

// Find returns the builder holding a word, or nil.
func Find(w string) *Builder { return nil }

// MustBuilder returns a builder with the words (P-127: the signature decides, not the `New` prefix).
func MustBuilder(words ...string) *Builder { return &Builder{words: words} }

// NewMaybe may return nil.
func NewMaybe(ok bool) *Builder {
	if !ok {
		return nil
	}
	return &Builder{}
}

// Style is a lipgloss-shaped value type (P-112, Q451): the builder methods have value receivers and return a copy.
type Style struct {
	bold  bool
	width int
}

// NewStyle returns an empty style.
func NewStyle() Style { return Style{} }

// Bold returns a copy that is bold.
func (s Style) Bold(b bool) Style { s.bold = b; return s }

// Width returns a copy with a width.
func (s Style) Width(w int) Style { s.width = w; return s }

// Render shows the style.
func (s Style) Render() string { return fmt.Sprintf("bold=%v width=%d", s.bold, s.width) }
