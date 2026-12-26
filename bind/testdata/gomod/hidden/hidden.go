// Package hidden is the P-660 fixture: exported aliases of types that no other module can name.
package hidden

import "example.com/gomod/hidden/internal/raster"

// Image is the public name of the internal type.
type Image = raster.Image

// Again is a second public name of it.
type Again = Image

// Format is the public name of the internal number type.
type Format = raster.Format

// The formats, constants of the internal type.
const (
	Gray = raster.Gray
	RGBA = raster.RGBA
)

type own struct{ N int }

// Reset is documented.
func (o *own) Reset() {}

// Own is the public name of a type that is not exported.
type Own = own

// Grid is generic, Cells one instance, Line no type with a name of its own: none of them is described.
type (
	Grid[T any] = raster.Grid[T]
	Cells       = raster.Grid[int]
	Line        = []raster.Unseen
)

// NewImage makes an image.
func NewImage(w int, f Format) *Image { return raster.New(w, f) }
