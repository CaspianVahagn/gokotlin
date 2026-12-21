package app

import (
	"bytes"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func checkModule(t *testing.T, files map[string]string) string {
	t.Helper()
	dir := t.TempDir()
	files["go.mod"] = "module example.com/m\n\ngo 1.26\n"
	for name, text := range files {
		path := filepath.Join(dir, name)
		if err := os.MkdirAll(filepath.Dir(path), 0o755); err != nil {
			t.Fatal(err)
		}
		if err := os.WriteFile(path, []byte(text), 0o644); err != nil {
			t.Fatal(err)
		}
	}
	return dir
}

func runCheck2(args []string) (int, string) {
	var stderr bytes.Buffer
	code := Run(args, append(os.Environ(), "GOWORK=off", "GOFLAGS=-mod=mod", "GOPROXY=off"), &stderr)
	return code, stderr.String()
}

func TestCheckExitCodes(t *testing.T) {
	good := checkModule(t, map[string]string{"gen/a/a.go": "package a\n\nvar X int = 1\n"})
	if code, out := runCheck2([]string{"-check", "-dir", good, "./gen/..."}); code != ExitOK || out != "" {
		t.Errorf("valid: %d %q", code, out)
	}
	bad := checkModule(t, map[string]string{"gen/a/a.go": "package a\n\nvar A int = \"a\"\nvar B int = \"b\"\nvar C int = \"c\"\n"})
	code, out := runCheck2([]string{"-check", "-dir", bad, "-limit", "2", "./gen/..."})
	if code != ExitInvalid {
		t.Errorf("invalid: exit %d, want %d", code, ExitInvalid)
	}
	lines := strings.Split(strings.TrimSpace(out), "\n")
	if len(lines) != 3 || !strings.HasPrefix(lines[0], "gen/a/a.go:3:") || lines[2] != "... and 1 more" {
		t.Errorf("invalid output (limit 2): %q", out)
	}
	missing := checkModule(t, map[string]string{"gen/a/a.go": "package a\n\nimport _ \"example.org/nowhere/pkg\"\n"})
	// go build completed go.mod before the check, so an import that cannot be resolved is the generated Go's fault
	if code, out := runCheck2([]string{"-check", "-dir", missing, "./gen/..."}); code != ExitInvalid || !strings.Contains(out, "could not import example.org/nowhere/pkg") {
		t.Errorf("unresolvable import: exit %d %q, want %d", code, out, ExitInvalid)
	}
	// a go.mod that does not parse is not a statement about the generated Go: the go command's problem, nothing checked
	broken := checkModule(t, map[string]string{"gen/a/a.go": "package a\n"})
	if err := os.WriteFile(filepath.Join(broken, "go.mod"), []byte("module example.com/m\nbogus line\n"), 0o644); err != nil {
		t.Fatal(err)
	}
	if code, _ := runCheck2([]string{"-check", "-dir", broken, "./gen/..."}); code != ExitError {
		t.Errorf("broken go.mod: exit %d, want %d", code, ExitError)
	}
	if code, _ := runCheck2([]string{"-check", "-dir", good}); code != ExitUsage {
		t.Errorf("no package: exit %d, want usage", code)
	}
}
