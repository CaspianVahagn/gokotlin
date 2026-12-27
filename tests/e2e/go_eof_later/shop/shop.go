// Package shop has readers that hand over their last data together with io.EOF, and an API that never names io: the stub parameters are nullable (P-746).
package shop

import "example.com/shop/internal/end"

// Chunks reads its text in pieces of at most step bytes; the last piece comes with io.EOF.
type Chunks struct {
	text string
	step int
}

// NewChunks is a reader of text.
func NewChunks(text string, step int) *Chunks { return &Chunks{text: text, step: step} }

// Read is io.Reader's.
func (c *Chunks) Read(p []byte) (int, error) {
	n := copy(p, c.text[:min(c.step, len(c.text))])
	c.text = c.text[n:]
	if c.text == "" {
		return n, end.EOF
	}
	return n, nil
}

// ReadAt is io.ReaderAt's.
func (c *Chunks) ReadAt(p []byte, off int64) (int, error) {
	n := copy(p, c.text[off:])
	if n < len(p) {
		return n, end.EOF
	}
	return n, nil
}

// Lines gives its last text without a delimiter, together with io.EOF.
type Lines struct{ done bool }

func (l *Lines) last() (string, error) {
	if l.done {
		return "", end.EOF
	}
	l.done = true
	return "last", end.EOF
}

// ReadString is bufio.Reader's.
func (l *Lines) ReadString(delim byte) (string, error) { return l.last() }

// ReadBytes is bufio.Reader's.
func (l *Lines) ReadBytes(delim byte) ([]byte, error) {
	s, err := l.last()
	return []byte(s), err
}

// Slices is Lines for ReadSlice (one reader per method, each gives its text once).
type Slices struct{ Lines }

// ReadSlice is bufio.Reader's.
func (s *Slices) ReadSlice(delim byte) ([]byte, error) { return s.ReadBytes(delim) }

// Source is an interface of the module with the same method (the binder declares its parameter non-null). Named, so that Chunks, whose parameters are
// nullable, does not implement it.
type Source interface {
	Read(p []byte) (int, error)
	Name() string
}

type named struct{ *Chunks }

// Name makes a Source of the Chunks.
func (named) Name() string { return "named" }

// NewSource is a Chunks as a Source.
func NewSource(text string) Source { return named{NewChunks(text, 64)} }
