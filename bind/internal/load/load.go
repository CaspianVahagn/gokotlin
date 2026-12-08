// Package load wraps go/packages for gokt-bind.
package load

import (
	"fmt"
	"sort"

	"golang.org/x/tools/go/packages"
)

// Mode is the go/packages load mode: full type information for the requested
// packages and their dependencies, syntax for doc comments.
const Mode = packages.NeedName | packages.NeedFiles | packages.NeedImports |
	packages.NeedDeps | packages.NeedTypes | packages.NeedSyntax |
	packages.NeedTypesInfo | packages.NeedModule

// Packages loads patterns relative to dir. env is the full process
// environment (nil: inherit). The result is sorted by import path. Any
// package error (including those of dependencies) is returned as a single
// error listing every message, one per line.
func Packages(dir string, env []string, patterns ...string) ([]*packages.Package, error) {
	return PackagesTags(dir, env, "", patterns...)
}

// PackagesTags is Packages with the Go build tags (comma separated, as for
// go build -tags; "" for none) that select the files of every package, so a
// package whose API differs per tag is bound for that tag set (P-128).
func PackagesTags(dir string, env []string, tags string, patterns ...string) ([]*packages.Package, error) {
	cfg := &packages.Config{Mode: Mode, Dir: dir, Env: env}
	if tags != "" {
		cfg.BuildFlags = []string{"-tags=" + tags}
	}
	pkgs, err := packages.Load(cfg, patterns...)
	if err != nil {
		return nil, err
	}
	var msgs []string
	packages.Visit(pkgs, nil, func(p *packages.Package) {
		for _, e := range p.Errors {
			msgs = append(msgs, e.Error())
		}
	})
	if len(msgs) > 0 {
		sort.Strings(msgs)
		out := ""
		for i, m := range msgs {
			if i > 0 && m == msgs[i-1] {
				continue
			}
			out += m + "\n"
		}
		return nil, fmt.Errorf("%s", out[:len(out)-1])
	}
	sort.Slice(pkgs, func(i, j int) bool { return pkgs[i].PkgPath < pkgs[j].PkgPath })
	return pkgs, nil
}
