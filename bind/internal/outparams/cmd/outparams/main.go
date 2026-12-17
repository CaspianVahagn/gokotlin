// Command outparams is the measurement driver of the P-310 spike: it loads
// Go packages as gokt-bind does, runs the binder's walk (the baseline cost of
// a bind cache miss) and the out-parameter analysis, and prints the verdict
// for every candidate parameter with the timings.
//
//	go run ./internal/outparams/cmd/outparams [-dir <module>] [-body-only] [-all] [-out k1,-k2] <pkg>...
package main

import (
	"flag"
	"fmt"
	"io"
	"os"
	"runtime"
	"strings"
	"time"

	"github.com/CaspianVahagn/gokotlin/bind/internal/load"
	"github.com/CaspianVahagn/gokotlin/bind/internal/outparams"
	"github.com/CaspianVahagn/gokotlin/bind/internal/walk"
)

func main() {
	os.Exit(run(os.Args[1:], os.Environ(), os.Stdout, os.Stderr))
}

func run(args, env []string, stdout, stderr io.Writer) int {
	fs := flag.NewFlagSet("outparams", flag.ContinueOnError)
	fs.SetOutput(stderr)
	dir := fs.String("dir", ".", "module directory packages are resolved in")
	tags := fs.String("tags", "", "Go build tags")
	bodyOnly := fs.Bool("body-only", false, "do not use the curated list as evidence inside body analysis")
	all := fs.Bool("all", false, "print every candidate, not only out-parameters and doc hints")
	overrides := fs.String("out", "", "bind.out entries, comma separated (\"-key\" removes)")
	if err := fs.Parse(args); err != nil || fs.NArg() == 0 {
		fmt.Fprintln(stderr, "usage: outparams [-dir <module>] [-tags a,b] [-body-only] [-all] [-out k,-k] <pkg>...")
		return 2
	}
	var m0, m1, m2 runtime.MemStats
	runtime.ReadMemStats(&m0)
	t0 := time.Now()
	pkgs, err := load.PackagesTags(*dir, env, *tags, fs.Args()...)
	if err != nil {
		fmt.Fprintln(stderr, err)
		return 1
	}
	tLoad := time.Since(t0)
	t1 := time.Now()
	for _, p := range pkgs {
		walk.Package(p)
	}
	tWalk := time.Since(t1)
	runtime.ReadMemStats(&m1)
	var ov []string
	if *overrides != "" {
		ov = strings.Split(*overrides, ",")
	}
	fnd, st := outparams.Analyze(pkgs, outparams.Options{Overrides: ov, BodyOnly: *bodyOnly})
	runtime.ReadMemStats(&m2)
	per := map[string][3]int{}
	for _, f := range fnd {
		c := per[f.Pkg]
		c[0]++
		if f.Out {
			c[1]++
		}
		if f.DocHint && !f.Out {
			c[2]++
		}
		per[f.Pkg] = c
		if !*all && !f.Out && !f.DocHint && !f.Body && !f.Elems {
			continue
		}
		verdict := "-"
		if f.Out {
			verdict = "OUT"
		}
		var flags []string
		if f.Curated {
			flags = append(flags, "curated")
		}
		if f.Body {
			flags = append(flags, "body")
		}
		if f.PtrCheck {
			flags = append(flags, "ptr-required")
		}
		if f.Kind == outparams.KindPtr {
			switch {
			case f.Writes:
				flags = append(flags, "written")
			case f.Escapes:
				flags = append(flags, "stored")
			case f.Opaque:
				flags = append(flags, "opaque")
			default:
				flags = append(flags, "read-only")
			}
		} else if f.Opaque {
			flags = append(flags, "opaque")
		}
		if f.Elems {
			flags = append(flags, "fills-slice")
		}
		if f.DocHint {
			flags = append(flags, "doc")
		}
		fmt.Fprintf(stdout, "%-4s %-7s %-6s %s [%s] %s\n", verdict, f.Source, f.Kind, f.Key, strings.Join(flags, ","), f.Evidence)
	}
	for _, p := range pkgs {
		c := per[p.PkgPath]
		fmt.Fprintf(stdout, "# %s: %d candidates, %d out, %d doc hints without a verdict\n", p.PkgPath, c[0], c[1], c[2])
	}
	fmt.Fprintf(stdout, "# timing: load %v, walk %v, ssa-create %v, analyse %v (%d packages built, %d analyses, %d summaries, converged %v)\n",
		tLoad.Round(time.Millisecond), tWalk.Round(time.Millisecond), st.SSACreate.Round(time.Millisecond),
		st.Analyse.Round(time.Millisecond), st.Built, st.Visits, st.Summaries, st.Converged)
	fmt.Fprintf(stdout, "# allocated: load+walk %d MB, ssa+analyse %d MB\n", (m1.TotalAlloc-m0.TotalAlloc)>>20, (m2.TotalAlloc-m1.TotalAlloc)>>20)
	return 0
}
