// Package outparams is the P-310 phase 1 spike (docs/research/2026-12-out-parameter-detection.md):
// it decides which parameters of a bound Go package are out-parameters, that
// is, parameters that Go writes through, so that a stub can type them GoOut.
//
// Three sources, in priority order:
//  1. overrides (the proposed gokt.yaml bind.out, "-key" removes a finding);
//  2. the curated standard library list (Curated);
//  3. body analysis on SSA built from the syntax that gokt-bind already loads:
//     an `any` parameter is an out-parameter only with write evidence (a
//     reflect Set* below an Elem, a store through a pointer that a type
//     assertion took out of it, an error or panic when it is not a pointer,
//     or the value passed on to such a parameter), propagated through the
//     static call graph to a fixpoint. Reading by reflection (fmt.Println)
//     is no evidence.
//
// The package is experimental and not used by gokt-bind.
package outparams

import (
	"go/ast"
	"go/types"
	"regexp"
	"sort"
	"strconv"
	"strings"
	"time"

	"golang.org/x/tools/go/packages"
	"golang.org/x/tools/go/ssa"
	"golang.org/x/tools/go/ssa/ssautil"
)

// Parameter kinds that are candidates.
const (
	KindAny      = "any"    // an empty interface: any, interface{}, a named empty interface (stub: Any?)
	KindVariadic = "...any" // a variadic empty interface (stub: vararg Any?)
	KindPtr      = "*T"     // a pointer to a value type: basic, slice, map (stub: T?, P-107 takes &x of a var)
)

// Finding is the verdict for one candidate parameter of an exported function or method.
type Finding struct {
	Key   string // "<import path>.<Func>.<param>" or "<import path>.<Type>.<Method>.<param>"
	Pkg   string
	Func  string // "Unmarshal", "Rows.Scan"
	Param string
	Kind  string

	Out    bool   // the verdict: GoOut in the stub (any) / written or stored (*T)
	Source string // override | curated | body | "" (not out)

	Curated  bool // in Curated
	Body     bool // body analysis found write evidence or a pointer check
	Override int  // +1 bind.out lists it, -1 bind.out removes it ("-key")

	Writes   bool   // body: a write through the argument
	PtrCheck bool   // body: an error / panic when the argument is not a pointer
	Escapes  bool   // body (*T): the pointer is stored where Go may write through it later
	Opaque   bool   // body: the value reaches a call the analysis cannot follow
	Elems    bool   // body (...any): Go replaces elements of the variadic slice itself (no pointer needed, a Kotlin vararg loses the values)
	Evidence string // body: the first evidence with position and call chain
	DocHint  bool   // the doc comment talks about a pointer (a candidate for bind.out, never decides)
}

// Stats are the costs of one Analyze.
type Stats struct {
	Candidates int
	SSACreate  time.Duration // ssautil.AllPackages: SSA packages (members, no bodies) of the whole load graph
	Analyse    time.Duration // summaries including the bodies built on demand
	Built      int           // packages whose SSA bodies were built
	Visits     int           // function analyses (all fixpoint rounds)
	Summaries  int
	Converged  bool
}

// Options of Analyze.
type Options struct {
	// Overrides are bind.out entries: "key" adds an out-parameter, "-key" removes one.
	Overrides []string
	// BodyOnly does not use the curated list (nor the overrides) as evidence inside
	// body analysis: a call of fmt.Fscan is then followed into its body instead of
	// being trusted. Used to measure body analysis against the curated list.
	BodyOnly bool
}

// Analyze classifies the candidate parameters of the exported functions and
// methods of pkgs (loaded with load.Mode, which has the syntax and types of
// every dependency).
func Analyze(pkgs []*packages.Package, opt Options) ([]Finding, Stats) {
	var stats Stats
	t0 := time.Now()
	prog, ssaPkgs := ssautil.AllPackages(pkgs, ssa.BuilderMode(0))
	stats.SSACreate = time.Since(t0)

	t1 := time.Now()
	curated := map[string]bool{}
	for _, k := range Curated {
		curated[k] = true
	}
	over := map[string]int{}
	for _, k := range opt.Overrides {
		if strings.HasPrefix(k, "-") {
			over[k[1:]] = -1
		} else {
			over[k] = 1
		}
	}
	isOut := func(k string) bool { return over[k] > 0 || over[k] == 0 && curated[k] }
	e := newEngine(prog, func(fn *ssa.Function, idx int) (string, bool) {
		if opt.BodyOnly {
			return "", false
		}
		k := paramKey(fn, idx)
		return k, k != "" && isOut(k)
	})

	type cand struct {
		f    Finding
		fn   *ssa.Function
		idx  int
		root state
	}
	var cands []cand
	for i, p := range pkgs {
		sp := ssaPkgs[i]
		if sp == nil {
			continue
		}
		e.build(sp)
		docs := funcDocs(p)
		scope := p.Types.Scope()
		for _, name := range scope.Names() {
			obj := scope.Lookup(name)
			if !obj.Exported() {
				continue
			}
			var funcs []*types.Func
			owner := ""
			switch o := obj.(type) {
			case *types.Func:
				funcs = append(funcs, o)
			case *types.TypeName:
				named, ok := o.Type().(*types.Named)
				if o.IsAlias() || !ok || types.IsInterface(named) {
					continue
				}
				owner = o.Name() + "."
				for m := range named.Methods() {
					if m.Exported() {
						funcs = append(funcs, m)
					}
				}
				sort.Slice(funcs, func(i, j int) bool { return funcs[i].Name() < funcs[j].Name() })
			}
			for _, f := range funcs {
				fn := prog.FuncValue(f)
				if fn == nil {
					continue
				}
				sig := f.Signature()
				off := 0
				if sig.Recv() != nil {
					off = 1
				}
				for j := 0; j < sig.Params().Len(); j++ {
					v := sig.Params().At(j)
					kind, root := classify(v.Type(), sig.Variadic() && j == sig.Params().Len()-1)
					if kind == "" {
						continue
					}
					fname := owner + f.Name()
					c := cand{fn: fn, idx: j + off, root: root}
					c.f = Finding{
						Key: p.PkgPath + "." + fname + "." + paramName(v, j), Pkg: p.PkgPath, Func: fname,
						Param: paramName(v, j), Kind: kind, DocHint: docHint.MatchString(docs[fname]),
					}
					cands = append(cands, c)
				}
			}
		}
	}
	for _, c := range cands {
		e.summary(key{fn: c.fn, idx: c.idx, st: c.root})
	}
	stats.Converged = e.solve()
	var out []Finding
	for _, c := range cands {
		f := c.f
		s := e.sums[key{fn: c.fn, idx: c.idx, st: c.root}]
		f.Writes, f.PtrCheck, f.Escapes, f.Opaque, f.Elems, f.Evidence = s.writes, s.ptrCheck, s.escapes, s.opaque, s.elems, s.evidence
		f.Body = s.writes || s.ptrCheck
		f.Curated = curated[f.Key]
		f.Override = over[f.Key]
		bodyOut := f.Body
		if f.Kind == KindPtr {
			bodyOut = s.writes || s.escapes
		}
		switch {
		case f.Override != 0:
			f.Out, f.Source = f.Override > 0, "override"
		case f.Curated:
			f.Out, f.Source = true, "curated"
		case bodyOut:
			f.Out, f.Source = true, "body"
		}
		if !f.Out {
			f.Source = ""
		}
		out = append(out, f)
	}
	stats.Analyse = time.Since(t1)
	stats.Candidates = len(out)
	stats.Built = len(e.built)
	stats.Visits = e.visits
	stats.Summaries = len(e.sums)
	return out, stats
}

// classify returns the kind and root state of a candidate parameter type, or "".
func classify(t types.Type, variadic bool) (string, state) {
	if variadic {
		if s, ok := t.(*types.Slice); ok && isEmptyIface(s.Elem()) {
			return KindVariadic, sElems | sOwnElems
		}
		return "", 0
	}
	if isEmptyIface(t) {
		return KindAny, sIface
	}
	if p, ok := types.Unalias(t).(*types.Pointer); ok {
		switch u := p.Elem().Underlying().(type) {
		case *types.Basic:
			if u.Kind() != types.UnsafePointer {
				return KindPtr, sPtr
			}
		case *types.Slice, *types.Map:
			return KindPtr, sPtr
		}
	}
	return "", 0
}

func isEmptyIface(t types.Type) bool {
	if _, ok := types.Unalias(t).(*types.TypeParam); ok {
		return false
	}
	it, ok := t.Underlying().(*types.Interface)
	return ok && it.Empty()
}

func paramName(v *types.Var, i int) string {
	if v.Name() == "" || v.Name() == "_" {
		return "#" + strconv.Itoa(i)
	}
	return v.Name()
}

// paramKey is the bind.out key of parameter idx of fn's SSA parameters (the
// receiver is parameter 0 of a method), "" for the receiver or a function
// that is no declared package function or method.
func paramKey(fn *ssa.Function, idx int) string {
	if o := fn.Origin(); o != nil {
		fn = o
	}
	obj, ok := fn.Object().(*types.Func)
	if !ok || obj.Pkg() == nil || fn.Parent() != nil {
		return ""
	}
	sig := obj.Signature()
	name := obj.Name()
	if r := sig.Recv(); r != nil {
		t := r.Type()
		if p, ok := t.(*types.Pointer); ok {
			t = p.Elem()
		}
		n, ok := types.Unalias(t).(*types.Named)
		if !ok {
			return ""
		}
		name = n.Obj().Name() + "." + name
		idx--
	}
	if idx < 0 || idx >= sig.Params().Len() {
		return ""
	}
	return obj.Pkg().Path() + "." + name + "." + paramName(sig.Params().At(idx), idx)
}

// docHint matches doc comments that talk about pointers; a hint is only a
// candidate for bind.out, it never decides.
var docHint = regexp.MustCompile(`(?i)\bpointer\b|pointed to|points to`)

func funcDocs(p *packages.Package) map[string]string {
	docs := map[string]string{}
	for _, f := range p.Syntax {
		for _, d := range f.Decls {
			fd, ok := d.(*ast.FuncDecl)
			if !ok || fd.Doc == nil {
				continue
			}
			name := fd.Name.Name
			if fd.Recv != nil && len(fd.Recv.List) > 0 {
				name = recvName(fd.Recv.List[0].Type) + "." + name
			}
			docs[name] = fd.Doc.Text()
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
