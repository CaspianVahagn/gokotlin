// Package buf is internal: only example.com/lib can import it.
package buf

// Buffer is known outside by an alias of package shapes.
type Buffer struct{ size int }

// New makes a buffer.
func New(size int) *Buffer { return &Buffer{size: size} }

// Size is the size of b.
func Size(b *Buffer) int { return b.size }
