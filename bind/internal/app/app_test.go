package app

import (
	"bytes"
	"flag"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

var update = flag.Bool("update", false, "rewrite testdata/golden/*.json")

// goldenPkgs are the packages with goldens. They are loaded from
// testdata/gomod, which pins github.com/google/uuid in go.mod/go.sum.
//
// goVersion: the JSON records only the toolchain's major.minor ("go1.27"), so
// patch releases do not churn the goldens; a new Go minor release is expected
// to change stdlib goldens and requires `go test ./... -update`.
var goldenPkgs = []string{
	"fmt", "strings", "io", "context", "net/http", "encoding/json",
	"github.com/google/uuid",
}

const gomodDir = "../../testdata/gomod"

// testEnv disables the repo go.work: testdata/gomod is its own module.
func testEnv() []string { return append(os.Environ(), "GOWORK=off") }

func run(t *testing.T, out string, pkgs ...string) (int, string) {
	t.Helper()
	var stderr bytes.Buffer
	code := Run(append([]string{"-dir", gomodDir, "-out", out}, pkgs...), testEnv(), &stderr)
	return code, stderr.String()
}

func TestGolden(t *testing.T) {
	out := t.TempDir()
	if code, stderr := run(t, out, goldenPkgs...); code != ExitOK {
		t.Fatalf("exit %d: %s", code, stderr)
	}
	goldenDir := "../../testdata/golden"
	for _, p := range goldenPkgs {
		name := FileName(p)
		got, err := os.ReadFile(filepath.Join(out, name))
		if err != nil {
			t.Fatal(err)
		}
		golden := filepath.Join(goldenDir, name)
		if *update {
			if err := os.MkdirAll(goldenDir, 0o755); err != nil {
				t.Fatal(err)
			}
			if err := os.WriteFile(golden, got, 0o644); err != nil {
				t.Fatal(err)
			}
			continue
		}
		want, err := os.ReadFile(golden)
		if err != nil {
			t.Fatalf("%v (run with -update)", err)
		}
		if !bytes.Equal(got, want) {
			t.Errorf("%s differs from golden (run with -update to accept)", name)
		}
	}
}

func TestDeterministicAndClean(t *testing.T) {
	pkgs := []string{"fmt", "net/http", "github.com/google/uuid"}
	a, b := t.TempDir(), t.TempDir()
	for _, d := range []string{a, b} {
		if code, stderr := run(t, d, pkgs...); code != ExitOK {
			t.Fatalf("exit %d: %s", code, stderr)
		}
	}
	for _, p := range pkgs {
		x, _ := os.ReadFile(filepath.Join(a, FileName(p)))
		y, _ := os.ReadFile(filepath.Join(b, FileName(p)))
		if len(x) == 0 || !bytes.Equal(x, y) {
			t.Errorf("%s: output not byte-identical across runs", p)
		}
		if !bytes.HasSuffix(x, []byte("}\n")) {
			t.Errorf("%s: missing trailing newline", p)
		}
		for _, bad := range []string{"/home/", "/tmp/", "/usr/"} {
			if strings.Contains(string(x), bad) {
				t.Errorf("%s: contains %q (absolute path)", p, bad)
			}
		}
	}
}

func TestUnloadablePackage(t *testing.T) {
	out := t.TempDir()
	code, stderr := run(t, out, "example.com/does/not/exist")
	if code != ExitError {
		t.Errorf("exit = %d, want %d", code, ExitError)
	}
	if !strings.Contains(stderr, "example.com/does/not/exist") {
		t.Errorf("stderr lacks go/packages error: %q", stderr)
	}
	if entries, _ := os.ReadDir(out); len(entries) != 0 {
		t.Errorf("files written on error: %v", entries)
	}
}

func TestUsage(t *testing.T) {
	tests := []struct {
		name string
		args []string
	}{
		{"no args", nil},
		{"no out", []string{"fmt"}},
		{"no packages", []string{"-out", "x"}},
		{"bad flag", []string{"-nope"}},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if code := Run(tc.args, testEnv(), &bytes.Buffer{}); code != ExitUsage {
				t.Errorf("exit = %d, want %d", code, ExitUsage)
			}
		})
	}
}
