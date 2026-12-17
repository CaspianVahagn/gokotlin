package outparams

import (
	"fmt"
	"go/constant"
	"go/token"
	"go/types"
	"path/filepath"

	"golang.org/x/tools/go/ssa"
)

// state is what a value of the analysed function holds relative to the
// argument that the caller passed for the root parameter. A value may hold
// several (a phi of two paths).
type state uint32

const (
	sIface       state = 1 << iota // an interface value that holds the caller's argument
	sElems                         // a slice whose elements are sIface (a variadic ...any)
	sElemAddr                      // the address of an element of an sElems slice / sArr array
	sArr                           // a pointer to a local array whose elements are sIface (variadic construction)
	sPtr                           // the caller's pointer itself (*T)
	sInto                          // an address inside the caller's pointee (&p.f, &p[i])
	sRV                            // reflect.Value of the caller's argument (not dereferenced)
	sRVDeref                       // reflect.Value of memory that the caller's pointer reaches (settable)
	sRT                            // reflect.Type of the caller's argument
	sKind                          // the reflect.Kind of an sRV / sRT
	sNotPtr                        // a bool that is true exactly when the argument is not a pointer
	sIsPtr                         // a bool that is true exactly when the argument is a pointer
	sOwnElems                      // with sElems: the caller's own slice (not one built here), whose elements a store replaces
	sOwnElemAddr                   // the address of an element of the caller's slice
	sElemIface                     // an interface that holds the address of an element of the caller's slice
	sElemPtr                       // that address taken out by a type assertion

	direct    = sIface | sElems | sElemAddr | sArr | sPtr | sInto | sRV | sRVDeref | sRT | sOwnElems | sOwnElemAddr | sElemIface | sElemPtr
	cellShift = 16 // state<<cellShift: a pointer to a local variable that holds state
)

// key names one summary: a function, a parameter index (or -1-k for free
// variable k of a closure), the state the caller passes there and the
// parameters that the call site passes a constant bool to (bit i of known:
// parameter i is the constant bit i of val). The constants prune branches,
// so a write under `if !shouldInitNilPointers { return }` is not evidence
// for a caller that passes false (encoding/xml marshal).
type key struct {
	fn         *ssa.Function
	idx        int
	st         state
	known, val uint32
}

// summary is what a function does with the value of one root parameter.
type summary struct {
	writes   bool   // writes into memory that the caller's pointer reaches
	ptrCheck bool   // an error / panic when the argument is not a pointer
	escapes  bool   // a pointer (sPtr / sInto) is stored outside the function's locals
	opaque   bool   // the value reaches a call the analysis cannot follow (interface method, func value, no body)
	elems    bool   // replaces elements of the caller's slice (modernc sqlite SQLitePreUpdateData.New(dest ...any))
	evidence string // the first write or check, with its position and the call chain
	results  []state
}

func (s *summary) merge(o *summary) bool {
	changed := false
	if o.writes && !s.writes {
		s.writes, changed = true, true
	}
	if o.ptrCheck && !s.ptrCheck {
		s.ptrCheck, changed = true, true
	}
	if o.escapes && !s.escapes {
		s.escapes, changed = true, true
	}
	if o.opaque && !s.opaque {
		s.opaque, changed = true, true
	}
	if o.elems && !s.elems {
		s.elems, changed = true, true
	}
	if s.evidence == "" && o.evidence != "" {
		s.evidence, changed = o.evidence, true
	}
	for len(s.results) < len(o.results) {
		s.results = append(s.results, 0)
	}
	for i, r := range o.results {
		if r&^s.results[i] != 0 {
			s.results[i] |= r
			changed = true
		}
	}
	return changed
}

// engine computes summaries to a fixpoint.
type engine struct {
	prog     *ssa.Program
	curated  func(fn *ssa.Function, idx int) (string, bool)
	sums     map[key]*summary
	order    []key
	noReturn map[*ssa.Function]bool
	nonNil   map[*ssa.Function]bool
	built    map[*ssa.Package]bool
	visits   int // function analyses run (for the statistics)
}

func newEngine(prog *ssa.Program, curated func(*ssa.Function, int) (string, bool)) *engine {
	return &engine{prog: prog, curated: curated, sums: map[key]*summary{}, noReturn: map[*ssa.Function]bool{}, nonNil: map[*ssa.Function]bool{}, built: map[*ssa.Package]bool{}}
}

// maxRounds bounds the global fixpoint. Summaries only grow and the lattice
// is finite, so the loop ends by itself; the cap is a guard against a bug,
// reported by solve.
const maxRounds = 100

// summary returns the summary of k, computing it on first request. A
// request inside a recursion cycle sees the partial summary; solve repeats
// all analyses until nothing grows.
func (e *engine) summary(k key) *summary {
	if s, ok := e.sums[k]; ok {
		return s
	}
	s := &summary{}
	e.sums[k] = s
	e.order = append(e.order, k)
	s.merge(e.analyse(k))
	return s
}

// solve re-runs every summary until none changes; false if the cap was hit.
func (e *engine) solve() bool {
	for round := 0; round < maxRounds; round++ {
		changed := false
		for i := 0; i < len(e.order); i++ { // order grows while iterating
			k := e.order[i]
			if e.sums[k].merge(e.analyse(k)) {
				changed = true
			}
		}
		if !changed {
			return true
		}
	}
	return false
}

// body returns the function whose instructions describe fn: fn itself
// (its package built on demand), or the generic origin of an instance
// whose body is not built. nil when there is no Go body (assembly, linkname).
func (e *engine) body(fn *ssa.Function) *ssa.Function {
	if fn.Blocks == nil && fn.Pkg != nil {
		e.build(fn.Pkg)
	}
	if fn.Blocks == nil {
		if o := fn.Origin(); o != nil {
			if o.Blocks == nil && o.Pkg != nil {
				e.build(o.Pkg)
			}
			fn = o
		}
	}
	if fn.Blocks == nil {
		return nil
	}
	return fn
}

// build builds the SSA bodies of one package on first use (Build is idempotent).
func (e *engine) build(p *ssa.Package) {
	if !e.built[p] {
		e.built[p] = true
		p.Build()
	}
}

// fnAnalysis is one run over one function for one root.
type fnAnalysis struct {
	e      *engine
	fn     *ssa.Function
	st     map[ssa.Value]state
	tup    map[ssa.Value][]state
	out    summary
	work   []ssa.Instruction
	queued map[ssa.Instruction]bool
	reach  map[*ssa.BasicBlock]bool
}

// reachable is the set of blocks of fn reachable from its entry (and its
// recover block) when the parameters in known have the bool values in val.
func reachable(fn *ssa.Function, known, val uint32) map[*ssa.BasicBlock]bool {
	r := map[*ssa.BasicBlock]bool{}
	param := func(v ssa.Value) (bool, bool) {
		neg := false
		if u, ok := v.(*ssa.UnOp); ok && u.Op == token.NOT {
			v, neg = u.X, true
		}
		p, ok := v.(*ssa.Parameter)
		if !ok {
			return false, false
		}
		for i, q := range fn.Params {
			if q == p && i < 32 && known&(1<<i) != 0 {
				return (val&(1<<i) != 0) != neg, true
			}
		}
		return false, false
	}
	var visit func(b *ssa.BasicBlock)
	visit = func(b *ssa.BasicBlock) {
		if b == nil || r[b] {
			return
		}
		r[b] = true
		if n := len(b.Instrs); n > 0 {
			if in, ok := b.Instrs[n-1].(*ssa.If); ok {
				if c, ok := param(in.Cond); ok {
					if c {
						visit(b.Succs[0])
					} else {
						visit(b.Succs[1])
					}
					return
				}
			}
		}
		for _, s := range b.Succs {
			visit(s)
		}
	}
	if len(fn.Blocks) > 0 {
		visit(fn.Blocks[0])
	}
	visit(fn.Recover)
	return r
}

func (e *engine) analyse(k key) *summary {
	e.visits++
	fn := e.body(k.fn)
	if fn == nil {
		return &summary{opaque: true}
	}
	a := &fnAnalysis{e: e, fn: fn, st: map[ssa.Value]state{}, tup: map[ssa.Value][]state{}, queued: map[ssa.Instruction]bool{}}
	a.reach = reachable(fn, k.known, k.val)
	a.out.results = make([]state, fn.Signature.Results().Len())
	var root ssa.Value
	if k.idx >= 0 {
		if k.idx >= len(fn.Params) {
			return &summary{}
		}
		root = fn.Params[k.idx]
	} else {
		if -1-k.idx >= len(fn.FreeVars) {
			return &summary{}
		}
		root = fn.FreeVars[-1-k.idx]
	}
	a.set(root, k.st)
	for len(a.work) > 0 {
		in := a.work[0]
		a.work = a.work[1:]
		a.queued[in] = false
		a.step(in)
	}
	return &a.out
}

func (a *fnAnalysis) get(v ssa.Value) state { return a.st[v] }

func (a *fnAnalysis) set(v ssa.Value, s state) {
	if v == nil || s&^a.st[v] == 0 {
		return
	}
	a.st[v] |= s
	a.enqueueReferrers(v)
}

func (a *fnAnalysis) setTuple(v ssa.Value, ts []state) {
	cur := a.tup[v]
	for len(cur) < len(ts) {
		cur = append(cur, 0)
	}
	grew := false
	for i, s := range ts {
		if s&^cur[i] != 0 {
			cur[i] |= s
			grew = true
		}
	}
	a.tup[v] = cur
	if grew {
		a.enqueueReferrers(v)
	}
}

func (a *fnAnalysis) enqueueReferrers(v ssa.Value) {
	refs := v.Referrers()
	if refs == nil {
		return
	}
	for _, in := range *refs {
		if in.Block() != nil && !a.reach[in.Block()] {
			continue
		}
		if !a.queued[in] {
			a.queued[in] = true
			a.work = append(a.work, in)
		}
	}
}

func (a *fnAnalysis) pos(p token.Pos) string {
	if !p.IsValid() {
		p = a.fn.Pos()
	}
	if !p.IsValid() {
		return a.fn.String()
	}
	pp := a.e.prog.Fset.Position(p)
	return fmt.Sprintf("%s:%d", filepath.Join(filepath.Base(filepath.Dir(pp.Filename)), filepath.Base(pp.Filename)), pp.Line)
}

func (a *fnAnalysis) write(ev string) {
	a.out.writes = true
	if a.out.evidence == "" {
		a.out.evidence = ev
	}
}

func (a *fnAnalysis) check(ev string) {
	a.out.ptrCheck = true
	if a.out.evidence == "" {
		a.out.evidence = ev
	}
}

// escape records a tainted value stored outside the function's locals.
func (a *fnAnalysis) escape(s state) {
	if s&(sPtr|sInto) != 0 {
		a.out.escapes = true
	}
}

// step is the transfer function of one instruction. Every SSA instruction
// kind is listed; the ones without an effect on the tracked states say so.
func (a *fnAnalysis) step(instr ssa.Instruction) {
	switch in := instr.(type) {
	case *ssa.Alloc, *ssa.DebugRef, *ssa.Jump, *ssa.Lookup, *ssa.MakeChan,
		*ssa.MakeMap, *ssa.MakeSlice, *ssa.Next, *ssa.Range, *ssa.RunDefers, *ssa.Select,
		*ssa.Field, *ssa.Index, *ssa.Panic:
		// no state flows through these: a struct field / array element read by value is a copy,
		// a map lookup reads, a Panic is handled by failing().
	case *ssa.Phi:
		var s state
		for i, e := range in.Edges {
			if a.reach[in.Block().Preds[i]] {
				s |= a.get(e)
			}
		}
		a.set(in, s)
	case *ssa.Extract:
		if ts := a.tup[in.Tuple]; in.Index < len(ts) {
			a.set(in, ts[in.Index])
		}
	case *ssa.ChangeType:
		a.set(in, a.get(in.X))
	case *ssa.ChangeInterface:
		a.set(in, a.get(in.X)&(sIface|sElemIface))
	case *ssa.Convert:
		a.set(in, a.get(in.X)&(sPtr|sInto)) // *T <-> unsafe.Pointer keeps the address
	case *ssa.MultiConvert:
		a.set(in, a.get(in.X)&(sPtr|sInto))
	case *ssa.SliceToArrayPointer:
	case *ssa.MakeInterface:
		s := a.get(in.X)
		if s&(sPtr|sInto) != 0 {
			a.set(in, sIface)
		}
		if s&(sOwnElemAddr|sElemPtr) != 0 {
			a.set(in, sElemIface)
		}
	case *ssa.TypeAssert:
		var out state
		if a.get(in.X)&sIface != 0 {
			switch t := in.AssertedType.Underlying().(type) {
			case *types.Pointer:
				// A pointer to a struct is not followed: Kotlin holds a Go struct by its
				// pointer anyway, and a method that mutates it (x509: key.Precompute())
				// is no out-parameter contract. A pointer to a value type is.
				if _, isStruct := t.Elem().Underlying().(*types.Struct); !isStruct {
					out = sPtr
				}
			case *types.Interface:
				out = sIface
			}
		}
		if a.get(in.X)&sElemIface != 0 {
			switch in.AssertedType.Underlying().(type) {
			case *types.Pointer:
				out |= sElemPtr
			case *types.Interface:
				out |= sElemIface
			}
		}
		if in.CommaOk {
			a.setTuple(in, []state{out, 0})
		} else {
			a.set(in, out)
		}
	case *ssa.FieldAddr:
		if a.get(in.X)&(sPtr|sInto) != 0 {
			a.set(in, sInto)
		}
	case *ssa.IndexAddr:
		s := a.get(in.X)
		var out state
		if s&(sElems|sArr) != 0 {
			out |= sElemAddr
		}
		if s&sOwnElems != 0 {
			out |= sOwnElemAddr
		}
		if s&(sPtr|sInto) != 0 { // a pointer to an array of the caller
			out |= sInto
		}
		a.set(in, out)
	case *ssa.Slice:
		if s := a.get(in.X); s&(sElems|sArr) != 0 {
			a.set(in, sElems|s&sOwnElems)
		}
	case *ssa.UnOp:
		s := a.get(in.X)
		switch in.Op {
		case token.MUL: // a load
			out := (s >> cellShift) & direct
			if s&sElemAddr != 0 {
				out |= sIface
			}
			a.set(in, out)
		case token.NOT:
			var out state
			if s&sNotPtr != 0 {
				out |= sIsPtr
			}
			if s&sIsPtr != 0 {
				out |= sNotPtr
			}
			a.set(in, out)
		}
	case *ssa.BinOp:
		if in.Op != token.EQL && in.Op != token.NEQ {
			return
		}
		x, y := in.X, in.Y
		if a.get(y)&sKind != 0 {
			x, y = y, x
		}
		if a.get(x)&sKind == 0 || !isPointerKind(y) || !onlyPointerTests(x) {
			return
		}
		if in.Op == token.NEQ {
			a.set(in, sNotPtr)
		} else {
			a.set(in, sIsPtr)
		}
	case *ssa.If:
		s := a.get(in.Cond)
		b := in.Block()
		if s&sNotPtr != 0 && a.failing(b.Succs[0]) {
			a.check("non-pointer -> error/panic at " + a.pos(in.Cond.Pos()))
		}
		if s&sIsPtr != 0 && a.failing(b.Succs[1]) {
			a.check("non-pointer -> error/panic at " + a.pos(in.Cond.Pos()))
		}
	case *ssa.Store:
		if a.get(in.Addr)&(sPtr|sInto) != 0 {
			a.write("store through the pointer at " + a.pos(in.Pos()))
		}
		if a.get(in.Addr)&(sOwnElemAddr|sElemPtr) != 0 {
			a.out.elems = true
		}
		vs := a.get(in.Val)
		if vs == 0 {
			return
		}
		switch addr := in.Addr.(type) {
		case *ssa.Alloc: // a local variable (also one a closure captures)
			a.set(addr, (vs&direct)<<cellShift)
		case *ssa.IndexAddr:
			if vs&sIface != 0 {
				switch x := addr.X.(type) {
				case *ssa.Alloc:
					a.set(x, sArr)
					return
				case *ssa.MakeSlice:
					a.set(x, sElems)
					return
				}
			}
			a.escape(vs)
		default:
			a.escape(vs)
		}
	case *ssa.MapUpdate:
		a.escape(a.get(in.Key) | a.get(in.Value))
	case *ssa.Send:
		a.escape(a.get(in.X))
	case *ssa.Return:
		for i, r := range in.Results {
			if i < len(a.out.results) {
				a.out.results[i] |= a.get(r) & (direct | direct<<cellShift)
			}
		}
	case *ssa.Call:
		a.call(in.Common(), in, in.Pos())
	case *ssa.Go:
		a.call(in.Common(), nil, in.Pos())
	case *ssa.Defer:
		a.call(in.Common(), nil, in.Pos())
	case *ssa.MakeClosure:
		fn, ok := in.Fn.(*ssa.Function)
		if !ok {
			return
		}
		for k, b := range in.Bindings {
			if s := a.get(b); s != 0 {
				a.absorb(a.e.summary(key{fn: fn, idx: -1 - k, st: s}), fn.String()+" (closure)")
			}
		}
	default:
		// an instruction kind added to go/ssa after this was written: conservative (no state)
	}
}

// absorb merges a callee summary into the current function's result.
func (a *fnAnalysis) absorb(s *summary, via string) {
	if s.writes {
		a.write("-> " + via + ": " + s.evidence)
	}
	if s.ptrCheck {
		a.check("-> " + via + ": " + s.evidence)
	}
	if s.escapes {
		a.out.escapes = true
	}
	if s.opaque {
		a.out.opaque = true
	}
	if s.elems {
		a.out.elems = true
	}
}

// onlyPointerTests reports whether every comparison of the kind value k is
// with reflect.Pointer. A kind that is also compared with other kinds is a
// dispatch (`switch v.Kind() { case Struct: ...; case Map: ...; case Pointer: ... }`,
// text/template), whose "not a pointer" branch is "none of the kinds", not a
// demand for a pointer.
func onlyPointerTests(k ssa.Value) bool {
	refs := k.Referrers()
	if refs == nil {
		return true
	}
	for _, in := range *refs {
		b, ok := in.(*ssa.BinOp)
		if !ok {
			continue
		}
		other := b.Y
		if other == k {
			other = b.X
		}
		if _, isConst := other.(*ssa.Const); isConst && !isPointerKind(other) {
			return false
		}
	}
	return true
}

// isPointerKind is reflect.Pointer (reflect.Ptr) or reflectlite.Ptr (abi.Pointer), the constant 22.
func isPointerKind(v ssa.Value) bool {
	c, ok := v.(*ssa.Const)
	if !ok || c.Value == nil || c.Value.Kind() != constant.Int {
		return false
	}
	n, ok := types.Unalias(c.Type()).(*types.Named)
	if !ok || n.Obj().Name() != "Kind" || n.Obj().Pkg() == nil {
		return false
	}
	// reflectlite.Kind is an alias of internal/abi.Kind (errors.As)
	if p := n.Obj().Pkg().Path(); !isReflectPkg(p) && p != "internal/abi" {
		return false
	}
	k, exact := constant.Int64Val(c.Value)
	return exact && k == 22
}

func isReflectPkg(path string) bool { return path == "reflect" || path == "internal/reflectlite" }

// failing reports whether every path from b ends in a panic, a call that
// never returns, or a return of a non-nil error.
func (a *fnAnalysis) failing(b *ssa.BasicBlock) bool {
	return a.failingFrom(b, map[*ssa.BasicBlock]int{})
}

// failingFrom memoises per block: 1 in progress (a loop back is no definite
// failure), 2 failing, 3 not failing; two branches that join again share the result.
func (a *fnAnalysis) failingFrom(b *ssa.BasicBlock, memo map[*ssa.BasicBlock]int) bool {
	switch memo[b] {
	case 1, 3:
		return false
	case 2:
		return true
	}
	memo[b] = 1
	r := a.blockFails(b, memo)
	if r {
		memo[b] = 2
	} else {
		memo[b] = 3
	}
	return r
}

func (a *fnAnalysis) blockFails(b *ssa.BasicBlock, memo map[*ssa.BasicBlock]int) bool {
	for _, instr := range b.Instrs {
		switch in := instr.(type) {
		case *ssa.Panic:
			return true
		case *ssa.Call:
			if fn := in.Common().StaticCallee(); fn != nil && a.e.never(fn) {
				return true
			}
		case *ssa.Return:
			return a.returnsError(in)
		}
	}
	if len(b.Succs) == 0 {
		return false
	}
	for _, s := range b.Succs {
		if !a.failingFrom(s, memo) {
			return false
		}
	}
	return true
}

var errorType = types.Universe.Lookup("error").Type()

func (a *fnAnalysis) returnsError(r *ssa.Return) bool {
	res := a.fn.Signature.Results()
	if res.Len() == 0 || len(r.Results) != res.Len() || !types.Identical(res.At(res.Len()-1).Type(), errorType) {
		return false
	}
	return a.e.nonNilError(r.Results[len(r.Results)-1], r.Block(), 0)
}

// nonNilError reports whether the error value v is never nil: an interface
// made from a concrete value (`&InvalidUnmarshalError{...}`), a package
// variable (a sentinel such as `errNilPtr`), the result of a function that
// only returns such values (`errors.New`, `fmt.Errorf`), or a phi of these.
// A field (`return dec.err`) or a variable that may be nil is not, unless
// the block `at` that uses it is only reached when `v != nil` (fmt.Errorf:
// `if err = errorf(...); err != nil { return err }`).
func (e *engine) nonNilError(v ssa.Value, at *ssa.BasicBlock, depth int) bool {
	if depth > 8 {
		return false
	}
	if at != nil && guardedNonNil(v, at) {
		return true
	}
	switch v := v.(type) {
	case *ssa.MakeInterface:
		return true
	case *ssa.ChangeInterface:
		return e.nonNilError(v.X, at, depth+1)
	case *ssa.UnOp:
		_, global := v.X.(*ssa.Global)
		return v.Op == token.MUL && global
	case *ssa.Phi:
		for i, x := range v.Edges {
			if !e.nonNilError(x, v.Block().Preds[i], depth+1) {
				return false
			}
		}
		return len(v.Edges) > 0
	case *ssa.Call:
		fn := v.Common().StaticCallee()
		if fn == nil || v.Common().Signature().Results().Len() != 1 {
			return false
		}
		return e.returnsNonNil(fn, depth+1)
	}
	return false
}

// guardedNonNil reports whether block b is only reached through the branch
// of a `v != nil` (or `v == nil` else) test that dominates it.
func guardedNonNil(v ssa.Value, b *ssa.BasicBlock) bool {
	for d := b; d != nil; d = d.Idom() {
		dom := d.Idom()
		if dom == nil || len(dom.Instrs) == 0 {
			continue
		}
		in, ok := dom.Instrs[len(dom.Instrs)-1].(*ssa.If)
		if !ok {
			continue
		}
		c, ok := in.Cond.(*ssa.BinOp)
		if !ok || (c.Op != token.NEQ && c.Op != token.EQL) {
			continue
		}
		other := c.Y
		if c.Y == v {
			other = c.X
		} else if c.X != v {
			continue
		}
		if k, ok := other.(*ssa.Const); !ok || !k.IsNil() {
			continue
		}
		taken := dom.Succs[0] // v != nil is true
		if c.Op == token.EQL {
			taken = dom.Succs[1]
		}
		if taken.Dominates(b) && len(taken.Preds) == 1 {
			return true
		}
	}
	return false
}

// returnsNonNil reports whether every return of fn (one result) is a non-nil error.
func (e *engine) returnsNonNil(fn *ssa.Function, depth int) bool {
	if v, ok := e.nonNil[fn]; ok {
		return v
	}
	e.nonNil[fn] = false // a recursive call is not proof
	b := e.body(fn)
	if b == nil {
		return false
	}
	found := false
	for _, blk := range b.Blocks {
		for _, in := range blk.Instrs {
			if r, ok := in.(*ssa.Return); ok {
				if len(r.Results) != 1 || !e.nonNilError(r.Results[0], blk, depth) {
					return false
				}
				found = true
			}
		}
	}
	e.nonNil[fn] = found
	return found
}

// never reports whether fn has a body without any return (it panics or loops).
func (e *engine) never(fn *ssa.Function) bool {
	if v, ok := e.noReturn[fn]; ok {
		return v
	}
	e.noReturn[fn] = false
	b := e.body(fn)
	if b == nil {
		return false
	}
	for _, blk := range b.Blocks {
		for _, in := range blk.Instrs {
			if _, ok := in.(*ssa.Return); ok {
				return false
			}
		}
	}
	e.noReturn[fn] = true
	return true
}

// call handles a call, go or defer. v is the call's value (nil for go / defer).
func (a *fnAnalysis) call(c *ssa.CallCommon, v *ssa.Call, pos token.Pos) {
	if c.IsInvoke() { // an interface method: only reflect.Type.Kind is understood
		if a.get(c.Value)&sRT != 0 && c.Method.Name() == "Kind" && v != nil {
			a.set(v, sKind)
		}
		if a.taintedArgs(c) || a.get(c.Value)&(direct|direct<<cellShift)&^sRT != 0 {
			a.out.opaque = true
		}
		return
	}
	if b, ok := c.Value.(*ssa.Builtin); ok {
		a.builtin(b, c, v)
		return
	}
	fn := c.StaticCallee()
	if fn == nil { // a func value
		if a.taintedArgs(c) {
			a.out.opaque = true
		}
		return
	}
	if fn.Pkg != nil && isReflectPkg(fn.Pkg.Pkg.Path()) || fn.Pkg == nil && fn.Signature.Recv() != nil && isReflectRecv(fn.Signature.Recv().Type()) {
		a.reflectCall(fn, c, v, pos)
		return
	}
	if o := fn.Origin(); o != nil && o.Pkg != nil && isReflectPkg(o.Pkg.Pkg.Path()) {
		return
	}
	var results []state
	var known, val uint32
	for i, arg := range c.Args {
		if k, ok := arg.(*ssa.Const); ok && i < 32 && k.Value != nil && k.Value.Kind() == constant.Bool {
			known |= 1 << i
			if constant.BoolVal(k.Value) {
				val |= 1 << i
			}
		}
	}
	for i, arg := range c.Args {
		s := a.get(arg) &^ (sKind | sNotPtr | sIsPtr)
		if s == 0 {
			continue
		}
		if name, ok := a.e.curated(fn, i); ok && s&(sIface|sElems|sPtr) != 0 {
			a.write("-> " + name + " (curated) at " + a.pos(pos))
			continue
		}
		sum := a.e.summary(key{fn: fn, idx: i, st: s, known: known, val: val})
		a.absorb(sum, fn.String()+" at "+a.pos(pos))
		for len(results) < len(sum.results) {
			results = append(results, 0)
		}
		for j, r := range sum.results {
			results[j] |= r
		}
	}
	if v == nil || len(results) == 0 {
		return
	}
	if len(results) == 1 {
		a.set(v, results[0])
	} else {
		a.setTuple(v, results)
	}
}

func (a *fnAnalysis) taintedArgs(c *ssa.CallCommon) bool {
	for _, arg := range c.Args {
		if a.get(arg)&(direct|direct<<cellShift) != 0 {
			return true
		}
	}
	return false
}

func isReflectRecv(t types.Type) bool {
	n, ok := types.Unalias(t).(*types.Named)
	return ok && n.Obj().Pkg() != nil && isReflectPkg(n.Obj().Pkg().Path())
}

func (a *fnAnalysis) builtin(b *ssa.Builtin, c *ssa.CallCommon, v *ssa.Call) {
	switch b.Name() {
	case "append":
		var s state
		for _, arg := range c.Args {
			if a.get(arg)&(sElems) != 0 {
				s |= sElems
			}
		}
		if v != nil {
			a.set(v, s)
		}
	case "copy":
		// copy into a slice loaded from the caller's pointee mutates its backing array: not tracked
	}
}

// valueWrites are the reflect.Value methods that write into the value.
var valueWrites = map[string]bool{
	"Set": true, "SetBool": true, "SetBytes": true, "SetCap": true, "SetComplex": true,
	"SetFloat": true, "SetInt": true, "SetIterKey": true, "SetIterValue": true, "SetLen": true,
	"SetMapIndex": true, "SetPointer": true, "SetString": true, "SetUint": true, "SetZero": true,
	"Grow": true, "Clear": true,
}

// valueDerives are the reflect.Value methods whose result is part of the receiver's memory.
var valueDerives = map[string]bool{
	"Elem": true, "Field": true, "FieldByIndex": true, "FieldByName": true, "FieldByNameFunc": true,
	"Index": true, "Slice": true, "Slice3": true, "Addr": true,
}

// reflectCall models package reflect / internal/reflectlite instead of
// analysing it: their bodies write through unsafe pointers.
func (a *fnAnalysis) reflectCall(fn *ssa.Function, c *ssa.CallCommon, v *ssa.Call, pos token.Pos) {
	set := func(s state) {
		if v != nil {
			a.set(v, s)
		}
	}
	arg := func(i int) state {
		if i < len(c.Args) {
			return a.get(c.Args[i])
		}
		return 0
	}
	if fn.Signature.Recv() == nil {
		switch fn.Name() {
		case "ValueOf":
			if arg(0)&sIface != 0 {
				set(sRV)
			}
		case "TypeOf":
			if arg(0)&sIface != 0 {
				set(sRT)
			}
		case "Indirect":
			if arg(0)&(sRV|sRVDeref) != 0 {
				set(sRVDeref)
			}
		case "Copy":
			if arg(0)&sRVDeref != 0 {
				a.write("reflect.Copy at " + a.pos(pos))
			}
		}
		return
	}
	recv := arg(0)
	name := fn.Name()
	switch {
	case valueWrites[name]:
		if recv&sRVDeref != 0 {
			a.write("reflect.Value." + name + " at " + a.pos(pos))
		}
	case name == "Elem": // the dereference of the caller's pointer
		if recv&(sRV|sRVDeref) != 0 {
			set(sRVDeref)
		}
	case valueDerives[name]: // inside memory the pointer reaches; on sRV (no dereference yet) a slice / struct value of the caller is not a pointer write
		if recv&sRVDeref != 0 {
			set(sRVDeref)
		}
	case name == "Kind":
		if recv&(sRV|sRT) != 0 {
			set(sKind)
		}
	case name == "Type":
		if recv&sRV != 0 {
			set(sRT)
		}
	}
}
