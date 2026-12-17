package outparams_test

import (
	"flag"
	"os"
	"testing"

	"github.com/CaspianVahagn/gokotlin/bind/internal/load"
	"github.com/CaspianVahagn/gokotlin/bind/internal/outparams"
)

// Accepted so that `go test ./... -update` (golden rewrite in internal/app) does not fail here.
var _ = flag.Bool("update", false, "no-op; see internal/app")

func analyse(t *testing.T, opt outparams.Options, patterns ...string) map[string]outparams.Finding {
	t.Helper()
	env := append(os.Environ(), "GOWORK=off")
	pkgs, err := load.Packages("../../testdata/gomod", env, patterns...)
	if err != nil {
		t.Fatal(err)
	}
	fs, st := outparams.Analyze(pkgs, opt)
	if !st.Converged {
		t.Fatal("fixpoint did not converge")
	}
	m := map[string]outparams.Finding{}
	for _, f := range fs {
		m[f.Key] = f
	}
	return m
}

const syn = "example.com/gomod/outparams."

func TestSynthetic(t *testing.T) {
	for _, bodyOnly := range []bool{false, true} {
		got := analyse(t, outparams.Options{BodyOnly: bodyOnly}, "example.com/gomod/outparams")
		tests := []struct {
			key    string
			out    bool
			opaque bool
			elems  bool
		}{
			{"StoreSwitch.v", true, false, false},
			{"Decode.v", true, bodyOnly, false}, // body-only: json's codec hooks are interface calls
			{"Wrap.v", true, bodyOnly, false},
			{"ReflectSet.v", true, false, false},
			{"MustPtr.v", true, false, false},
			{"TypeCheck.v", true, false, false},
			{"Print.a", false, true, false},
			{"Describe.v", false, false, false},
			{"Kinds.v", false, false, false},
			{"SliceSet.x", false, false, false},
			{"GuardedOff.v", false, false, false},
			{"GuardedOn.v", true, false, false},
			{"ScanAll.dest", true, false, false},
			{"Later.v", true, false, false},
			{"Boxed.v", true, false, false},
			{"Even.v", true, false, false},
			{"Odd.v", true, false, false},
			{"Touch.v", false, false, false},
			{"ViaIface.v", false, true, false},
			{"FillSlice.dest", false, false, true},
			{"Dec.Decode.v", true, false, false},
			{"Joined.v", true, false, false},
			{"Lenient.v", false, false, false},
			{"Enc.Encode.v", false, false, false},
			{"Sentinel.v", true, false, false},
			{"Wrapped.v", true, true, false}, // opaque: fmt.Errorf reads it through Formatter hooks
		}
		for _, tc := range tests {
			f, ok := got[syn+tc.key]
			if !ok {
				t.Errorf("bodyOnly=%v %s: no finding", bodyOnly, tc.key)
				continue
			}
			if f.Out != tc.out || f.Opaque != tc.opaque || f.Elems != tc.elems {
				t.Errorf("bodyOnly=%v %s: out=%v opaque=%v elems=%v (%s), want out=%v opaque=%v elems=%v",
					bodyOnly, tc.key, f.Out, f.Opaque, f.Elems, f.Evidence, tc.out, tc.opaque, tc.elems)
			}
			if f.Out && f.Source != "body" {
				t.Errorf("%s: source %q, want body", tc.key, f.Source)
			}
		}
	}
}

func TestPointerParams(t *testing.T) {
	got := analyse(t, outparams.Options{}, "example.com/gomod/outparams")
	for _, tc := range []struct {
		key             string
		writes, escapes bool
	}{
		{"IntVar.p", true, false},
		{"Keep.p", false, true},
		{"Read.p", false, false},
	} {
		f := got[syn+tc.key]
		if f.Kind != outparams.KindPtr || f.Writes != tc.writes || f.Escapes != tc.escapes || f.Out != (tc.writes || tc.escapes) {
			t.Errorf("%s: %+v, want writes=%v escapes=%v", tc.key, f, tc.writes, tc.escapes)
		}
	}
}

func TestOverrides(t *testing.T) {
	got := analyse(t, outparams.Options{Overrides: []string{syn + "Print.a", "-" + syn + "StoreSwitch.v"}}, "example.com/gomod/outparams")
	if f := got[syn+"Print.a"]; !f.Out || f.Source != "override" {
		t.Errorf("Print.a: %+v, want out by override", f)
	}
	if f := got[syn+"StoreSwitch.v"]; f.Out || !f.Body {
		t.Errorf("StoreSwitch.v: %+v, want removed by override (body evidence kept)", f)
	}
	// a caller of a removed entry still has its own body evidence
	if f := got[syn+"Dec.Decode.v"]; !f.Out {
		t.Errorf("Dec.Decode.v: %+v, want out", f)
	}
}

// TestStdlib checks the curated list against body analysis alone, and the
// readers that must stay out of it.
func TestStdlib(t *testing.T) {
	got := analyse(t, outparams.Options{BodyOnly: true},
		"encoding/json", "encoding/xml", "encoding/gob", "database/sql", "fmt", "encoding/binary",
		"encoding/asn1", "errors", "net/rpc", "flag", "sort", "text/template", "crypto/x509")
	if f := got["errors.As.target"]; !f.PtrCheck {
		t.Errorf("errors.As.target: %+v, want the pointer check (reflectlite, abi.Kind)", f)
	}
	for _, k := range outparams.Curated {
		f, ok := got[k]
		if !ok {
			t.Errorf("curated %s: not a candidate (renamed parameter?)", k)
			continue
		}
		bodyMiss := k == "net/rpc.Client.Call.reply" || k == "net/rpc.Client.Go.reply"
		if f.Body == bodyMiss {
			t.Errorf("curated %s: body=%v (%s), want %v", k, f.Body, f.Evidence, !bodyMiss)
		}
	}
	for _, k := range []string{
		"fmt.Println.a", "fmt.Sprintf.a", "encoding/json.Marshal.v", "encoding/xml.Marshal.v",
		"encoding/xml.Encoder.Encode.v", "text/template.Template.Execute.data", "sort.Slice.x",
		"crypto/x509.MarshalPKCS8PrivateKey.key", "database/sql.DB.Query.args", "encoding/binary.Write.data",
		"encoding/gob.Encoder.Encode.e",
	} {
		if f := got[k]; f.Key == "" || f.Out {
			t.Errorf("%s: %+v, want a candidate that is not out", k, f)
		}
	}
	if f := got["flag.IntVar.p"]; !f.Writes {
		t.Errorf("flag.IntVar.p: %+v, want written", f)
	}
}
