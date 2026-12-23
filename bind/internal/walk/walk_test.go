package walk_test

import (
	"flag"
	"go/version"
	"os"
	"reflect"
	"runtime"
	"testing"

	"github.com/CaspianVahagn/gokotlin/bind/internal/load"
	"github.com/CaspianVahagn/gokotlin/bind/internal/model"
	"github.com/CaspianVahagn/gokotlin/bind/internal/walk"
)

// Accepted so that `go test ./... -update` (golden rewrite in internal/app) does
// not fail with an unknown flag here.
var _ = flag.Bool("update", false, "no-op; see internal/app")

func loadPkg(t *testing.T, path string) *model.Package {
	t.Helper()
	env := append(os.Environ(), "GOWORK=off")
	pkgs, err := load.Packages("../../testdata/gomod", env, path)
	if err != nil {
		t.Fatal(err)
	}
	return walk.Package(pkgs[0])
}

func find(t *testing.T, p *model.Package, name string) model.Type {
	t.Helper()
	for _, ty := range p.Types {
		if ty.Name == name {
			return ty
		}
	}
	t.Fatalf("type %s not found", name)
	return model.Type{}
}

func TestImplements(t *testing.T) {
	p := loadPkg(t, "example.com/gomod/synthetic")
	const s = "example.com/gomod/synthetic."
	tests := []struct {
		typ  string
		want []model.Implements
	}{
		{"Dog", []model.Implements{{Iface: s + "Speaker"}}},
		{"File", []model.Implements{{Iface: s + "Closer", ViaPointer: true}}},
		{"Rock", nil},
		{"Both", []model.Implements{{Iface: s + "Closer", ViaPointer: true}, {Iface: s + "Speaker"}}},
		{"Impl", []model.Implements{{Iface: s + "Sealed"}}},
		{"Name", []model.Implements{{Iface: s + "Speaker"}}},
		{"Box", nil}, // generic, no method of an interface
		{"Pen", []model.Implements{{Iface: s + "Speaker", ViaPointer: true}}}, // generic: checked over its own type parameters (P-108)
		{"Slot", nil},    // generic: Speak() T is not Speak() string for every T
		{"Speaker", nil}, // interfaces do not get IMPLEMENTS
		{"Empty", nil},
		{"Number", nil},
	}
	for _, tc := range tests {
		t.Run(tc.typ, func(t *testing.T) {
			if got := find(t, p, tc.typ).Implements; !reflect.DeepEqual(got, tc.want) {
				t.Errorf("implements = %v, want %v", got, tc.want)
			}
		})
	}
}

func TestStdlibImplements(t *testing.T) {
	tests := []struct {
		pkg, typ string
		want     model.Implements
	}{
		{"strings", "Builder", model.Implements{Iface: "io.Writer", ViaPointer: true}},
		{"strings", "Reader", model.Implements{Iface: "io.Reader", ViaPointer: true}},
		// interface to interface across packages (Q168)
		{"net/http", "ResponseWriter", model.Implements{Iface: "io.Writer"}},
		{"io", "ReadWriter", model.Implements{Iface: "io.Reader"}},
	}
	for _, tc := range tests {
		t.Run(tc.pkg+"."+tc.typ, func(t *testing.T) {
			got := find(t, loadPkg(t, tc.pkg), tc.typ).Implements
			for _, g := range got {
				if g == tc.want {
					return
				}
			}
			t.Errorf("%v lacks %v", got, tc.want)
		})
	}
}

// P-66: `syscall.Signal` satisfies `os.Signal`, but syscall cannot name it: the interface lists its implementers among the types of the packages it imports.
func TestImplementedBy(t *testing.T) {
	got := find(t, loadPkg(t, "os"), "Signal").ImplementedBy
	if !reflect.DeepEqual(got, []string{"syscall.Signal"}) {
		t.Errorf("os.Signal implementedBy = %v, want [syscall.Signal]", got)
	}
	// an interface is never listed
	for _, g := range find(t, loadPkg(t, "net/http"), "File").ImplementedBy {
		if g == "io.Reader" {
			t.Errorf("an interface is listed: %v", g)
		}
	}
}

// P-75: a struct of an imported package is listed when its pointer satisfies the interface (a stub class of a struct is the Go pointer): `*os.File` is a `net/http.File`.
func TestImplementedByStruct(t *testing.T) {
	got := find(t, loadPkg(t, "net/http"), "File").ImplementedBy
	if !reflect.DeepEqual(got, []string{"os.File"}) {
		t.Errorf("net/http.File implementedBy = %v, want [os.File]", got)
	}
}

func TestInterfaceImplementsExcludesSelfAndEqualSets(t *testing.T) {
	for _, in := range find(t, loadPkg(t, "io"), "ReadWriter").Implements {
		if in.Iface == "io.ReadWriter" {
			t.Errorf("an interface implements itself: %v", in)
		}
	}
	for _, in := range find(t, loadPkg(t, "io"), "Reader").Implements {
		t.Errorf("io.Reader has one method, nothing is smaller: %v", in)
	}
}

func TestTypeRefKinds(t *testing.T) {
	p := loadPkg(t, "example.com/gomod/synthetic")
	box := find(t, p, "Box")
	if len(box.TypeParams) != 1 || box.TypeParams[0].Constraint.Name != "any" {
		t.Errorf("Box type params = %+v", box.TypeParams)
	}
	num := find(t, p, "Number")
	u := num.Underlying
	if u == nil || len(u.Unions) != 1 || len(u.Unions[0]) != 2 || !u.Unions[0][0].Tilde {
		t.Errorf("Number underlying = %+v", u)
	}
	// Untranslatable constructs are recorded, not dropped.
	var ptr *model.Value
	for i := range p.Values {
		if p.Values[i].Name == "RawPtr" {
			ptr = &p.Values[i]
		}
	}
	if ptr == nil || ptr.Type.Kind != "basic" || ptr.Type.Name != "unsafe.Pointer" {
		t.Errorf("RawPtr = %+v", ptr)
	}
	var fn *model.Func
	for i := range p.Funcs {
		if p.Funcs[i].Name == "Sum" {
			fn = &p.Funcs[i]
		}
	}
	if fn == nil || !fn.Variadic || len(fn.TypeParams) != 1 ||
		fn.TypeParams[0].Constraint.Name != "Number" || fn.Params[0].Type.Kind != "slice" {
		t.Errorf("Sum = %+v", fn)
	}
}

// P-103: a named type of a package whose clause name differs from the last element of its path carries that name.
func TestPackageNameOfReferencedType(t *testing.T) {
	p := loadPkg(t, "example.com/gomod/useren")
	var got model.TypeRef
	for _, f := range p.Funcs {
		if f.Name == "Make" {
			got = *f.Results[0].Type.Elem
		}
	}
	if got.Pkg != "example.com/gomod/rename-go/v2" || got.PkgName != "rename" {
		t.Errorf("ref = %+v, want pkg example.com/gomod/rename-go/v2 named rename", got)
	}
	std := loadPkg(t, "strings")
	for _, f := range std.Funcs {
		for _, r := range f.Results {
			if r.Type.PkgName != "" {
				t.Errorf("strings.%s: pkgName %q for an agreeing name", f.Name, r.Type.PkgName)
			}
		}
	}
}

// P-131 (Q429): an untyped integer constant that its package uses as one sized integer type is that type; one that is used as `int` stays untyped.
func TestUntypedConstantTakesTheTypeOfItsUse(t *testing.T) {
	typeOf := func(p *model.Package, name string) string {
		for _, v := range p.Values {
			if v.Name == name {
				return v.Type.Name
			}
		}
		t.Fatalf("constant %s not found", name)
		return ""
	}
	tls := loadPkg(t, "crypto/tls")
	if got := typeOf(tls, "VersionTLS13"); got != "uint16" {
		t.Errorf("tls.VersionTLS13 = %s, want uint16", got)
	}
	httpPkg := loadPkg(t, "net/http")
	if got := typeOf(httpPkg, "StatusOK"); got != "untyped int" {
		t.Errorf("http.StatusOK = %s, want untyped int", got)
	}
}

// P-441: a method names the type parameters of its receiver as it likes; the reference carries the name of the type's declaration.
func TestReceiverTypeParameterNames(t *testing.T) {
	for _, m := range find(t, loadPkg(t, "example.com/gomod/synthetic"), "Slot").Methods {
		if m.Name != "Peek" {
			continue
		}
		if got := m.Params[0].Type; got.Kind != "typeparam" || got.Name != "T" {
			t.Errorf("parameter = %+v, want the type parameter T", got)
		}
		if got := m.Results[0].Type.Elem; got.Kind != "typeparam" || got.Name != "T" {
			t.Errorf("result element = %+v, want the type parameter T", got)
		}
		if len(m.TypeParams) != 0 {
			t.Errorf("type parameters = %+v, want none of its own", m.TypeParams)
		}
		return
	}
	t.Error("Slot.Peek not found")
}

// P-441: a method with type parameters of its own (Go 1.27) records them.
func TestMethodTypeParams(t *testing.T) {
	if version.Compare(runtime.Version(), "go1.27") < 0 {
		t.Skip("generic methods are Go 1.27")
	}
	for _, m := range find(t, loadPkg(t, "math/rand/v2"), "Rand").Methods {
		if m.Name == "N" {
			if len(m.TypeParams) != 1 || m.TypeParams[0].Name != "Int" || m.TypeParams[0].Constraint.Name != "intType" {
				t.Errorf("type parameters of Rand.N = %+v", m.TypeParams)
			}
			return
		}
	}
	t.Error("math/rand/v2.Rand.N not found")
}
