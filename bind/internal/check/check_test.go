package check

import (
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func testEnv() []string { return append(os.Environ(), "GOWORK=off", "GOFLAGS=-mod=mod", "GOPROXY=off") }

// module writes a module "example.com/m" with files (relative path -> text) and returns its directory.
func module(t *testing.T, files map[string]string) string {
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

func TestValidPackagesCheck(t *testing.T) {
	dir := module(t, map[string]string{
		"gen/a/a.go": "package a\n\nfunc One() int { return 1 }\n",
		"gen/b/b.go": "package b\n\nimport (\n\t\"fmt\"\n\n\t\"example.com/m/gen/a\"\n)\n\nfunc Show() string { return fmt.Sprint(a.One()) }\n",
	})
	problems, err := Run(dir, testEnv(), "", false, "./gen/...")
	if err != nil || len(problems) != 0 {
		t.Fatalf("Run = %v, %v; want no problems", problems, err)
	}
}

func TestTypeErrorsAreReportedWithGoPositionAndKotlinOrigin(t *testing.T) {
	dir := module(t, map[string]string{
		"gen/a/a.go": "package a\n\n//line ../../src/main/kotlin/A.kt:7:1\nfunc One() int {\n//line ../../src/main/kotlin/A.kt:8:3\n\treturn \"one\"\n}\n\nfunc Two() { undefinedThing() }\n",
	})
	problems, err := Run(dir, testEnv(), "", false, "./gen/...")
	if err != nil {
		t.Fatal(err)
	}
	if len(problems) != 2 {
		t.Fatalf("problems = %v, want 2", problems)
	}
	first, second := problems[0].String(dir), problems[1].String(dir)
	// the position is the one of the generated file although a //line directive covers it
	if !strings.HasPrefix(first, "gen/a/a.go:6:9: cannot use \"one\"") || !strings.HasSuffix(first, "(Kotlin: src/main/kotlin/A.kt:8)") {
		t.Errorf("first = %q", first)
	}
	if !strings.HasPrefix(second, "gen/a/a.go:9:14: undefined: undefinedThing") || !strings.HasSuffix(second, "(Kotlin: src/main/kotlin/A.kt:8)") {
		t.Errorf("second = %q", second)
	}
	for _, p := range problems {
		if p.Load {
			t.Errorf("%v is a load problem", p)
		}
	}
}

func TestErrorInDependencyDoesNotHideOrDuplicate(t *testing.T) {
	dir := module(t, map[string]string{
		"gen/a/a.go": "package a\n\nvar X int = \"x\"\n",
		"gen/b/b.go": "package b\n\nimport \"example.com/m/gen/a\"\n\nvar Y = a.X\n",
	})
	problems, err := Run(dir, testEnv(), "", false, "./gen/...")
	if err != nil {
		t.Fatal(err)
	}
	n := 0
	for _, p := range problems {
		if strings.Contains(p.Msg, `cannot use "x"`) {
			n++
		}
	}
	if n != 1 {
		t.Fatalf("problems = %v, want the one error of a.go once", problems)
	}
}

func TestTestFilesAreCheckedOnlyWithTests(t *testing.T) {
	dir := module(t, map[string]string{
		"gen/a/a.go":      "package a\n\nfunc One() int { return 1 }\n",
		"gen/a/a_test.go": "package a\n\nimport \"testing\"\n\nfunc TestOne(t *testing.T) { var s string = One(); _ = s }\n",
	})
	if problems, err := Run(dir, testEnv(), "", false, "./gen/..."); err != nil || len(problems) != 0 {
		t.Fatalf("without tests: %v, %v", problems, err)
	}
	problems, err := Run(dir, testEnv(), "", true, "./gen/...")
	if err != nil || len(problems) == 0 || !strings.Contains(problems[0].Msg, "cannot use One()") {
		t.Fatalf("with tests: %v, %v", problems, err)
	}
}

func TestImportWithoutModuleIsReported(t *testing.T) {
	dir := module(t, map[string]string{
		"gen/a/a.go": "package a\n\nimport _ \"example.org/nowhere/pkg\"\n",
	})
	problems, err := Run(dir, testEnv(), "", false, "./gen/...")
	if err != nil {
		t.Fatal(err)
	}
	if len(problems) == 0 {
		t.Fatal("no problem for an import that cannot be resolved")
	}
}

// A module that go.mod requires but the module cache does not hold (an offline build, GOFLAGS=-mod=mod) has no export data: go/types reports
// `could not import` and nothing else of the package is trusted, so the package is unchecked, not invalid (P-426 gate, the CLI test projects).
func TestRequiredModuleNotDownloadedIsUnchecked(t *testing.T) {
	dir := module(t, map[string]string{
		"gen/a/a.go": "package a\n\nimport \"example.org/nowhere/pkg\"\n\nvar X int = pkg.Y\n\nvar Z int = \"z\"\n",
	})
	f, err := os.OpenFile(filepath.Join(dir, "go.mod"), os.O_APPEND|os.O_WRONLY, 0)
	if err != nil {
		t.Fatal(err)
	}
	f.WriteString("\nrequire example.org/nowhere v1.0.0\n")
	f.Close()
	problems, err := Run(dir, testEnv(), "", false, "./gen/...")
	if err != nil {
		t.Fatal(err)
	}
	if len(problems) == 0 {
		t.Fatal("no problem for a module that is not downloaded")
	}
	for _, p := range problems {
		if !p.Load {
			t.Errorf("%v is reported as a type error", p)
		}
	}
}

func TestSplitPos(t *testing.T) {
	for _, c := range []struct {
		in        string
		file      string
		line, col int
	}{
		{"gen/a.go:3:5", "gen/a.go", 3, 5},
		{"gen/a.go:3", "gen/a.go", 3, 0},
		{"C:/x/a.go:3:5", "C:/x/a.go", 3, 5},
		{"-", "", 0, 0},
		{"", "", 0, 0},
	} {
		f, l, col := splitPos(c.in)
		if f != c.file || l != c.line || col != c.col {
			t.Errorf("splitPos(%q) = %q %d %d", c.in, f, l, col)
		}
	}
}
