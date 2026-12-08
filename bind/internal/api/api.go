// Package api writes and checks api.txt, the exported Go surface of a gokotlin
// library (ADR-0030 section 5, decision #13). It reads Go only: the generated
// packages below a directory, with go/types, so it also runs on a distributed
// module that has no Kotlin sources.
//
// The line format is itself an API (docs/dialect.md, "Export to Go: stability"):
//
//	<package>: const Max int
//	<package>: var Default *Config
//	<package>: func ParseUser(string, bool) (*User, error)
//	<package>: func Map[T any, R any](*List[T], func(T) R) *List[R]
//	<package>: type User struct
//	<package>: field User.Name string
//	<package>: method (*User) Greet(string) string
//	<package>: type Shape interface
//	<package>: type Shape closed interface
//	<package>: imethod Shape.Area() float64
//	<package>: type Color int
//	<package>: type Alias = other.T
//
// <package> is the directory of the package relative to the directory that was
// dumped ("." for the directory itself), so the same library has the same
// lines below gen/ and in the exported tree. A trailing "// internal" or
// "// protected" marks what Go can name only because of its package boundary.
package api

import (
	"fmt"
	"go/types"
	"os"
	"path/filepath"
	"sort"
	"strings"

	"github.com/CaspianVahagn/gokotlin/bind/internal/load"
	"golang.org/x/tools/go/packages"
)

// Version is the version of the line format; it is the first header line.
const Version = "gokt api v1"

// RtPath is the Go module of the runtime support.
const RtPath = "github.com/CaspianVahagn/gokotlin/rt"

// MarksFile is the sidecar that the compiler writes next to the generated
// packages (and gokt export copies into the tree): which declarations are
// "internal" or "protected" (P-37, P-41).
const MarksFile = ".gokt-marks"

// Surface is the dump of one directory.
type Surface struct {
	// Header holds the comment lines (each starts with "# ").
	Header []string
	// Lines are the API lines, sorted.
	Lines []string
}

// Text is the content of api.txt.
func (s *Surface) Text() string {
	var b strings.Builder
	for _, h := range s.Header {
		b.WriteString(h)
		b.WriteByte('\n')
	}
	for _, l := range s.Lines {
		b.WriteString(l)
		b.WriteByte('\n')
	}
	return b.String()
}

// Marks maps "<package>\x00<name>" to "internal" or "protected"; name is "Name" or "Owner.Name".
type Marks map[string]string

func markKey(pkg, name string) string { return pkg + "\x00" + name }

// ParseMarks reads the lines "<mark> <package> <name>"; comments and blank lines are skipped.
func ParseMarks(text string) (Marks, error) {
	m := Marks{}
	for i, line := range strings.Split(text, "\n") {
		line = strings.TrimSpace(line)
		if line == "" || strings.HasPrefix(line, "#") {
			continue
		}
		f := strings.Fields(line)
		if len(f) != 3 || (f[0] != "internal" && f[0] != "protected") {
			return nil, fmt.Errorf("marks line %d: want '<internal|protected> <package> <name>', got %q", i+1, line)
		}
		m[markKey(f[1], f[2])] = f[0]
	}
	return m, nil
}

// ReadMarks reads the marks file at path; a missing file is no marks.
func ReadMarks(path string) (Marks, error) {
	data, err := os.ReadFile(path)
	if os.IsNotExist(err) {
		return Marks{}, nil
	}
	if err != nil {
		return nil, err
	}
	return ParseMarks(string(data))
}

type entry struct {
	pkg, top string
	rank     int // 0 declaration, 1 field, 2 interface method, 3 method
	member   string
	line     string
}

// Dump loads the packages below dir and describes what a consumer can name.
// env is the environment of the go command (nil: inherit). Packages named main
// have no importable API and are skipped.
func Dump(dir string, env []string, marks Marks) (*Surface, error) {
	abs, err := filepath.Abs(dir)
	if err != nil {
		return nil, err
	}
	pkgs, err := load.Packages(abs, env, "./...")
	if err != nil {
		return nil, err
	}
	// qualifiers: the package name, or the import path when two packages in the surface share a name
	for _, full := range []bool{false, true} {
		s, clash := dump(abs, pkgs, marks, full)
		if !clash {
			return s, nil
		}
	}
	panic("unreachable")
}

func dump(root string, pkgs []*packages.Package, marks Marks, fullPaths bool) (*Surface, bool) {
	var entries []entry
	used := map[string]string{} // qualifier -> import path
	own := map[string]bool{}    // import paths of the dumped packages: they differ between gen/ and an exported tree, so the header does not list them
	for _, p := range pkgs {
		own[p.PkgPath] = true
	}
	clash := false
	for _, p := range pkgs {
		if p.Name == "main" || p.Types == nil {
			continue
		}
		rel := relDir(root, p)
		qf := func(o *types.Package) string {
			if o == p.Types {
				return ""
			}
			q := o.Name()
			if fullPaths {
				q = o.Path()
			}
			if prev, ok := used[q]; ok && prev != o.Path() {
				clash = true
			}
			used[q] = o.Path()
			return q
		}
		entries = append(entries, describe(rel, p.Types, qf, marks)...)
	}
	sort.SliceStable(entries, func(i, j int) bool {
		a, b := entries[i], entries[j]
		if a.pkg != b.pkg {
			return a.pkg < b.pkg
		}
		if a.top != b.top {
			return a.top < b.top
		}
		if a.rank != b.rank {
			return a.rank < b.rank
		}
		if a.member != b.member {
			return a.member < b.member
		}
		return a.line < b.line
	})
	s := &Surface{Header: []string{"# " + Version, "# written by gokt api-dump; checked by gokt api-check; do not edit by hand"}}
	s.Header = append(s.Header, rtHeader(root))
	var imports []string
	for q, path := range used {
		if own[path] {
			continue
		}
		imports = append(imports, fmt.Sprintf("# uses %s = %s", q, path))
	}
	sort.Strings(imports)
	s.Header = append(s.Header, imports...)
	for _, e := range entries {
		s.Lines = append(s.Lines, e.line)
	}
	return s, clash
}

// relDir is the directory of p relative to root, with forward slashes.
func relDir(root string, p *packages.Package) string {
	var d string
	switch {
	case len(p.GoFiles) > 0:
		d = filepath.Dir(p.GoFiles[0])
	case len(p.CompiledGoFiles) > 0:
		d = filepath.Dir(p.CompiledGoFiles[0])
	default:
		return p.PkgPath
	}
	r, err := filepath.Rel(root, d)
	if err != nil {
		return p.PkgPath
	}
	return filepath.ToSlash(r)
}

func describe(pkg string, tp *types.Package, qf types.Qualifier, marks Marks) []entry {
	var out []entry
	add := func(top string, rank int, member, name, text string) {
		line := pkg + ": " + text
		if m := lookupMark(marks, pkg, name, top); m != "" {
			line += " // " + m
		}
		out = append(out, entry{pkg: pkg, top: top, rank: rank, member: member, line: line})
	}
	scope := tp.Scope()
	for _, name := range scope.Names() { // sorted
		obj := scope.Lookup(name)
		if !obj.Exported() {
			continue
		}
		switch o := obj.(type) {
		case *types.Const:
			add(name, 0, "", name, "const "+name+" "+types.TypeString(o.Type(), qf))
		case *types.Var:
			add(name, 0, "", name, "var "+name+" "+types.TypeString(o.Type(), qf))
		case *types.Func:
			add(name, 0, "", name, "func "+name+signature(o.Type().(*types.Signature), qf))
		case *types.TypeName:
			describeType(name, o, qf, add)
		}
	}
	return out
}

// lookupMark finds the mark of name, or of the type that owns it (the members of an internal type are internal).
func lookupMark(marks Marks, pkg, name, top string) string {
	if m, ok := marks[markKey(pkg, name)]; ok {
		return m
	}
	if name != top {
		return marks[markKey(pkg, top)]
	}
	return ""
}

func describeType(name string, o *types.TypeName, qf types.Qualifier, add func(top string, rank int, member, name, text string)) {
	if o.IsAlias() {
		add(name, 0, "", name, "type "+name+typeParams(aliasParams(o), qf)+" = "+types.TypeString(types.Unalias(o.Type()), qf))
		return
	}
	named, ok := o.Type().(*types.Named)
	if !ok {
		return
	}
	head := "type " + name + typeParams(named.TypeParams(), qf) + " "
	switch u := named.Underlying().(type) {
	case *types.Struct:
		add(name, 0, "", name, head+"struct")
		for i := 0; i < u.NumFields(); i++ {
			f := u.Field(i)
			if f.Exported() {
				add(name, 1, f.Name(), name+"."+f.Name(), "field "+name+"."+f.Name()+" "+types.TypeString(f.Type(), qf))
			}
		}
	case *types.Interface:
		switch {
		case !u.IsMethodSet():
			add(name, 0, "", name, head+"constraint "+types.TypeString(u, qf))
		case hasUnexported(u):
			add(name, 0, "", name, head+"closed interface")
		default:
			add(name, 0, "", name, head+"interface")
		}
		for i := 0; i < u.NumMethods(); i++ {
			m := u.Method(i)
			if m.Exported() {
				add(name, 2, m.Name(), name+"."+m.Name(), "imethod "+name+"."+m.Name()+signature(m.Type().(*types.Signature), qf))
			}
		}
	default:
		add(name, 0, "", name, head+types.TypeString(u, qf))
	}
	for i := 0; i < named.NumMethods(); i++ {
		m := named.Method(i)
		if !m.Exported() {
			continue
		}
		sig := m.Type().(*types.Signature)
		add(name, 3, m.Name(), name+"."+m.Name(), "method ("+types.TypeString(sig.Recv().Type(), qf)+") "+m.Name()+signature(sig, qf))
	}
	// the methods a struct gets from its embedded fields (an open class: `Dog` embeds `AnimalBase`) are part of what a consumer can call (Q411): a base that loses one
	// changes the line of every class that embeds it. They are written like declared methods, sorted among them.
	if st, ok := named.Underlying().(*types.Struct); ok && hasEmbedded(st) {
		ms := types.NewMethodSet(types.NewPointer(named))
		for i := 0; i < ms.Len(); i++ {
			sel := ms.At(i)
			m := sel.Obj().(*types.Func)
			if !m.Exported() || len(sel.Index()) < 2 {
				continue
			}
			add(name, 3, m.Name(), name+"."+m.Name(), "method (*"+name+") "+m.Name()+signature(sel.Type().(*types.Signature), qf))
		}
	}
}

func hasEmbedded(st *types.Struct) bool {
	for i := 0; i < st.NumFields(); i++ {
		if st.Field(i).Embedded() {
			return true
		}
	}
	return false
}

func aliasParams(o *types.TypeName) *types.TypeParamList {
	if a, ok := o.Type().(*types.Alias); ok {
		return a.TypeParams()
	}
	return nil
}

func hasUnexported(u *types.Interface) bool {
	for i := 0; i < u.NumMethods(); i++ {
		if !u.Method(i).Exported() {
			return true
		}
	}
	return false
}

func typeParams(l *types.TypeParamList, qf types.Qualifier) string {
	if l.Len() == 0 {
		return ""
	}
	parts := make([]string, l.Len())
	for i := range parts {
		tp := l.At(i)
		parts[i] = tp.Obj().Name() + " " + types.TypeString(tp.Constraint(), qf)
	}
	return "[" + strings.Join(parts, ", ") + "]"
}

// signature renders type parameters, parameter types and results; parameter names are not part of a Go type
// and are not recorded (ADR-0030 section 3).
func signature(sig *types.Signature, qf types.Qualifier) string {
	var b strings.Builder
	b.WriteString(typeParams(sig.TypeParams(), qf))
	b.WriteByte('(')
	ps := sig.Params()
	for i := 0; i < ps.Len(); i++ {
		if i > 0 {
			b.WriteString(", ")
		}
		t := ps.At(i).Type()
		if sig.Variadic() && i == ps.Len()-1 {
			b.WriteString("..." + types.TypeString(t.(*types.Slice).Elem(), qf))
		} else {
			b.WriteString(types.TypeString(t, qf))
		}
	}
	b.WriteByte(')')
	rs := sig.Results()
	switch rs.Len() {
	case 0:
	case 1:
		b.WriteString(" " + types.TypeString(rs.At(0).Type(), qf))
	default:
		b.WriteString(" (")
		for i := 0; i < rs.Len(); i++ {
			if i > 0 {
				b.WriteString(", ")
			}
			b.WriteString(types.TypeString(rs.At(i).Type(), qf))
		}
		b.WriteByte(')')
	}
	return b.String()
}

// rtHeader is the "# rt <module> <version>" line: the runtime module the library requires (decision #12), from the
// nearest go.mod at or above dir; "none" when there is no requirement.
func rtHeader(dir string) string {
	for d := dir; ; d = filepath.Dir(d) {
		data, err := os.ReadFile(filepath.Join(d, "go.mod"))
		if err == nil {
			if v := requiredVersion(string(data), RtPath); v != "" {
				return "# rt " + RtPath + " " + v
			}
			return "# rt " + RtPath + " none"
		}
		if filepath.Dir(d) == d {
			return "# rt " + RtPath + " none"
		}
	}
}

// requiredVersion is the version that go.mod text requires module at (single-line or block form), or "".
func requiredVersion(gomod, module string) string {
	inBlock := false
	for _, line := range strings.Split(gomod, "\n") {
		if i := strings.Index(line, "//"); i >= 0 {
			line = line[:i]
		}
		f := strings.Fields(line)
		switch {
		case len(f) == 0:
		case inBlock && f[0] == ")":
			inBlock = false
		case inBlock && len(f) >= 2 && f[0] == module:
			return f[1]
		case !inBlock && len(f) == 2 && f[0] == "require" && f[1] == "(":
			inBlock = true
		case !inBlock && len(f) >= 3 && f[0] == "require" && f[1] == module:
			return f[2]
		}
	}
	return ""
}

// Diff compares the API lines of two api.txt texts (comments are ignored): removed are the lines only in old,
// added the lines only in new, each in the order of its file.
func Diff(oldText, newText string) (removed, added []string) {
	oldLines, newLines := body(oldText), body(newText)
	inOld, inNew := set(oldLines), set(newLines)
	for _, l := range oldLines {
		if !inNew[l] {
			removed = append(removed, l)
		}
	}
	for _, l := range newLines {
		if !inOld[l] {
			added = append(added, l)
		}
	}
	return
}

func body(text string) []string {
	var out []string
	for _, l := range strings.Split(text, "\n") {
		if l = strings.TrimRight(l, " \t\r"); l != "" && !strings.HasPrefix(l, "#") {
			out = append(out, l)
		}
	}
	return out
}

func set(l []string) map[string]bool {
	m := make(map[string]bool, len(l))
	for _, s := range l {
		m[s] = true
	}
	return m
}

// Report is the text of a failed (or additive) check: "- line" for a removal, "+ line" for an addition.
func Report(removed, added []string) string {
	var b strings.Builder
	for _, l := range removed {
		b.WriteString("- " + l + "\n")
	}
	for _, l := range added {
		b.WriteString("+ " + l + "\n")
	}
	return b.String()
}
