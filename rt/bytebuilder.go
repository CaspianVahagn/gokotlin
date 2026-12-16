package rt

// ByteBuilder is Kotlin's (dialect) `ByteBuilder` (P-333, MK-02): a growable byte buffer, `buf = append(buf, ...)` on one `[]int8` (the ByteArray of Kotlin, see
// bytes.go). It is used through a pointer, like StringBuilder's `*strings.Builder`.
type ByteBuilder struct {
	data []int8
}

// NewByteBuilder is `ByteBuilder(capacity)`: an empty buffer with room for capacity bytes.
func NewByteBuilder(capacity int) *ByteBuilder { return &ByteBuilder{data: make([]int8, 0, capacity)} }

// Len is the number of bytes held.
func (b *ByteBuilder) Len() int { return len(b.data) }

// AppendByte appends one byte.
func (b *ByteBuilder) AppendByte(c int8) { b.data = append(b.data, c) }

// AppendBytes appends the bytes of p.
func (b *ByteBuilder) AppendBytes(p []int8) { b.data = append(b.data, p...) }

// AppendRange appends p[from:to] (a range outside p is a slice-bounds panic).
func (b *ByteBuilder) AppendRange(p []int8, from, to int) { b.data = append(b.data, p[from:to]...) }

// AppendString appends the UTF-8 bytes of s.
func (b *ByteBuilder) AppendString(s string) { b.data = AppendString(b.data, s) }

// Bytes is the content as a view of the buffer's memory, capacity ending at the length so that a Go append to it never writes into the buffer (ADR-0053).
func (b *ByteBuilder) Bytes() []int8 { return b.data[:len(b.data):len(b.data)] }

// Copy is a copy of the content.
func (b *ByteBuilder) Copy() []int8 { return append([]int8{}, b.data...) }

// Clear empties the buffer and keeps its capacity.
func (b *ByteBuilder) Clear() { b.data = b.data[:0] }
