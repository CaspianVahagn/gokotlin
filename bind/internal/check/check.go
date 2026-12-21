// Package check type-checks generated Go (P-426): the packages below gen/ must type-check, else the compiler emitted invalid Go
// and `gokt build` reports an internal error instead of exiting 0.
//
// The packages named by the patterns are checked from source with go/types; their dependencies are read from the export data
// that go/packages asks the go command for (the build cache, so a warm run compiles nothing). Every error is reported with the
// position in the generated file and, when a //line directive covers it, the Kotlin origin.
package check

import (
	"bytes"
	"fmt"
	"go/ast"
	"go/parser"
	"go/token"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
	"sync"

	"golang.org/x/tools/go/packages"
)

// Mode is the go/packages load mode: the named packages from source with type information, their imports from export data (no NeedDeps).
const Mode = packages.NeedName | packages.NeedFiles | packages.NeedImports | packages.NeedTypes | packages.NeedSyntax | packages.NeedTypesInfo

// Problem is one diagnostic of a generated file.
type Problem struct {
	Pkg    string // import path
	File   string // generated file as the Go command named it
	Line   int
	Col    int
	Msg    string
	Origin string // Kotlin "path:line" of the //line directive that covers the position; "" when none
	Load   bool   // a list error (module, import, build constraint), or any error of a package with an import of a required module that could not be
	// loaded (its errors may follow from the missing types): not a statement of the generated Go, the go command reports it itself (P-426)
}

// String is the one-line form: gen/x.go:3:5: message (Kotlin: src/x.kt:12).
func (p Problem) String(base string) string {
	file := p.File
	if base != "" {
		if rel, err := filepath.Rel(base, file); err == nil && !strings.HasPrefix(rel, "..") {
			file = filepath.ToSlash(rel)
		}
	}
	s := file
	if p.Line > 0 {
		s += ":" + strconv.Itoa(p.Line)
		if p.Col > 0 {
			s += ":" + strconv.Itoa(p.Col)
		}
	}
	s += ": " + p.Msg
	if p.Origin != "" {
		origin := p.Origin
		if base != "" {
			if i := strings.LastIndex(origin, ":"); i > 0 {
				if rel, err := filepath.Rel(base, origin[:i]); err == nil && !strings.HasPrefix(rel, "..") {
					origin = filepath.ToSlash(rel) + origin[i:]
				}
			}
		}
		s += " (Kotlin: " + origin + ")"
	}
	return s
}

// Run loads patterns relative to dir (env: the process environment, nil to inherit; tags: Go build tags; tests: include _test.go
// files) and returns the problems sorted by file and position, without duplicates.
func Run(dir string, env []string, tags string, tests bool, patterns ...string) ([]Problem, error) {
	var mu directives
	cfg := &packages.Config{
		Mode: Mode, Dir: dir, Env: env, Tests: tests,
		ParseFile: func(fset *token.FileSet, filename string, src []byte) (*ast.File, error) {
			// the //line directives are read here and switched off, so that every position is one in the generated file
			return parser.ParseFile(fset, filename, mu.strip(filename, src), parser.AllErrors|parser.SkipObjectResolution)
		},
	}
	if tags != "" {
		cfg.BuildFlags = []string{"-tags=" + tags}
	}
	pkgs, err := packages.Load(cfg, patterns...)
	if err != nil {
		return nil, err
	}
	seen := map[string]bool{}
	var out []Problem
	for _, p := range pkgs {
		typed := false // go/types found something: the go command's compiler output (a list error that starts with "# pkg") repeats it
		for _, e := range p.Errors {
			typed = typed || e.Kind != packages.ListError
		}
		unloaded := unloadedImport(p)
		for _, e := range p.Errors {
			// a list error that is the compiler's own output: go/types accepted what gc rejects, which is as much a bug of the generated Go
			compiler := e.Kind == packages.ListError && strings.HasPrefix(e.Msg, "# ")
			if compiler && typed {
				continue
			}
			pr := Problem{Pkg: p.PkgPath, Msg: e.Msg, Load: unloaded || e.Kind == packages.ListError && !compiler}
			pr.File, pr.Line, pr.Col = splitPos(e.Pos)
			if pr.File != "" {
				pr.Origin = mu.origin(pr.File, pr.Line)
			}
			key := fmt.Sprintf("%s:%d:%d:%s", pr.File, pr.Line, pr.Col, pr.Msg)
			if !seen[key] {
				seen[key] = true
				out = append(out, pr)
			}
		}
	}
	sort.SliceStable(out, func(i, j int) bool {
		a, b := out[i], out[j]
		if a.File != b.File {
			return a.File < b.File
		}
		if a.Line != b.Line {
			return a.Line < b.Line
		}
		return a.Col < b.Col
	})
	return out, nil
}

// unloadedImport reports whether an import of p belongs to a module that go.mod requires but that could not be loaded (not downloaded, an offline
// build with GOPROXY=off): its types are missing, so nothing go/types says about p can be trusted. An import that no required module provides
// ("cannot find module providing package") is not such a case: go.mod was completed before the check, so that import is the generated Go's fault.
func unloadedImport(p *packages.Package) bool {
	for _, ip := range p.Imports {
		if len(ip.Errors) == 0 {
			continue
		}
		provided := true
		for _, e := range ip.Errors {
			if strings.Contains(e.Msg, "cannot find module providing package") {
				provided = false
			}
		}
		if provided {
			return true
		}
	}
	return false
}

// splitPos splits "file:line:col" (the file may hold a colon, "-" and "" mean none).
func splitPos(pos string) (file string, line, col int) {
	if pos == "" || pos == "-" {
		return "", 0, 0
	}
	parts := strings.Split(pos, ":")
	n := len(parts)
	if n >= 3 {
		l, e1 := strconv.Atoi(parts[n-2])
		c, e2 := strconv.Atoi(parts[n-1])
		if e1 == nil && e2 == nil {
			return strings.Join(parts[:n-2], ":"), l, c
		}
	}
	if n >= 2 {
		if l, err := strconv.Atoi(parts[n-1]); err == nil {
			return strings.Join(parts[:n-1], ":"), l, 0
		}
	}
	return pos, 0, 0
}

type directive struct {
	genLine int    // line of the directive in the generated file
	origin  string // Kotlin path:line (the column dropped), the path resolved against the generated file's directory
}

// directives records the //line directives of the files that were parsed.
type directives struct {
	mu    sync.Mutex
	files map[string][]directive
}

var lineMarker = []byte("//line ")

// strip returns src with every column-1 "//line " directive turned into a plain comment of the same length and records it.
func (d *directives) strip(filename string, src []byte) []byte {
	if !bytes.Contains(src, lineMarker) {
		return src
	}
	out := append([]byte(nil), src...)
	line := 1
	var list []directive
	for i := 0; i < len(out); {
		end := bytes.IndexByte(out[i:], '\n')
		if end < 0 {
			end = len(out) - i
		}
		if bytes.HasPrefix(out[i:i+end], lineMarker) {
			operand := strings.TrimSpace(string(out[i+len(lineMarker) : i+end]))
			if o := originOf(filepath.Dir(filename), operand); o != "" {
				list = append(list, directive{line, o})
			}
			copy(out[i:], "//lin_ ")
		}
		i += end + 1
		line++
	}
	d.mu.Lock()
	defer d.mu.Unlock()
	if d.files == nil {
		d.files = map[string][]directive{}
	}
	d.files[filename] = list
	return out
}

// originOf turns "path:line[:col]" into "path:line" with path relative to the working directory when it lies below.
func originOf(dir, operand string) string {
	file, line, _ := splitPos(operand)
	if file == "" || line == 0 {
		return ""
	}
	if !filepath.IsAbs(file) {
		file = filepath.Join(dir, file)
	}
	return file + ":" + strconv.Itoa(line)
}

// origin is the Kotlin position of generated line [line] of [file]: the Kotlin origin of the last directive above it (a statement's directive: its line, not the distance from it).
func (d *directives) origin(file string, line int) string {
	d.mu.Lock()
	defer d.mu.Unlock()
	var best *directive
	for i := range d.files[file] {
		if d.files[file][i].genLine < line {
			best = &d.files[file][i]
		}
	}
	if best == nil {
		return ""
	}
	return best.origin
}
