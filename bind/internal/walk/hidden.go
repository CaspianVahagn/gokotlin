package walk

import (
	"go/types"
	"sort"

	"github.com/CaspianVahagn/gokotlin/bind/internal/model"
	"golang.org/x/tools/go/packages"
)

// hiddenTypes describes the types that pkg exports an alias of and that Go code
// elsewhere cannot write under their own name (P-660): a type of an internal package
// (`type ImageBuf = image.ImageBuf`) or one whose name is not exported
// (`type Own = own`). Their methods, fields and kind are what a type of pkg itself has.
// A generic type is left out, and so is an alias of a pointer, a map or another type
// without a name. Nil when there are none.
func hiddenTypes(pkg *packages.Package) []model.HiddenPackage {
	found := map[string]map[string]*types.TypeName{}
	scope := pkg.Types.Scope()
	for _, name := range scope.Names() {
		alias, ok := scope.Lookup(name).(*types.TypeName)
		if !ok || !alias.Exported() || !alias.IsAlias() {
			continue
		}
		named, ok := types.Unalias(alias.Type()).(*types.Named)
		if !ok || named.TypeParams().Len() > 0 || named.Obj().Pkg() == nil {
			continue
		}
		o := named.Obj()
		path := o.Pkg().Path()
		if o.Exported() && !hidden(path) {
			continue
		}
		if found[path] == nil {
			found[path] = map[string]*types.TypeName{}
		}
		found[path][o.Name()] = o
	}
	if len(found) == 0 {
		return nil
	}
	var out []model.HiddenPackage
	// the walk also reaches a package that pkg imports through another one (an alias of an alias)
	packages.Visit([]*packages.Package{pkg}, nil, func(p *packages.Package) {
		objs := found[p.PkgPath]
		if objs == nil || p.Types == nil {
			return
		}
		w := &walker{pkg: p.Types, docs: collectDocs(p)}
		described := &model.Package{Path: p.PkgPath}
		for _, o := range objs {
			described.Types = append(described.Types, w.typeDecl(o))
		}
		sort.Slice(described.Types, func(i, j int) bool { return described.Types[i].Name < described.Types[j].Name })
		addImplements(described, p)
		out = append(out, model.HiddenPackage{Path: p.PkgPath, Name: p.Name, Types: described.Types})
	})
	sort.Slice(out, func(i, j int) bool { return out[i].Path < out[j].Path })
	return out
}
