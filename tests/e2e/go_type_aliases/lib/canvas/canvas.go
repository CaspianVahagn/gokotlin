// Package canvas exports the types of an internal package under aliases (P-660).
package canvas

import "example.com/lib/internal/raster"

type (
	// Image is the public name of the internal type.
	Image = raster.Image
	// ImageFormat has another name than its type.
	ImageFormat = raster.Format
	Mode        = raster.Mode
	Point       = raster.Point
	Filter      = raster.Filter
	Shader      = raster.Shader
	Table       = raster.Table
)

// The constants of the internal types.
const (
	FormatGray               = raster.Gray
	FormatRGBA               = raster.RGBA
	ModeMultiply             = raster.Multiply
	ModeScreen   Mode        = "screen"
	Default      ImageFormat = 1
)

func NewImage(w, h int, f ImageFormat) (*Image, error) { return raster.New(w, h, f) }

// Options holds values of the aliased types.
type Options struct {
	Format ImageFormat
	Mode   Mode
	At     Point
	Image  *Image
}

func Summary(o Options) string {
	return o.Format.String() + " " + string(o.Mode) + " " + string(rune('0'+o.At.Sum()))
}

func Run(f Filter, m *Image) (int, error) { return f.Apply(m, ModeScreen) }

func Shade(m *Image, s Shader) {
	for i := range m.Data() {
		m.Data()[i] = s(i, 1)
	}
}

func Formats() Table { return Table{"g": raster.Gray, "c": raster.RGBA} }

// Layer gets the fields and methods of the internal type.
type Layer struct {
	*Image
	Name string
}

func NewLayer(m *Image, name string) *Layer { return &Layer{Image: m, Name: name} }

type counter struct{ N int }

// Add counts.
func (c *counter) Add(n int) *counter { c.N += n; return c }

// Counter is the public name of a type that is not exported.
type Counter = counter

func NewCounter() *Counter { return &counter{} }

// Looked has no Kotlin form: a value of a type that has no public name.
var Looked raster.Unseen
