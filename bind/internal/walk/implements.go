package walk

import (
	"go/types"
	"sort"
	"strings"

	"github.com/CaspianVahagn/gokotlin/bind/internal/model"
	"golang.org/x/tools/go/packages"
)

// Interface satisfaction (S5-02).
//
// For every exported, non-generic, defined (non-alias) non-interface type T of
// the bound package P, addImplements records each interface I in scope that
// T or *T satisfies (types.Implements): viaPointer=false if T itself
// satisfies I (then *T does too), viaPointer=true if only *T does.
//
// Interfaces in scope are the exported, non-generic, defined (non-alias)
// interfaces declared in P and in the packages P imports directly, excluding
// "internal" and "vendor" packages that Kotlin code could not import anyway.
// The scope depends only on P, so the output does not change with the other
// packages requested in the same run. An interface is skipped when it is:
//   - empty (every type satisfies it),
//   - constraint-only (its type set is not defined by methods alone),
//   - generic (would need instantiation),
//   - sealed (has unexported methods) and declared in another package than T.
//
// A generic non-interface type T (P-108: `huh.Select[T comparable]` is a `huh.Field`) is checked as its own instantiation `T[P1, ..., Pn]` over its type
// parameters: the interface is recorded when its (non-generic) methods are satisfied for every type argument, which a method set that does not mention
// the parameters does. A generic interface type is skipped (no canonical instantiation).
//
// An interface type T records the interfaces with strictly fewer methods that it
// includes (`net/http.ResponseWriter` is an `io.Writer`), the interface-to-interface
// edge of the stub generator (Q168); the interface itself and interfaces with the
// same method set are left out (they would extend each other).
// Implements entries are sorted by interface path, then viaPointer.
func addImplements(out *model.Package, pkg *packages.Package) {
	addImplementedBy(out, pkg)
	ifaces := ifacesInScope(pkg)
	if len(ifaces) == 0 {
		return
	}
	scope := pkg.Types.Scope()
	for i := range out.Types {
		t := &out.Types[i]
		if t.Kind != "named" && t.Kind != "struct" && t.Kind != "interface" || len(t.TypeParams) > 0 && t.Kind == "interface" {
			continue
		}
		declared, ok := scope.Lookup(t.Name).Type().(*types.Named)
		if !ok {
			continue
		}
		var named types.Type = declared
		if declared.TypeParams().Len() > 0 {
			named = overOwnParams(declared)
			if named == nil {
				continue
			}
		}
		ptr := types.NewPointer(named)
		self, _ := declared.Underlying().(*types.Interface)
		for _, in := range ifaces {
			if in.sealed && in.pkgPath != pkg.PkgPath {
				continue
			}
			if t.Kind == "interface" && (self == nil || in.iface.NumMethods() >= self.NumMethods()) {
				continue
			}
			switch {
			case types.Implements(named, in.iface):
				t.Implements = append(t.Implements, model.Implements{Iface: in.name})
			case types.Implements(ptr, in.iface):
				t.Implements = append(t.Implements, model.Implements{Iface: in.name, ViaPointer: true})
			}
		}
	}
}

// overOwnParams is the generic type [named] instantiated with its own type parameters (`Select[T]`), nil when Go refuses it.
func overOwnParams(named *types.Named) types.Type {
	tps := named.TypeParams()
	args := make([]types.Type, tps.Len())
	for i := range args {
		args[i] = tps.At(i)
	}
	inst, err := types.Instantiate(nil, named, args, false)
	if err != nil {
		return nil
	}
	return inst
}

// addImplementedBy records, on each exported non-generic interface I of P that has
// methods, the exported defined non-interface, non-generic types of the
// packages that P imports directly that satisfy I, as
// "<import path>.<Name>" sorted (P-66): a non-struct type by its value method set, a
// struct by the method set of its pointer, which is what a stub class of a struct is (P-75). A package that P imports cannot name I, so
// its own Implements data lacks it (`syscall.Signal` is an `os.Signal`); the stub
// generator turns this into the supertype when both packages are bound. A sealed
// interface (unexported methods) cannot be satisfied from another package.
func addImplementedBy(out *model.Package, pkg *packages.Package) {
	var imports []*types.Package
	for _, imp := range pkg.Imports {
		if !hidden(imp.PkgPath) && imp.Types != nil {
			imports = append(imports, imp.Types)
		}
	}
	if len(imports) == 0 {
		return
	}
	scope := pkg.Types.Scope()
	for i := range out.Types {
		t := &out.Types[i]
		if t.Kind != "interface" || len(t.TypeParams) > 0 {
			continue
		}
		named, ok := scope.Lookup(t.Name).Type().(*types.Named)
		if !ok {
			continue
		}
		it, ok := named.Underlying().(*types.Interface)
		if !ok || it.NumMethods() == 0 || !it.IsMethodSet() {
			continue
		}
		sealed := false
		for m := 0; m < it.NumMethods(); m++ {
			sealed = sealed || !it.Method(m).Exported()
		}
		if sealed {
			continue
		}
		for _, p := range imports {
			sc := p.Scope()
			for _, n := range sc.Names() {
				tn, ok := sc.Lookup(n).(*types.TypeName)
				if !ok || !tn.Exported() || tn.IsAlias() {
					continue
				}
				cand, ok := tn.Type().(*types.Named)
				if !ok || cand.TypeParams().Len() > 0 {
					continue
				}
				switch cand.Underlying().(type) {
				case *types.Interface:
					continue
				case *types.Struct:
					// a Kotlin value of a struct is the Go pointer (*T), so satisfying by pointer receiver is the normal case (P-75)
					if types.Implements(types.NewPointer(cand), it) {
						t.ImplementedBy = append(t.ImplementedBy, p.Path()+"."+n)
					}
					continue
				}
				if types.Implements(cand, it) {
					t.ImplementedBy = append(t.ImplementedBy, p.Path()+"."+n)
				}
			}
		}
		sort.Strings(t.ImplementedBy)
	}
}

type scopedIface struct {
	name, pkgPath string
	iface         *types.Interface
	sealed        bool
}

func ifacesInScope(pkg *packages.Package) []scopedIface {
	pkgs := []*types.Package{pkg.Types}
	for _, imp := range pkg.Imports {
		if !hidden(imp.PkgPath) && imp.Types != nil {
			pkgs = append(pkgs, imp.Types)
		}
	}
	seen := map[string]bool{}
	var out []scopedIface
	for _, p := range pkgs {
		sc := p.Scope()
		for _, n := range sc.Names() {
			tn, ok := sc.Lookup(n).(*types.TypeName)
			if !ok || !tn.Exported() || tn.IsAlias() {
				continue
			}
			named, ok := tn.Type().(*types.Named)
			if !ok || named.TypeParams().Len() > 0 {
				continue
			}
			it, ok := named.Underlying().(*types.Interface)
			if !ok || it.NumMethods() == 0 || !it.IsMethodSet() {
				continue
			}
			key := p.Path() + "." + n
			if seen[key] {
				continue
			}
			seen[key] = true
			sealed := false
			for i := 0; i < it.NumMethods(); i++ {
				sealed = sealed || !it.Method(i).Exported()
			}
			out = append(out, scopedIface{name: key, pkgPath: p.Path(), iface: it, sealed: sealed})
		}
	}
	sort.Slice(out, func(i, j int) bool { return out[i].name < out[j].name })
	return out
}

func hidden(path string) bool {
	for _, e := range strings.Split(path, "/") {
		if e == "internal" || e == "vendor" {
			return true
		}
	}
	return false
}
