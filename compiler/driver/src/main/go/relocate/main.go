// Command gokt-relocate copies the Go files of a gokotlin library compiled alone into a program's gen/ (P-198e, ADR-0045 B').
//
// A library compiled in library mode (P-198d) does not know the program that will use it: its Go imports its own packages below a placeholder import
// prefix (gokt-library.invalid/a/b) and its relative //line paths start with a placeholder base (//line @gokt-library/src/main/kotlin/a/b/F.kt:3:1).
// The compiler keeps those files in its library cache and asks this tool to copy them into a program: the import paths become <program module>/gen/a/b
// (the layout of gen/, ADR-0045 #4) and the //line paths name the source as the program's own compile would (relative to the Go file's directory when
// the source lies below the program's root, else absolute). The rewrite works on Go's syntax tree (go/parser): the import declaration is written again
// from its specs, std-like paths first as the gokotlin printer groups them (a module path without a dot is std-like), and only //line comments that
// the parser found are changed; then go/format prints the file as gofmt does. A placeholder left anywhere else in a string literal or a comment is an
// error, never a silently wrong file.
//
// The job comes on stdin, one tab-separated record per line:
//
//	from	<placeholder import prefix>
//	linebase	<placeholder //line base>
//	prefix	<new import prefix>
//	programroot	<absolute directory of the program>
//	file	<source .go>	<target .go>	<absolute library root>
//
// A target whose bytes do not change is not written (it keeps its time: gen/ is a source root of the IDE). Exit 0, or 1 with one line on stderr.
package main

import (
	"bufio"
	"bytes"
	"errors"
	"fmt"
	"go/ast"
	"go/format"
	"go/parser"
	"go/token"
	"io"
	"os"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
)

func main() {
	j, err := readJob(os.Stdin)
	if err == nil {
		err = j.run()
	}
	if err != nil {
		fmt.Fprintln(os.Stderr, "gokt-relocate:", err)
		os.Exit(1)
	}
}

type job struct {
	from, lineBase, prefix, programRoot string
	files                               []file
}

type file struct {
	src, dst, libRoot string
}

func readJob(r io.Reader) (*job, error) {
	j := &job{}
	sc := bufio.NewScanner(r)
	sc.Buffer(make([]byte, 0, 64*1024), 1024*1024)
	for sc.Scan() {
		line := sc.Text()
		if line == "" {
			continue
		}
		f := strings.Split(line, "\t")
		switch {
		case f[0] == "from" && len(f) == 2:
			j.from = f[1]
		case f[0] == "linebase" && len(f) == 2:
			j.lineBase = f[1]
		case f[0] == "prefix" && len(f) == 2:
			j.prefix = f[1]
		case f[0] == "programroot" && len(f) == 2:
			j.programRoot = f[1]
		case f[0] == "file" && len(f) == 4:
			j.files = append(j.files, file{f[1], f[2], f[3]})
		default:
			return nil, fmt.Errorf("unknown job line %q", line)
		}
	}
	if err := sc.Err(); err != nil {
		return nil, err
	}
	if j.from == "" || j.lineBase == "" || j.prefix == "" || j.programRoot == "" {
		return nil, errors.New("the job needs from, linebase, prefix and programroot")
	}
	return j, nil
}

func (j *job) run() error {
	for _, f := range j.files {
		src, err := os.ReadFile(f.src)
		if err != nil {
			return err
		}
		out, err := j.relocate(src, f)
		if err != nil {
			return fmt.Errorf("%s: %v", f.src, err)
		}
		if err := writeIfChanged(f.dst, out); err != nil {
			return err
		}
	}
	return nil
}

type edit struct {
	start, end int
	text       string
}

// relocate returns the text of f for the program of j.
func (j *job) relocate(src []byte, f file) ([]byte, error) {
	fset := token.NewFileSet()
	af, err := parser.ParseFile(fset, f.src, src, parser.ParseComments)
	if err != nil {
		return nil, err
	}
	off := func(p token.Pos) int { return fset.Position(p).Offset }
	var edits []edit
	imports := map[*ast.BasicLit]bool{}
	var decl *ast.GenDecl
	for _, d := range af.Decls {
		if g, ok := d.(*ast.GenDecl); ok && g.Tok == token.IMPORT {
			if decl != nil {
				return nil, errors.New("more than one import declaration (the gokotlin printer writes one)")
			}
			decl = g
		}
	}
	if decl != nil {
		var specs []spec
		changed := false
		for _, s := range decl.Specs {
			is := s.(*ast.ImportSpec)
			imports[is.Path] = true
			if is.Doc != nil || is.Comment != nil {
				return nil, errors.New("an import with a comment (the gokotlin printer writes none)")
			}
			path, err := strconv.Unquote(is.Path.Value)
			if err != nil {
				return nil, err
			}
			if p, ok := j.importPath(path); ok {
				path, changed = p, true
			}
			name := ""
			if is.Name != nil {
				name = is.Name.Name
			}
			specs = append(specs, spec{name, path})
		}
		if changed {
			edits = append(edits, edit{off(decl.Pos()), off(decl.End()), importDecl(specs)})
		}
	}
	dstDir := filepath.Dir(f.dst)
	for _, cg := range af.Comments {
		for _, c := range cg.List {
			text, ok, err := j.lineDirective(c.Text, f.libRoot, dstDir)
			if err != nil {
				return nil, err
			}
			if ok {
				edits = append(edits, edit{off(c.Pos()), off(c.End()), text})
			} else if strings.Contains(c.Text, j.lineBase) || strings.Contains(c.Text, j.from) {
				return nil, fmt.Errorf("%s: a placeholder in a comment that is no //line directive: %s", fset.Position(c.Pos()), c.Text)
			}
		}
	}
	var leftover error
	ast.Inspect(af, func(n ast.Node) bool {
		if lit, ok := n.(*ast.BasicLit); ok && leftover == nil && lit.Kind == token.STRING && !imports[lit] && (strings.Contains(lit.Value, j.from) || strings.Contains(lit.Value, j.lineBase)) {
			leftover = fmt.Errorf("%s: a placeholder in a string literal: %s", fset.Position(lit.Pos()), lit.Value)
		}
		return true
	})
	if leftover != nil {
		return nil, leftover
	}
	sort.Slice(edits, func(a, b int) bool { return edits[a].start > edits[b].start })
	out := append([]byte(nil), src...)
	for _, e := range edits {
		out = append(out[:e.start:e.start], append([]byte(e.text), out[e.end:]...)...)
	}
	return format.Source(out)
}

// importPath maps a placeholder import path to the program's; ok is false for any other path.
func (j *job) importPath(path string) (string, bool) {
	if path == j.from {
		return j.prefix, true
	}
	if strings.HasPrefix(path, j.from+"/") {
		return j.prefix + path[len(j.from):], true
	}
	return path, false
}

type spec struct{ name, path string }

// isStd is the gokotlin printer's grouping (goast Imports.isStd): a path whose first element has no dot.
func isStd(path string) bool {
	first, _, _ := strings.Cut(path, "/")
	return !strings.Contains(first, ".")
}

// importDecl writes the declaration of specs as the gokotlin printer does (goast Printer.imports): one spec on one line, else a block with the std-like
// paths first and the others after a blank line, each group sorted by path and name.
func importDecl(specs []spec) string {
	seen := map[spec]bool{}
	var std, other []spec
	for _, s := range specs {
		if seen[s] {
			continue
		}
		seen[s] = true
		if isStd(s.path) {
			std = append(std, s)
		} else {
			other = append(other, s)
		}
	}
	less := func(g []spec) func(a, b int) bool {
		return func(a, b int) bool {
			if g[a].path != g[b].path {
				return g[a].path < g[b].path
			}
			return g[a].name < g[b].name
		}
	}
	sort.Slice(std, less(std))
	sort.Slice(other, less(other))
	text := func(s spec) string {
		if s.name != "" {
			return s.name + " " + strconv.Quote(s.path)
		}
		return strconv.Quote(s.path)
	}
	if len(std)+len(other) == 1 {
		return "import " + text(append(std, other...)[0])
	}
	var b strings.Builder
	b.WriteString("import (\n")
	for _, s := range std {
		b.WriteString("\t" + text(s) + "\n")
	}
	if len(std) > 0 && len(other) > 0 {
		b.WriteString("\n")
	}
	for _, s := range other {
		b.WriteString("\t" + text(s) + "\n")
	}
	b.WriteString(")")
	return b.String()
}

// lineDirective rewrites a //line or /*line*/ comment whose file name starts with the placeholder base; ok is false for any other comment.
func (j *job) lineDirective(c, libRoot, dstDir string) (string, bool, error) {
	var open, close string
	switch {
	case strings.HasPrefix(c, "//line "):
		open = "//line "
	case strings.HasPrefix(c, "/*line ") && strings.HasSuffix(c, "*/"):
		open, close = "/*line ", "*/"
	default:
		return "", false, nil
	}
	body := c[len(open) : len(c)-len(close)]
	if !strings.HasPrefix(body, j.lineBase+"/") {
		return "", false, nil
	}
	// the file name ends before :line or :line:col (go doc cmd/compile)
	name, suffix := body, ""
	for i := 0; i < 2; i++ {
		k := strings.LastIndexByte(name, ':')
		if k < 0 || !digits(name[k+1:]) {
			break
		}
		name, suffix = name[:k], name[k:]+suffix
	}
	if suffix == "" {
		return "", false, fmt.Errorf("a //line directive without a line: %s", c)
	}
	rel := strings.TrimPrefix(name, j.lineBase+"/")
	return open + j.sourcePath(filepath.Join(libRoot, filepath.FromSlash(rel)), dstDir) + suffix + close, true, nil
}

// sourcePath is the //line name of the source abs in a Go file of dir: relative to dir when abs lies below the program's root, else absolute (the rule of
// the compiler's own //line paths, LinePaths.RELATIVE).
func (j *job) sourcePath(abs, dir string) string {
	if r, err := filepath.Rel(j.programRoot, abs); err == nil && r != ".." && !strings.HasPrefix(r, ".."+string(filepath.Separator)) && !filepath.IsAbs(r) {
		if rel, err := filepath.Rel(dir, abs); err == nil {
			return filepath.ToSlash(rel)
		}
	}
	return filepath.ToSlash(abs)
}

func digits(s string) bool {
	if s == "" {
		return false
	}
	for _, c := range s {
		if c < '0' || c > '9' {
			return false
		}
	}
	return true
}

func writeIfChanged(path string, data []byte) error {
	if fi, err := os.Lstat(path); err == nil {
		if fi.Mode().IsRegular() {
			if old, err := os.ReadFile(path); err == nil && bytes.Equal(old, data) {
				return nil
			}
		}
		if err := os.RemoveAll(path); err != nil {
			return err
		}
	}
	if err := os.MkdirAll(filepath.Dir(path), 0o755); err != nil {
		return err
	}
	return os.WriteFile(path, data, 0o644)
}
