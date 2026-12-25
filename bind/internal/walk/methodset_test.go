package walk

import (
	"go/types"
	"os"
	"reflect"
	"testing"

	"github.com/CaspianVahagn/gokotlin/bind/internal/load"
)

// TestMethodSetIsImplements checks the text comparison of method sets (P-540) against types.Implements for every pair of an exported type and an
// exported interface of packages that mostly do not import each other: aliases, variadics, func and channel types, embedded structs and interfaces,
// unexported methods, pointer receivers of defined types, generic types.
func TestMethodSetIsImplements(t *testing.T) {
	pkgs, err := load.Packages("../../testdata/gomod", append(os.Environ(), "GOWORK=off"),
		"bufio", "bytes", "compress/flate", "container/heap", "context", "crypto", "crypto/tls", "database/sql/driver", "encoding", "encoding/json", "encoding/xml",
		"flag", "fmt", "go/ast", "go/token", "go/types", "hash", "image", "image/draw", "io", "io/fs", "log/slog", "math/big", "net", "net/http", "os", "reflect", "sort", "strings",
		"syscall", "testing", "text/template/parse", "time", "example.com/gomod/methodsets", "example.com/gomod/synthetic")
	if err != nil {
		t.Fatal(err)
	}
	var classes, ifaces []*types.Named
	for _, p := range pkgs {
		sc := p.Types.Scope()
		for _, n := range sc.Names() {
			tn, ok := sc.Lookup(n).(*types.TypeName)
			if !ok || !tn.Exported() || tn.IsAlias() {
				continue
			}
			named := tn.Type().(*types.Named)
			if it, ok := named.Underlying().(*types.Interface); !ok {
				classes = append(classes, named)
			} else if named.TypeParams().Len() == 0 && it.IsMethodSet() && it.NumMethods() > 0 {
				classes = append(classes, named)
				ifaces = append(ifaces, named)
			}
		}
	}
	sets := map[*types.Named]map[string]bool{}
	for _, c := range classes {
		sets[c] = map[string]bool{}
		for _, l := range methodSetOf(c) {
			sets[c][l] = true
		}
	}
	pairs, met := 0, 0
	for _, c := range classes {
		var typ types.Type = c
		if c.TypeParams().Len() > 0 {
			typ = overOwnParams(c)
		}
		if _, ok := c.Underlying().(*types.Struct); ok {
			typ = types.NewPointer(typ)
		}
		for _, i := range ifaces {
			got := true
			for _, l := range methodSetOf(i) {
				got = got && sets[c][l]
			}
			want := types.Implements(typ, i.Underlying().(*types.Interface))
			pairs++
			if want {
				met++
			}
			if got != want {
				t.Errorf("%v implements %v: %v, types.Implements says %v\n%v\n%v", typ, i, got, want, methodSetOf(c), methodSetOf(i))
			}
		}
	}
	if pairs < 10000 || met < 500 {
		t.Errorf("only %d pairs, %d of them implementations", pairs, met)
	}
}

func TestMethodSetLines(t *testing.T) {
	pkgs, err := load.Packages("../../testdata/gomod", append(os.Environ(), "GOWORK=off"), "example.com/gomod/methodsets")
	if err != nil {
		t.Fatal(err)
	}
	const p = "example.com/gomod/methodsets"
	for _, tc := range []struct {
		name string
		want []string
	}{
		{"Shapes", []string{
			"Alias([]uint8,int32)(interface{},error)",
			"Chans(chan(int),<-chan(int),chan<-(chan(int)))",
			"Funcs(func(int,...string)(bool),map[string][4]*" + p + ".Shapes)",
			"Lit(struct{A int \"k:\\\"k\\\"\";=Plain " + p + ".Plain;" + p + ".b string})(interface{Close()(error);" + p + ".x()})",
			p + ".hidden()",
		}},
		{"Plain", nil},
		{"Level", []string{"String()(string)"}}, // Set has a pointer receiver, a Kotlin Level is the value
		{"Both", []string{"Set(string)(error)", "String()(string)"}},
		{"Promoted", []string{"Set(string)(error)", "String()(string)", p + ".only()"}},
		{"Ambiguous", nil},
		{"Pair", []string{"First()($A)", "Second($A,$B)($B)"}},
		{"Number", nil},
		{"Getter", nil},
		{"Wide", []string{"Close()(error)", "Read([]uint8)(int,error)", p + ".seal()"}},
	} {
		named := pkgs[0].Types.Scope().Lookup(tc.name).Type().(*types.Named)
		if got := methodSetOf(named); !reflect.DeepEqual(got, tc.want) {
			t.Errorf("%s: %q, want %q", tc.name, got, tc.want)
		}
	}
}
