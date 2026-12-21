// Package app implements the gokt-bind command line.
package app

import (
	"bytes"
	"encoding/json"
	"flag"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"strings"

	"github.com/CaspianVahagn/gokotlin/bind/internal/check"
	"github.com/CaspianVahagn/gokotlin/bind/internal/load"
	"github.com/CaspianVahagn/gokotlin/bind/internal/walk"
)

// Exit codes.
const (
	ExitOK    = 0
	ExitError = 1 // packages could not be loaded or output not written
	ExitUsage = 2
	// ExitInvalid (-check): a generated package does not type-check; the diagnostics are on stderr, one per line (P-426).
	ExitInvalid = 3
	// ExitUnchecked (-check): the packages could not be loaded (a missing module, a bad import path): nothing was type-checked, the go command reports it itself.
	ExitUnchecked = 4
)

// FileName is the output file name for an import path: "/" becomes "_",
// e.g. "net/http" -> "net_http.json".
func FileName(importPath string) string {
	return strings.ReplaceAll(importPath, "/", "_") + ".json"
}

// Run executes gokt-bind: gokt-bind [-dir <module>] [-tags a,b] -out <dir> <pkg>...
// env is the full environment for the go command.
func Run(args, env []string, stderr io.Writer) int {
	fs := flag.NewFlagSet("gokt-bind", flag.ContinueOnError)
	fs.SetOutput(stderr)
	dir := fs.String("dir", ".", "module directory packages are resolved in")
	tags := fs.String("tags", "", "comma separated Go build tags (go build -tags) that select the files of the packages")
	out := fs.String("out", "", "output directory for <pkg>.json files")
	checkMode := fs.Bool("check", false, "type-check the packages (generated Go) instead of binding them (P-426); needs no -out")
	limit := fs.Int("limit", 10, "-check: report at most this many problems")
	withTests := fs.Bool("test", false, "-check: include the _test.go files")
	if err := fs.Parse(args); err != nil {
		return ExitUsage
	}
	if *checkMode {
		return runCheck(*dir, env, *tags, *withTests, *limit, fs.Args(), stderr)
	}
	if *out == "" || fs.NArg() == 0 {
		fmt.Fprintln(stderr, "usage: gokt-bind [-dir <module>] [-tags a,b] -out <dir> <pkg>...")
		return ExitUsage
	}
	pkgs, err := load.PackagesTags(*dir, env, *tags, fs.Args()...)
	if err != nil {
		fmt.Fprintln(stderr, err)
		return ExitError
	}
	if err := os.MkdirAll(*out, 0o755); err != nil {
		fmt.Fprintln(stderr, err)
		return ExitError
	}
	for _, p := range pkgs {
		data, err := Marshal(walk.Package(p))
		if err == nil {
			err = os.WriteFile(filepath.Join(*out, FileName(p.PkgPath)), data, 0o644)
		}
		if err != nil {
			fmt.Fprintln(stderr, err)
			return ExitError
		}
	}
	return ExitOK
}

// Marshal renders v as 2-space indented JSON with a trailing newline and
// without HTML escaping.
func Marshal(v any) ([]byte, error) {
	var buf bytes.Buffer
	enc := json.NewEncoder(&buf)
	enc.SetEscapeHTML(false)
	enc.SetIndent("", "  ")
	if err := enc.Encode(v); err != nil {
		return nil, err
	}
	return buf.Bytes(), nil
}

// runCheck is `gokt-bind -check [-dir <module>] [-tags a,b] [-test] [-limit n] <pkg>...` (P-426): the generated Go must type-check.
func runCheck(dir string, env []string, tags string, tests bool, limit int, patterns []string, stderr io.Writer) int {
	if len(patterns) == 0 {
		fmt.Fprintln(stderr, "usage: gokt-bind -check [-dir <module>] [-tags a,b] [-test] [-limit n] <pkg>...")
		return ExitUsage
	}
	abs, err := filepath.Abs(dir)
	if err != nil {
		abs = dir
	}
	problems, err := check.Run(abs, env, tags, tests, patterns...)
	if err != nil {
		fmt.Fprintln(stderr, err)
		return ExitError
	}
	var shown []string
	var found, loads int
	for _, p := range problems {
		if p.Load {
			loads++
			continue
		}
		found++
		if limit <= 0 || len(shown) < limit {
			shown = append(shown, p.String(abs))
		}
	}
	if found > 0 {
		for _, l := range shown {
			fmt.Fprintln(stderr, l)
		}
		if found > len(shown) {
			fmt.Fprintf(stderr, "... and %d more\n", found-len(shown))
		}
		return ExitInvalid
	}
	if loads > 0 {
		for _, p := range problems {
			fmt.Fprintln(stderr, p.String(abs))
		}
		return ExitUnchecked
	}
	return ExitOK
}
