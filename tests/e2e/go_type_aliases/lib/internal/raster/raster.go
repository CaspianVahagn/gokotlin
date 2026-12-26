// Package raster is internal: only example.com/lib can import it.
package raster

import (
	"errors"
	"fmt"
)

// Format is a pixel format.
type Format uint8

const (
	Gray Format = iota
	RGBA
)

// Bytes is the size of a pixel.
func (f Format) Bytes() int { return int(f)*3 + 1 }

func (f Format) String() string { return [...]string{"gray", "rgba"}[f] }

// Mode is a text.
type Mode string

const Multiply Mode = "multiply"

// Image has pixels.
type Image struct {
	Format  Format
	Origin  Point
	Tags    map[string]int
	OnClose func(m *Image)
	pix     []byte
	width   int
}

// Point is a struct by value.
type Point struct{ X, Y int }

// Sum adds the coordinates.
func (p Point) Sum() int { return p.X + p.Y }

// New makes an Image, an error for a negative size.
func New(w, h int, f Format) (*Image, error) {
	if w < 0 || h < 0 {
		return nil, errors.New("negative size")
	}
	return &Image{Format: f, pix: make([]byte, w*h*f.Bytes()), width: w}, nil
}

// Width is the width.
func (m *Image) Width() int { return m.width }

// Data are the pixels.
func (m *Image) Data() []byte { return m.pix }

// Set changes a byte.
func (m *Image) Set(i int, v uint8) error {
	if i >= len(m.pix) {
		return fmt.Errorf("no byte %d", i)
	}
	m.pix[i] = v
	return nil
}

// Clone is a copy.
func (m *Image) Clone() *Image {
	c := *m
	return &c
}

// Close makes it a resource.
func (m *Image) Close() error {
	if m.OnClose != nil {
		m.OnClose(m)
	}
	return nil
}

// Info mentions a type that has no public name.
func (m *Image) Info() Unseen { return Unseen{} }

// Unseen has no public name.
type Unseen struct{ N int }

// Filter is implemented by Kotlin.
type Filter interface {
	Apply(m *Image, mode Mode) (int, error)
}

// Shader is a func type.
type Shader func(x, y int) uint8

// Table is a map type with a method.
type Table map[string]Format

// Len is the number of formats.
func (t Table) Len() int { return len(t) }
