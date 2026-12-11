package app

import (
	"bytes"
	"encoding/json"
	"flag"
	"fmt"
	"os"
	"path/filepath"
	"runtime"
	"slices"
	"strings"
	"testing"
)

var update = flag.Bool("update", false, "rewrite testdata/go<minor>/*.json of the running Go version")

// supportedMinors are the Go minors with a golden set (P-50, ADR-0034): the two newest. A new minor is added here, gets a
// testdata/go1.<minor>/ directory (`go test ./... -update` on that toolchain) and the oldest one is dropped when the supported range moves.
var supportedMinors = []string{"go1.26", "go1.27"}

// goldenDirFor returns the golden directory of the running Go version (runtime.Version, "go1.27.2-X:nodwarf5" -> testdata/go1.27)
// or an error that names the supported minors.
func goldenDirFor(version string) (string, error) {
	minor := version
	if strings.HasPrefix(minor, "go1.") {
		rest := strings.TrimPrefix(minor, "go1.")
		n := 0
		for n < len(rest) && rest[n] >= '0' && rest[n] <= '9' {
			n++
		}
		minor = "go1." + rest[:n]
	}
	for _, m := range supportedMinors {
		if m == minor {
			return "../../testdata/" + m, nil
		}
	}
	return "", fmt.Errorf("Go %q has no binding golden set; supported: %s (add testdata/<minor>/ with `go test ./... -update`, docs/ci.md)", version, strings.Join(supportedMinors, ", "))
}

func TestGoldenDirSelection(t *testing.T) {
	for _, c := range []struct{ version, want string }{
		{"go1.26.11", "../../testdata/go1.26"},
		{"go1.27.2-X:nodwarf5", "../../testdata/go1.27"},
		{"go1.27", "../../testdata/go1.27"},
	} {
		got, err := goldenDirFor(c.version)
		if err != nil || got != c.want {
			t.Errorf("goldenDirFor(%q) = %q, %v; want %q", c.version, got, err, c.want)
		}
	}
	for _, v := range []string{"go1.25.9", "go1.28rc1", "go1.2", "devel go1.29-abc"} {
		if _, err := goldenDirFor(v); err == nil || !strings.Contains(err.Error(), "supported: go1.26, go1.27") {
			t.Errorf("goldenDirFor(%q) error = %v, want one that lists the supported minors", v, err)
		}
	}
}

// goldenPkgs are the packages with goldens. They are loaded from
// testdata/gomod, which pins github.com/google/uuid in go.mod/go.sum.
//
// goVersion: the JSON records only the toolchain's major.minor ("go1.27"), so
// patch releases do not churn the goldens; the standard library differs between
// minors, so every supported minor has its own set below testdata/go1.<minor>/
// (Q17, P-50) and TestGolden reads the set of the running toolchain. A patch
// release may still edit a doc comment, so goldenDiff compares the doc text of
// std packages loosely (only that a doc exists).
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
	goldenDir, err := goldenDirFor(runtime.Version())
	if err != nil {
		t.Fatal(err)
	}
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
		if diff := goldenDiff(got, want); diff != "" {
			t.Errorf("%s differs from golden at %s (run with -update to accept)", name, diff)
		}
	}
}

// docMark replaces the text of a standard library doc comment in goldenDiff.
const docMark = "<doc>"

// goldenDiff compares a binding with its golden and returns "" when they match, else the JSON path of the first
// difference. A pinned module (go.sum fixes its source) is compared byte for byte, doc text and layout included. A
// package of module "std" is compared as JSON with the text of every "doc" replaced by docMark: Go patch releases edit
// doc comments (go1.27.5 added the `embed` option to the doc of encoding/json.Marshal), and the goldens are keyed by
// minor only, so the exact text would fail the gate on every such release. Whether a doc exists, and all API data
// (names, kinds, types, signatures, constant values, order), is still compared exactly.
func goldenDiff(got, want []byte) string {
	if bytes.Equal(got, want) {
		return ""
	}
	g, errG := decodeJSON(got)
	w, errW := decodeJSON(want)
	if errG != nil || errW != nil {
		return fmt.Sprintf("<bytes> (decode: got %v, golden %v)", errG, errW)
	}
	gm, _ := g.(map[string]any)
	wm, _ := w.(map[string]any)
	if gm == nil || wm == nil || gm["module"] != "std" || wm["module"] != "std" {
		return "<bytes>"
	}
	return jsonDiff("$", maskDocs(g), maskDocs(w))
}

func decodeJSON(data []byte) (any, error) {
	dec := json.NewDecoder(bytes.NewReader(data))
	dec.UseNumber()
	var v any
	if err := dec.Decode(&v); err != nil {
		return nil, err
	}
	if dec.More() {
		return nil, fmt.Errorf("trailing data")
	}
	return v, nil
}

// maskDocs returns v with every string value of a "doc" key replaced by docMark.
func maskDocs(v any) any {
	switch x := v.(type) {
	case map[string]any:
		out := make(map[string]any, len(x))
		for k, e := range x {
			if s, ok := e.(string); ok && k == "doc" && s != "" {
				out[k] = docMark
				continue
			}
			out[k] = maskDocs(e)
		}
		return out
	case []any:
		out := make([]any, len(x))
		for i, e := range x {
			out[i] = maskDocs(e)
		}
		return out
	default:
		return v
	}
}

// jsonDiff returns the path of the first difference between two decoded JSON values, or "".
func jsonDiff(path string, got, want any) string {
	switch w := want.(type) {
	case map[string]any:
		g, ok := got.(map[string]any)
		if !ok {
			return path
		}
		keys := make([]string, 0, len(w)+len(g))
		for k := range w {
			keys = append(keys, k)
		}
		for k := range g {
			if _, ok := w[k]; !ok {
				keys = append(keys, k)
			}
		}
		slices.Sort(keys)
		for _, k := range keys {
			ge, gok := g[k]
			we, wok := w[k]
			if gok != wok {
				return path + "." + k
			}
			if d := jsonDiff(path+"."+k, ge, we); d != "" {
				return d
			}
		}
		return ""
	case []any:
		g, ok := got.([]any)
		if !ok {
			return path
		}
		for i := range min(len(g), len(w)) {
			if d := jsonDiff(fmt.Sprintf("%s[%d]", path, i), g[i], w[i]); d != "" {
				return d
			}
		}
		if len(g) != len(w) {
			return fmt.Sprintf("%s (length %d, golden %d)", path, len(g), len(w))
		}
		return ""
	default:
		if got != want {
			return path
		}
		return ""
	}
}

func TestGoldenDiff(t *testing.T) {
	std := func(doc, typ string) string {
		return `{"module": "std", "funcs": [{"name": "F", "doc": ` + doc + `, "params": [{"name": "v", "type": {"kind": "basic", "name": "` + typ + `"}}]}]}` + "\n"
	}
	pinned := `{"module": "github.com/google/uuid", "funcs": [{"name": "F", "doc": "x"}]}` + "\n"
	for _, c := range []struct {
		name, got, want, diff string
	}{
		{"identical", std(`"a"`, "int"), std(`"a"`, "int"), ""},
		{"std doc text", std(`"a new paragraph"`, "int"), std(`"a"`, "int"), ""},
		{"std layout", strings.ReplaceAll(std(`"b"`, "int"), " ", ""), std(`"a"`, "int"), ""},
		{"std doc added", std(`"a"`, "int"), `{"module": "std", "funcs": [{"name": "F", "params": [{"name": "v", "type": {"kind": "basic", "name": "int"}}]}]}`, "$.funcs[0].doc"},
		{"std signature", std(`"a"`, "string"), std(`"a"`, "int"), "$.funcs[0].params[0].type.name"},
		{"std number kept exact", `{"module": "std", "len": 10000000000000000001}`, `{"module": "std", "len": 10000000000000000000}`, "$.len"},
		{"std extra func", `{"module": "std", "funcs": [{"name": "F"}, {"name": "G"}]}`, `{"module": "std", "funcs": [{"name": "F"}]}`, "$.funcs (length 2, golden 1)"},
		{"std key named doc that is not text", `{"module": "std", "doc": {"x": 1}}`, `{"module": "std", "doc": {"x": 2}}`, "$.doc.x"},
		{"pinned doc text", strings.Replace(pinned, `"x"`, `"y"`, 1), pinned, "<bytes>"},
		{"pinned layout", strings.ReplaceAll(pinned, " ", ""), pinned, "<bytes>"},
		{"module changed to std", std(`"a"`, "int"), pinned, "<bytes>"},
	} {
		t.Run(c.name, func(t *testing.T) {
			if got := goldenDiff([]byte(c.got), []byte(c.want)); got != c.diff {
				t.Errorf("goldenDiff = %q, want %q", got, c.diff)
			}
		})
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

// TestTagsSelectTheAPI: a package whose exported API differs per build tag is bound per -tags (P-128).
func TestTagsSelectTheAPI(t *testing.T) {
	dir := t.TempDir()
	files := map[string]string{
		"go.mod":          "module example.com/tagged\n\ngo 1.26\n",
		"tagged/base.go":  "package tagged\n\nfunc Always() int { return 0 }\n",
		"tagged/plain.go": "//go:build !fast\n\npackage tagged\n\nfunc Plain() int { return 1 }\n",
		"tagged/fast.go":  "//go:build fast\n\npackage tagged\n\nfunc Fast() int { return 2 }\n",
	}
	for name, text := range files {
		path := filepath.Join(dir, name)
		if err := os.MkdirAll(filepath.Dir(path), 0o755); err != nil {
			t.Fatal(err)
		}
		if err := os.WriteFile(path, []byte(text), 0o644); err != nil {
			t.Fatal(err)
		}
	}
	bind := func(args ...string) string {
		out := t.TempDir()
		var stderr bytes.Buffer
		if code := Run(append(append([]string{"-dir", dir, "-out", out}, args...), "example.com/tagged/tagged"), testEnv(), &stderr); code != ExitOK {
			t.Fatalf("exit %d: %s", code, stderr.String())
		}
		data, err := os.ReadFile(filepath.Join(out, FileName("example.com/tagged/tagged")))
		if err != nil {
			t.Fatal(err)
		}
		return string(data)
	}
	for _, c := range []struct {
		args       []string
		has, lacks string
	}{
		{nil, `"Plain"`, `"Fast"`},
		{[]string{"-tags", "fast"}, `"Fast"`, `"Plain"`},
		{[]string{"-tags=fast,other"}, `"Fast"`, `"Plain"`},
	} {
		got := bind(c.args...)
		if !strings.Contains(got, c.has) || strings.Contains(got, c.lacks) || !strings.Contains(got, `"Always"`) {
			t.Errorf("args %v: want %s without %s, got:\n%s", c.args, c.has, c.lacks, got)
		}
	}
}
