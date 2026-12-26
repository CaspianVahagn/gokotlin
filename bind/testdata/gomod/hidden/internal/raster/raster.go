// Package raster is internal: only example.com/gomod can import it.
package raster

import "io"

// Format is a pixel format.
type Format uint8

const (
	Gray Format = iota
	RGBA
)

// Bytes is the size of a pixel.
func (f Format) Bytes() int { return int(f)*3 + 1 }

// Image has pixels.
type Image struct {
	Format Format
	width  int
}

// New makes an Image.
func New(w int, f Format) *Image { return &Image{Format: f, width: w} }

// Width is the width.
func (m *Image) Width() int { return m.width }

// WriteTo makes it an io.WriterTo.
func (m *Image) WriteTo(w io.Writer) (int64, error) { return 0, nil }

// Unseen has no public name.
type Unseen struct{ N int }

// Grid is generic.
type Grid[T any] struct{ Cells []T }
