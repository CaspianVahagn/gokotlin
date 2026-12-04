package api

import (
	"flag"
	"fmt"
	"io"
	"os"
	"path/filepath"
)

// Exit codes.
const (
	ExitOK    = 0
	ExitDiff  = 1 // check: the surface differs (a removal or change; with -strict also an addition)
	ExitError = 2 // the packages could not be loaded, a file not read or written
	ExitUsage = 64
)

const usage = `usage: gokt-api dump  [-dir <dir>] [-marks <file>] [-out <api.txt>]
       gokt-api check [-dir <dir>] [-marks <file>] [-api <api.txt>] [-strict]`

// Run executes gokt-api. env is the environment for the go command.
func Run(args, env []string, stdout, stderr io.Writer) int {
	if len(args) == 0 || (args[0] != "dump" && args[0] != "check") {
		fmt.Fprintln(stderr, usage)
		return ExitUsage
	}
	fs := flag.NewFlagSet("gokt-api "+args[0], flag.ContinueOnError)
	fs.SetOutput(stderr)
	dir := fs.String("dir", ".", "directory whose packages are described")
	marks := fs.String("marks", "", "marks file (default <dir>/"+MarksFile+")")
	out := fs.String("out", "", "dump: write here instead of stdout")
	apiFile := fs.String("api", "api.txt", "check: the committed api.txt")
	strict := fs.Bool("strict", false, "check: an addition is a failure too")
	if err := fs.Parse(args[1:]); err != nil {
		return ExitUsage
	}
	if fs.NArg() != 0 {
		fmt.Fprintln(stderr, usage)
		return ExitUsage
	}
	if *marks == "" {
		*marks = filepath.Join(*dir, MarksFile)
	}
	m, err := ReadMarks(*marks)
	if err != nil {
		fmt.Fprintln(stderr, "gokt-api:", err)
		return ExitError
	}
	s, err := Dump(*dir, env, m)
	if err != nil {
		fmt.Fprintln(stderr, "gokt-api:", err)
		return ExitError
	}
	if args[0] == "dump" {
		if *out == "" {
			io.WriteString(stdout, s.Text())
			return ExitOK
		}
		if err := os.WriteFile(*out, []byte(s.Text()), 0o644); err != nil {
			fmt.Fprintln(stderr, "gokt-api:", err)
			return ExitError
		}
		return ExitOK
	}
	old, err := os.ReadFile(*apiFile)
	if err != nil {
		fmt.Fprintln(stderr, "gokt-api:", err)
		return ExitError
	}
	removed, added := Diff(string(old), s.Text())
	if len(removed) == 0 && len(added) == 0 {
		return ExitOK
	}
	fail := len(removed) > 0 || (*strict && len(added) > 0)
	if fail {
		fmt.Fprintf(stdout, "gokt: the Go API differs from %s (- is in the file, + is in the code; fix the code, or run gokt api-dump to accept):\n", *apiFile)
	} else {
		fmt.Fprintf(stdout, "gokt: the Go API has additions to %s (not a failure without --strict; gokt api-dump records them):\n", *apiFile)
	}
	io.WriteString(stdout, Report(removed, added))
	if fail {
		return ExitDiff
	}
	return ExitOK
}
