package api

import (
	"bytes"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func testEnv() []string { return append(os.Environ(), "GOWORK=off", "GOFLAGS=-mod=mod") }

// writeModule writes files (path -> content) below a new directory and returns it.
func writeModule(t *testing.T, files map[string]string) string {
	t.Helper()
	dir := t.TempDir()
	if _, ok := files["go.mod"]; !ok {
		files["go.mod"] = "module example.com/lib\n\ngo 1.26\n"
	}
	for name, content := range files {
		p := filepath.Join(dir, name)
		if err := os.MkdirAll(filepath.Dir(p), 0o755); err != nil {
			t.Fatal(err)
		}
		if err := os.WriteFile(p, []byte(content), 0o644); err != nil {
			t.Fatal(err)
		}
	}
	return dir
}

const shapesSrc = `package shapes

import "fmt"

type Shape interface {
	Area() float64
	Name() string
}

type closed interface{ isSealed() }

type Closed interface {
	isClosed()
	Close()
}

type Circle struct {
	Radius float64
	hidden int
}

func NewCircle(r float64) *Circle { return &Circle{Radius: r} }

func (c *Circle) Area() float64 { return c.Radius * c.Radius * 3 }
func (c Circle) Name() string   { return fmt.Sprint("circle") }
func (c *Circle) secret()       {}

type Color int

type Box[T any] struct{ V T }

func (b *Box[T]) Get() T { return b.V }

func Map[T, R any](xs []T, f func(T) R) []R { return nil }
func Sum(xs ...int) (int, error)           { return 0, nil }

const Max int = 3

var Default = NewCircle(1)

type Alias = Circle
type Number interface{ ~int | ~float64 }

func internal() {}
`

func TestDump(t *testing.T) {
	dir := writeModule(t, map[string]string{"shapes/shapes.go": shapesSrc})
	s, err := Dump(dir, testEnv(), nil)
	if err != nil {
		t.Fatal(err)
	}
	want := `shapes: type Alias = Circle
shapes: type Box[T any] struct
shapes: field Box.V T
shapes: method (*Box[T]) Get() T
shapes: type Circle struct
shapes: field Circle.Radius float64
shapes: method (*Circle) Area() float64
shapes: method (Circle) Name() string
shapes: type Closed closed interface
shapes: imethod Closed.Close()
shapes: type Color int
shapes: var Default *Circle
shapes: func Map[T any, R any]([]T, func(T) R) []R
shapes: const Max int
shapes: func NewCircle(float64) *Circle
shapes: type Number constraint interface{~int | ~float64}
shapes: type Shape interface
shapes: imethod Shape.Area() float64
shapes: imethod Shape.Name() string
shapes: func Sum(...int) (int, error)
`
	if got := strings.Join(s.Lines, "\n") + "\n"; got != want {
		t.Errorf("lines:\n%s\nwant:\n%s", got, want)
	}
	if s.Header[0] != "# gokt api v1" {
		t.Errorf("header %q", s.Header)
	}
}

func TestDumpDeterministicAndPackagePaths(t *testing.T) {
	dir := writeModule(t, map[string]string{
		"b/b.go":       "package b\n\nfunc B() {}\n",
		"a/a.go":       "package a\n\nfunc A() {}\n",
		"gen/c/c.go":   "package c\n\nfunc C() {}\n",
		"cmd/x/x.go":   "package main\n\nfunc Main() {}\n",
		"root.go":      "package lib\n\nfunc Root() {}\n",
		"a/internal/i": "",
	})
	first, err := Dump(dir, testEnv(), nil)
	if err != nil {
		t.Fatal(err)
	}
	second, err := Dump(dir, testEnv(), nil)
	if err != nil {
		t.Fatal(err)
	}
	if first.Text() != second.Text() {
		t.Error("two dumps differ")
	}
	want := ".: func Root()\na: func A()\nb: func B()\ngen/c: func C()"
	if got := strings.Join(first.Lines, "\n"); got != want {
		t.Errorf("got\n%s\nwant\n%s", got, want)
	}
	// a subdirectory is the root of its paths: the same library below gen/ and in the exported tree has the same lines
	sub, err := Dump(filepath.Join(dir, "gen"), testEnv(), nil)
	if err != nil {
		t.Fatal(err)
	}
	if got := strings.Join(sub.Lines, "\n"); got != "c: func C()" {
		t.Errorf("sub: %s", got)
	}
}

func TestDumpMarks(t *testing.T) {
	dir := writeModule(t, map[string]string{"p/p.go": `package p

type Hidden struct{ X int }

func (h *Hidden) Do() {}

type Animal struct{}

func (a *Animal) Name() string { return "" }
func (a *Animal) Hidden() {}

func InitAnimal(a *Animal) {}
func Visible() {}
`})
	marks, err := ParseMarks("# c\ninternal p Hidden\ninternal p Animal.Hidden\nprotected p InitAnimal\n")
	if err != nil {
		t.Fatal(err)
	}
	s, err := Dump(dir, testEnv(), marks)
	if err != nil {
		t.Fatal(err)
	}
	want := `p: type Animal struct
p: method (*Animal) Hidden() // internal
p: method (*Animal) Name() string
p: type Hidden struct // internal
p: field Hidden.X int // internal
p: method (*Hidden) Do() // internal
p: func InitAnimal(*Animal) // protected
p: func Visible()
`
	if got := strings.Join(s.Lines, "\n") + "\n"; got != want {
		t.Errorf("got\n%s\nwant\n%s", got, want)
	}
}

func TestDumpForeignPackages(t *testing.T) {
	dir := writeModule(t, map[string]string{
		"go.mod": "module example.com/lib\n\ngo 1.26\n\nrequire (\n\tgithub.com/CaspianVahagn/gokotlin/rt v1.2.3 // indirect\n)\n",
		"p/p.go": "package p\n\nimport (\n\t\"net/http\"\n\t\"io\"\n)\n\nfunc Serve(w http.ResponseWriter, r io.Reader) {}\n",
	})
	s, err := Dump(dir, testEnv(), nil)
	if err != nil {
		t.Fatal(err)
	}
	if got, want := strings.Join(s.Lines, "\n"), "p: func Serve(http.ResponseWriter, io.Reader)"; got != want {
		t.Errorf("got %s", got)
	}
	header := strings.Join(s.Header, "\n")
	for _, w := range []string{"# rt github.com/CaspianVahagn/gokotlin/rt v1.2.3", "# uses http = net/http", "# uses io = io"} {
		if !strings.Contains(header, w) {
			t.Errorf("header lacks %q:\n%s", w, header)
		}
	}
}

func TestRequiredVersion(t *testing.T) {
	const m = "github.com/CaspianVahagn/gokotlin/rt"
	for _, c := range []struct{ gomod, want string }{
		{"module x\nrequire " + m + " v0.1.0\n", "v0.1.0"},
		{"module x\nrequire (\n\tother v1.0.0\n\t" + m + " v0.2.0 // indirect\n)\n", "v0.2.0"},
		{"module x\nrequire other v1.0.0\n", ""},
		{"module x\n// require " + m + " v9\n", ""},
	} {
		if got := requiredVersion(c.gomod, m); got != c.want {
			t.Errorf("%q: got %q want %q", c.gomod, got, c.want)
		}
	}
}

func TestParseMarksErrors(t *testing.T) {
	for _, bad := range []string{"internal p", "private p X", "internal p X Y"} {
		if _, err := ParseMarks(bad); err == nil {
			t.Errorf("%q accepted", bad)
		}
	}
}

func TestDiff(t *testing.T) {
	oldText := "# h\np: field T.X int\np: func F()\n"
	for _, c := range []struct {
		name, newText  string
		removed, added []string
	}{
		{"same", "# other header\np: func F()\np: field T.X int\n", nil, nil},
		{"added", oldText + "p: func G()\n", nil, []string{"p: func G()"}},
		{"field to method", "p: func F()\np: method (*T) X() int\n", []string{"p: field T.X int"}, []string{"p: method (*T) X() int"}},
		{"mark change", "p: field T.X int // internal\np: func F()\n", []string{"p: field T.X int"}, []string{"p: field T.X int // internal"}},
	} {
		removed, added := Diff(oldText, c.newText)
		if strings.Join(removed, "|") != strings.Join(c.removed, "|") || strings.Join(added, "|") != strings.Join(c.added, "|") {
			t.Errorf("%s: -%v +%v", c.name, removed, added)
		}
	}
}

func TestRunCheck(t *testing.T) {
	dir := writeModule(t, map[string]string{"p/p.go": "package p\n\ntype T struct{ X int }\n\nfunc F() {}\n"})
	apiFile := filepath.Join(t.TempDir(), "api.txt")
	run := func(args ...string) (int, string, string) {
		var out, errb bytes.Buffer
		code := Run(args, testEnv(), &out, &errb)
		return code, out.String(), errb.String()
	}
	if code, _, e := run("dump", "-dir", dir, "-out", apiFile); code != ExitOK {
		t.Fatalf("dump %d %s", code, e)
	}
	if code, out, e := run("check", "-dir", dir, "-api", apiFile, "-strict"); code != ExitOK || out != "" {
		t.Fatalf("clean check: %d %q %s", code, out, e)
	}
	// an addition passes, and fails with -strict
	os.WriteFile(filepath.Join(dir, "p/q.go"), []byte("package p\n\nfunc G() {}\n"), 0o644)
	if code, out, _ := run("check", "-dir", dir, "-api", apiFile); code != ExitOK || !strings.Contains(out, "+ p: func G()") {
		t.Errorf("addition: %d %q", code, out)
	}
	if code, out, _ := run("check", "-dir", dir, "-api", apiFile, "-strict"); code != ExitDiff || !strings.Contains(out, "+ p: func G()") {
		t.Errorf("strict addition: %d %q", code, out)
	}
	// the field becomes a method: removal and addition, a failure
	os.Remove(filepath.Join(dir, "p/q.go"))
	os.WriteFile(filepath.Join(dir, "p/p.go"), []byte("package p\n\ntype T struct{ x int }\n\nfunc (t *T) X() int { return t.x }\n\nfunc F() {}\n"), 0o644)
	code, out, _ := run("check", "-dir", dir, "-api", apiFile)
	if code != ExitDiff || !strings.Contains(out, "- p: field T.X int") || !strings.Contains(out, "+ p: method (*T) X() int") {
		t.Errorf("field to method: %d %q", code, out)
	}
	if code, _, _ := run("bogus"); code != ExitUsage {
		t.Errorf("usage: %d", code)
	}
}

// Q411: the methods that a struct gets from an embedded field are listed on it, the declared ones stay as they are.
func TestDumpPromotedMethods(t *testing.T) {
	src := `package zoo

type AnimalBase struct{ name string }

func (a *AnimalBase) Name() string  { return a.name }
func (a *AnimalBase) Sound() string { return "" }
func (a *AnimalBase) hidden()       {}

type Dog struct {
	AnimalBase
	Age int
}

func (d *Dog) Sound() string { return "woof" }
`
	dir := writeModule(t, map[string]string{"zoo/zoo.go": src})
	s, err := Dump(dir, testEnv(), nil)
	if err != nil {
		t.Fatal(err)
	}
	want := `zoo: type AnimalBase struct
zoo: method (*AnimalBase) Name() string
zoo: method (*AnimalBase) Sound() string
zoo: type Dog struct
zoo: field Dog.Age int
zoo: field Dog.AnimalBase AnimalBase
zoo: method (*Dog) Name() string
zoo: method (*Dog) Sound() string
`
	if got := strings.Join(s.Lines, "\n") + "\n"; got != want {
		t.Errorf("lines:\n%s\nwant:\n%s", got, want)
	}
}
