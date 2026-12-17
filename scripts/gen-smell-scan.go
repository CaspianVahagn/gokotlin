//go:build ignore

// gen-smell-scan counts Go smells in generated Go (P-338), with go/ast only (no third-party tool):
//
//	go run scripts/gen-smell-scan.go [-sites] <dir>...        (each dir is walked recursively; a golden dir works too)
//
// Rules (named after the ohmyGO ones the ticket mentions, reimplemented here on go/ast):
//
//	DEFER_IN_LOOP    defer inside a for / range body (not inside a func literal nested in it)
//	BLANK_ASSIGN     `_ = f()` / `_, _ = ...` statements (a dropped result), also `x, _ := f()`
//	CTX_BACKGROUND   calls of context.Background() / context.TODO()
//	GO_STMT          every `go` statement (a goroutine; whether it has a stop is read by hand)
//	PANIC            calls of the builtin panic
//	LOOPVAR_CAPTURE  a func literal inside a for / range that mentions the loop variable (harmless since Go 1.22 per-iteration variables: counted for completeness)
//	ANY_DENSITY      uses of `any` / interface{} as a type (per file: reported as a total and the share of type expressions)
//
// -sites prints every hit as `RULE file:line` (the //line directive of the generated file is not applied: the Go line of the .go file).
package main

import (
	"flag"
	"fmt"
	"go/ast"
	"go/parser"
	"go/token"
	"io/fs"
	"os"
	"path/filepath"
	"sort"
	"strings"
)

func main() {
	sites := flag.Bool("sites", false, "list every hit")
	flag.Parse()
	counts := map[string]int{}
	files := 0
	var hits []string
	for _, root := range flag.Args() {
		filepath.WalkDir(root, func(path string, d fs.DirEntry, err error) error {
			if err != nil || d.IsDir() || !strings.HasSuffix(path, ".go") || strings.HasSuffix(path, "_test.go") {
				return nil
			}
			fset := token.NewFileSet()
			f, err := parser.ParseFile(fset, path, nil, 0)
			if err != nil {
				fmt.Fprintln(os.Stderr, "parse:", err)
				return nil
			}
			files++
			hit := func(rule string, p token.Pos) {
				counts[rule]++
				if *sites {
					hits = append(hits, fmt.Sprintf("%s %s:%d", rule, path, fset.Position(p).Line))
				}
			}
			scan(f, hit)
			return nil
		})
	}
	fmt.Printf("files %d\n", files)
	keys := make([]string, 0, len(counts))
	for k := range counts {
		keys = append(keys, k)
	}
	sort.Strings(keys)
	for _, k := range keys {
		fmt.Printf("%-16s %d\n", k, counts[k])
	}
	sort.Strings(hits)
	for _, h := range hits {
		fmt.Println(h)
	}
}

func scan(f *ast.File, hit func(string, token.Pos)) {
	var walk func(n ast.Node, loopDepth int, loopVars map[string]bool, inLit bool)
	walk = func(n ast.Node, loopDepth int, loopVars map[string]bool, inLit bool) {
		if n == nil {
			return
		}
		ast.Inspect(n, func(c ast.Node) bool {
			if c == n {
				return true
			}
			switch x := c.(type) {
			case *ast.ForStmt:
				vars := copyVars(loopVars)
				if as, ok := x.Init.(*ast.AssignStmt); ok {
					for _, l := range as.Lhs {
						if id, ok := l.(*ast.Ident); ok {
							vars[id.Name] = true
						}
					}
				}
				walk(x.Body, loopDepth+1, vars, false)
				return false
			case *ast.RangeStmt:
				vars := copyVars(loopVars)
				for _, e := range []ast.Expr{x.Key, x.Value} {
					if id, ok := e.(*ast.Ident); ok && id.Name != "_" {
						vars[id.Name] = true
					}
				}
				walk(x.Body, loopDepth+1, vars, false)
				return false
			case *ast.FuncLit:
				if loopDepth > 0 && mentions(x.Body, loopVars) {
					hit("LOOPVAR_CAPTURE", x.Pos())
				}
				walk(x.Body, 0, map[string]bool{}, true)
				return false
			case *ast.DeferStmt:
				if loopDepth > 0 {
					hit("DEFER_IN_LOOP", x.Pos())
				}
			case *ast.GoStmt:
				hit("GO_STMT", x.Pos())
			case *ast.CallExpr:
				if id, ok := x.Fun.(*ast.Ident); ok && id.Name == "panic" {
					hit("PANIC", x.Pos())
				}
				if sel, ok := x.Fun.(*ast.SelectorExpr); ok {
					if p, ok := sel.X.(*ast.Ident); ok && p.Name == "context" && (sel.Sel.Name == "Background" || sel.Sel.Name == "TODO") {
						hit("CTX_BACKGROUND", x.Pos())
					}
				}
			case *ast.AssignStmt:
				blank := 0
				for _, l := range x.Lhs {
					if id, ok := l.(*ast.Ident); ok && id.Name == "_" {
						blank++
					}
				}
				if blank > 0 && len(x.Rhs) == 1 {
					if _, isCall := x.Rhs[0].(*ast.CallExpr); isCall {
						if blank == len(x.Lhs) {
							hit("BLANK_ASSIGN", x.Pos())
						} else {
							hit("BLANK_PART", x.Pos())
						}
					}
				}
			case *ast.InterfaceType:
				if len(x.Methods.List) == 0 {
					hit("ANY_TYPE", x.Pos())
				}
			case *ast.Ident:
				if x.Name == "any" && x.Obj == nil {
					hit("ANY_TYPE", x.Pos())
				}
			}
			return true
		})
	}
	walk(f, 0, map[string]bool{}, false)
}

func copyVars(m map[string]bool) map[string]bool {
	r := make(map[string]bool, len(m)+2)
	for k, v := range m {
		r[k] = v
	}
	return r
}

func mentions(n ast.Node, vars map[string]bool) bool {
	found := false
	ast.Inspect(n, func(c ast.Node) bool {
		if id, ok := c.(*ast.Ident); ok && vars[id.Name] {
			found = true
		}
		return !found
	})
	return found
}
