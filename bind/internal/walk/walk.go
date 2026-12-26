// Package walk converts type-checked Go packages into the model schema.
package walk

import (
	"go/ast"
	"go/token"
	"go/types"
	"go/version"
	"regexp"
	"runtime"
	"sort"
	"strings"

	"github.com/CaspianVahagn/gokotlin/bind/internal/model"
	"golang.org/x/tools/go/packages"
)

// Package builds the schema-v1 description of the exported API of pkg.
func Package(pkg *packages.Package) *model.Package {
	w := &walker{pkg: pkg.Types, docs: collectDocs(pkg)}
	w.uses = constUses(pkg)
	out := &model.Package{
		SchemaVersion: model.SchemaVersion,
		Path:          pkg.PkgPath,
		Name:          pkg.Name,
		Module:        "std",
		GoVersion:     version.Lang(runtime.Version()),
		Types:         []model.Type{},
		Funcs:         []model.Func{},
		Values:        []model.Value{},
	}
	if m := pkg.Module; m != nil {
		out.Module, out.ModuleVersion = m.Path, m.Version
	}
	scope := pkg.Types.Scope()
	for _, name := range scope.Names() { // sorted
		obj := scope.Lookup(name)
		if !obj.Exported() {
			continue
		}
		switch o := obj.(type) {
		case *types.TypeName:
			out.Types = append(out.Types, w.typeDecl(o))
		case *types.Func:
			out.Funcs = append(out.Funcs, w.funcDecl(o))
		case *types.Const:
			out.Values = append(out.Values, model.Value{
				Name: name, Kind: "const", Type: w.constType(o),
				ConstValue: o.Val().ExactString(), Doc: w.docs[name],
			})
		case *types.Var:
			out.Values = append(out.Values, model.Value{
				Name: name, Kind: "var", Type: w.ref(o.Type()), Doc: w.docs[name],
			})
		}
	}
	addImplements(out, pkg)
	out.Hidden = hiddenTypes(pkg)
	return out
}

type walker struct {
	pkg  *types.Package
	docs map[string]string
	// uses: the type that the declaring package gives an untyped integer constant where it
	// uses it (P-131, Q429); a constant whose uses disagree has no entry.
	uses map[*types.Const]types.Type
	// recv: the type parameters as the methods of a generic type name them in their
	// receiver (`func (b Box[V]) Get() V`), with the name of the type's declaration
	// (`type Box[T any]`), which is the one a stub declares (P-441).
	recv map[*types.TypeParam]string
}

// constUses finds, for every untyped integer constant of pkg that the package itself uses,
// the one sized integer type (`uint16`, `uint8`, ...) that all its uses convert it to.
// Go gives an untyped constant the type of the context it is used in, so a stub that types
// `tls.VersionTLS13` as `int` cannot be assigned to `Config.MinVersion uint16`; the type the
// package itself converts it to is the best mechanical guess for the context it is made for.
// A use as `int` (or untyped, or in a named type context) cancels the guess.
func constUses(pkg *packages.Package) map[*types.Const]types.Type {
	info := pkg.TypesInfo
	if info == nil {
		return nil
	}
	found := map[*types.Const]types.Type{}
	bad := map[*types.Const]bool{}
	for id, obj := range info.Uses {
		c, ok := obj.(*types.Const)
		if !ok || c.Pkg() != pkg.Types || !c.Exported() {
			continue
		}
		b, ok := c.Type().(*types.Basic)
		if !ok || b.Kind() != types.UntypedInt {
			continue
		}
		tv, ok := info.Types[id]
		if !ok {
			continue
		}
		t, ok := tv.Type.(*types.Basic)
		if !ok || t.Info()&types.IsInteger == 0 || t.Info()&types.IsUntyped != 0 || t.Kind() == types.Int || t.Kind() == types.Int32 {
			bad[c] = true
			continue
		}
		if prev, seen := found[c]; seen && prev != tv.Type {
			bad[c] = true
		}
		found[c] = tv.Type
	}
	for c := range bad {
		delete(found, c)
	}
	return found
}

// constType is the type of an exported constant: the declared one, or for an untyped integer
// constant the sized integer type its package uses it as (see [constUses]).
func (w *walker) constType(o *types.Const) model.TypeRef {
	if t, ok := w.uses[o]; ok {
		return w.ref(t)
	}
	return w.ref(o.Type())
}

func (w *walker) typeDecl(o *types.TypeName) model.Type {
	t := model.Type{Name: o.Name(), Doc: w.docs[o.Name()]}
	typ := o.Type()
	if o.IsAlias() {
		t.Kind = "alias"
		if a, ok := typ.(*types.Alias); ok {
			t.TypeParams = w.typeParams(a.TypeParams())
			r := w.ref(a.Rhs())
			t.Underlying = &r
		} else {
			r := w.ref(typ)
			t.Underlying = &r
		}
		return t
	}
	named, ok := typ.(*types.Named)
	if !ok { // cannot happen for non-alias declarations
		r := w.ref(typ)
		t.Kind, t.Underlying = "named", &r
		return t
	}
	t.TypeParams = w.typeParams(named.TypeParams())
	switch u := named.Underlying().(type) {
	case *types.Struct:
		t.Kind = "struct"
		t.Fields = w.fields(u)
	case *types.Interface:
		t.Kind = "interface"
		r := w.iface(u, false)
		t.Underlying = &r
		t.Methods = w.ifaceMethods(u, o.Name())
	default:
		t.Kind = "named"
		r := w.ref(u)
		t.Underlying = &r
	}
	if t.Kind != "interface" {
		for i := 0; i < named.NumMethods(); i++ {
			m := named.Method(i)
			if !m.Exported() {
				continue
			}
			sig := m.Type().(*types.Signature)
			w.recvTypeParams(sig, named)
			_, ptr := types.Unalias(sig.Recv().Type()).(*types.Pointer)
			me := w.method(m.Name(), sig, w.docs[o.Name()+"."+m.Name()])
			me.PointerRecv = ptr
			t.Methods = append(t.Methods, me)
		}
		sort.Slice(t.Methods, func(i, j int) bool { return t.Methods[i].Name < t.Methods[j].Name })
	}
	t.MethodSet = methodSetOf(named)
	return t
}

func (w *walker) funcDecl(f *types.Func) model.Func {
	sig := f.Type().(*types.Signature)
	return model.Func{
		Name: f.Name(), Variadic: sig.Variadic(), Doc: w.docs[f.Name()],
		TypeParams: w.typeParams(sig.TypeParams()),
		Params:     w.params(sig.Params()), Results: w.params(sig.Results()),
	}
}

func (w *walker) method(name string, sig *types.Signature, doc string) model.Method {
	return model.Method{
		Name: name, Variadic: sig.Variadic(), Doc: doc,
		TypeParams: w.typeParams(sig.TypeParams()),
		Params:     w.params(sig.Params()), Results: w.params(sig.Results()),
	}
}

// recvTypeParams records the type parameters of the receiver of sig, a method of named, under the names of named's own declaration.
func (w *walker) recvTypeParams(sig *types.Signature, named *types.Named) {
	of, decl := sig.RecvTypeParams(), named.TypeParams()
	for i := 0; i < of.Len() && i < decl.Len(); i++ {
		if w.recv == nil {
			w.recv = map[*types.TypeParam]string{}
		}
		w.recv[of.At(i)] = decl.At(i).Obj().Name()
	}
}

func (w *walker) ifaceMethods(it *types.Interface, owner string) []model.Method {
	var ms []model.Method
	for i := 0; i < it.NumMethods(); i++ {
		m := it.Method(i)
		if !m.Exported() {
			continue
		}
		doc := ""
		if owner != "" {
			doc = w.docs[owner+"."+m.Name()]
		}
		ms = append(ms, w.method(m.Name(), m.Type().(*types.Signature), doc))
	}
	sort.Slice(ms, func(i, j int) bool { return ms[i].Name < ms[j].Name })
	return ms
}

func (w *walker) typeParams(l *types.TypeParamList) []model.TypeParam {
	var out []model.TypeParam
	for i := 0; l != nil && i < l.Len(); i++ {
		tp := l.At(i)
		out = append(out, model.TypeParam{Name: tp.Obj().Name(), Constraint: w.ref(tp.Constraint())})
	}
	return out
}

func (w *walker) params(t *types.Tuple) []model.Param {
	var out []model.Param
	for i := 0; i < t.Len(); i++ {
		v := t.At(i)
		out = append(out, model.Param{Name: v.Name(), Type: w.ref(v.Type())})
	}
	return out
}

func (w *walker) fields(s *types.Struct) []model.Field {
	var out []model.Field
	for i := 0; i < s.NumFields(); i++ {
		f := s.Field(i)
		if !f.Exported() {
			continue
		}
		out = append(out, model.Field{Name: f.Name(), Type: w.ref(f.Type()), Embedded: f.Embedded(), Tag: s.Tag(i)})
	}
	return out
}

// iface converts an interface; withMethods includes its exported method set
// (used for interface literals, whereas declared interfaces list methods on
// the Type itself).
func (w *walker) iface(it *types.Interface, withMethods bool) model.TypeRef {
	r := model.TypeRef{Kind: "interface"}
	if withMethods {
		r.Methods = w.ifaceMethods(it, "")
	}
	for i := 0; i < it.NumMethods(); i++ {
		if !it.Method(i).Exported() {
			r.Sealed = true
		}
	}
	for i := 0; i < it.NumEmbeddeds(); i++ {
		switch e := it.EmbeddedType(i).(type) {
		case *types.Union:
			var terms []model.Term
			for j := 0; j < e.Len(); j++ {
				t := e.Term(j)
				terms = append(terms, model.Term{Tilde: t.Tilde(), Type: w.ref(t.Type())})
			}
			r.Unions = append(r.Unions, terms)
		case *types.Named, *types.Alias:
			if _, isIface := e.Underlying().(*types.Interface); isIface {
				r.Embeds = append(r.Embeds, w.ref(e))
			} else { // embedded non-interface type element, e.g. `int`
				r.Unions = append(r.Unions, []model.Term{{Type: w.ref(e)}})
			}
		case *types.Interface:
			r.Embeds = append(r.Embeds, w.iface(e, true))
		default:
			r.Unions = append(r.Unions, []model.Term{{Type: w.ref(e)}})
		}
	}
	return r
}

// ref converts any type to a TypeRef.
func (w *walker) ref(t types.Type) model.TypeRef {
	switch t := t.(type) {
	case *types.Basic:
		if t.Kind() == types.UnsafePointer {
			return model.TypeRef{Kind: "basic", Name: "unsafe.Pointer"}
		}
		return model.TypeRef{Kind: "basic", Name: t.Name()}
	case *types.Alias:
		return w.namedRef(t.Obj(), t.TypeArgs())
	case *types.Named:
		return w.namedRef(t.Obj(), t.TypeArgs())
	case *types.Pointer:
		return w.elem("pointer", t.Elem())
	case *types.Slice:
		return w.elem("slice", t.Elem())
	case *types.Array:
		r := w.elem("array", t.Elem())
		n := t.Len()
		r.Len = &n
		return r
	case *types.Map:
		r := w.elem("map", t.Elem())
		k := w.ref(t.Key())
		r.Key = &k
		return r
	case *types.Chan:
		r := w.elem("chan", t.Elem())
		r.Dir = map[types.ChanDir]string{types.SendRecv: "both", types.SendOnly: "send", types.RecvOnly: "recv"}[t.Dir()]
		return r
	case *types.Signature:
		return model.TypeRef{Kind: "func", Variadic: t.Variadic(), Params: w.params(t.Params()), Results: w.params(t.Results())}
	case *types.Interface:
		return w.iface(t, true)
	case *types.Struct:
		return model.TypeRef{Kind: "struct", Fields: w.fields(t)}
	case *types.TypeParam:
		name := t.Obj().Name()
		if declared, ok := w.recv[t]; ok {
			name = declared
		}
		return model.TypeRef{Kind: "typeparam", Name: name}
	}
	// Tuple/Union never appear as standalone types of declarations.
	return model.TypeRef{Kind: "basic", Name: t.String()}
}

func (w *walker) elem(kind string, e types.Type) model.TypeRef {
	r := w.ref(e)
	return model.TypeRef{Kind: kind, Elem: &r}
}

// conventional is the package name that an import path suggests: its last element, or the one before a major-version element (`v2`).
func conventional(path string) string {
	parts := strings.Split(path, "/")
	last := parts[len(parts)-1]
	if len(parts) > 1 && majorVersion.MatchString(last) {
		last = parts[len(parts)-2]
	}
	return last
}

var majorVersion = regexp.MustCompile(`^v[0-9]+$`)

func (w *walker) namedRef(o *types.TypeName, args *types.TypeList) model.TypeRef {
	r := model.TypeRef{Kind: "named", Name: o.Name()}
	if o.Pkg() != nil {
		r.Pkg = o.Pkg().Path()
		if conventional(r.Pkg) != o.Pkg().Name() {
			r.PkgName = o.Pkg().Name()
		}
	}
	for i := 0; args != nil && i < args.Len(); i++ {
		r.Args = append(r.Args, w.ref(args.At(i)))
	}
	return r
}

// collectDocs maps declaration names ("F", "T", "T.M", also interface
// methods) to their doc comment text.
func collectDocs(pkg *packages.Package) map[string]string {
	docs := map[string]string{}
	set := func(key string, groups ...*ast.CommentGroup) {
		for _, g := range groups {
			if g != nil {
				docs[key] = g.Text()
				return
			}
		}
	}
	for _, f := range pkg.Syntax {
		for _, d := range f.Decls {
			switch d := d.(type) {
			case *ast.FuncDecl:
				if d.Recv == nil {
					set(d.Name.Name, d.Doc)
				} else if recv := recvName(d.Recv.List[0].Type); recv != "" {
					set(recv+"."+d.Name.Name, d.Doc)
				}
			case *ast.GenDecl:
				if d.Tok == token.IMPORT {
					continue
				}
				for _, s := range d.Specs {
					var genDoc *ast.CommentGroup
					if len(d.Specs) == 1 {
						genDoc = d.Doc
					}
					switch s := s.(type) {
					case *ast.TypeSpec:
						set(s.Name.Name, s.Doc, genDoc)
						if it, ok := s.Type.(*ast.InterfaceType); ok {
							for _, m := range it.Methods.List {
								for _, n := range m.Names {
									set(s.Name.Name+"."+n.Name, m.Doc)
								}
							}
						}
					case *ast.ValueSpec:
						for _, n := range s.Names {
							set(n.Name, s.Doc, genDoc)
						}
					}
				}
			}
		}
	}
	return docs
}

func recvName(e ast.Expr) string {
	for {
		switch t := e.(type) {
		case *ast.StarExpr:
			e = t.X
		case *ast.ParenExpr:
			e = t.X
		case *ast.IndexExpr:
			e = t.X
		case *ast.IndexListExpr:
			e = t.X
		case *ast.Ident:
			return t.Name
		default:
			return ""
		}
	}
}
