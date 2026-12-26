package walk_test

import (
	"reflect"
	"testing"

	"github.com/CaspianVahagn/gokotlin/bind/internal/model"
)

func TestHiddenTypes(t *testing.T) {
	const h = "example.com/gomod/hidden"
	p := loadPkg(t, h)
	var got []string
	types := map[string]model.Type{}
	for _, hp := range p.Hidden {
		for _, ty := range hp.Types {
			got = append(got, hp.Path+" "+hp.Name+" "+ty.Name+" "+ty.Kind)
			types[ty.Name] = ty
		}
	}
	want := []string{h + " hidden own struct", h + "/internal/raster raster Format named", h + "/internal/raster raster Image struct"}
	if !reflect.DeepEqual(got, want) {
		t.Fatalf("hidden = %q, want %q", got, want)
	}
	image := types["Image"]
	if len(image.Fields) != 1 || image.Fields[0].Name != "Format" || len(image.Methods) != 2 || image.Methods[0].Name != "Width" || image.Methods[0].Doc != "Width is the width.\n" {
		t.Errorf("Image = %+v", image)
	}
	if want := []model.Implements{{Iface: "io.WriterTo", ViaPointer: true}}; !reflect.DeepEqual(image.Implements, want) {
		t.Errorf("Image implements %v, want %v", image.Implements, want)
	}
	if u := types["Format"].Underlying; u == nil || u.Name != "uint8" {
		t.Errorf("Format underlying = %+v", u)
	}
	if o := types["own"]; len(o.Methods) != 1 || o.Methods[0].Doc != "Reset is documented.\n" {
		t.Errorf("own = %+v", o)
	}
}

func TestNoHiddenTypes(t *testing.T) {
	for _, path := range []string{"io", "net/http", "example.com/gomod/synthetic"} {
		if p := loadPkg(t, path); p.Hidden != nil {
			t.Errorf("%s: hidden = %+v, want none", path, p.Hidden)
		}
	}
}
