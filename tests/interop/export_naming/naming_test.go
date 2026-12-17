package naming_test

import (
	"testing"

	"example.com/export_naming/gen/api"
	"example.com/export_naming/gen/core"
)

// A Go consumer names every exported Go name of the Kotlin library: the names are the ones @GoName chose, so they compile and mean what they say.
func TestExportedNames(t *testing.T) {
	if got := core.ShowInt(1); got != "n:1" {
		t.Errorf("ShowInt = %q", got)
	}
	if got := core.Show("a"); got != "s:a" {
		t.Errorf("Show = %q", got)
	}
	if got := core.ParseUser("abc", true); got != 6 {
		t.Errorf("ParseUser = %d", got)
	}
	c := core.StartCounter()
	if c.Bump() != 11 || c.Value != 11 {
		t.Errorf("Counter: Bump / Value = %d", c.Value)
	}
	core.Tally += 5
	if core.Tally != 5 {
		t.Errorf("Tally = %d", core.Tally)
	}
	if got := core.NewPt(3, 4).Sum() + core.NewPtOnAxis(5).Sum(); got != 12 {
		t.Errorf("Pt = %d", got)
	}
	if got := core.String_shout("hi"); got != "HI!" {
		t.Errorf("String_shout = %q", got)
	}
	if got := core.Whisper("HI"); got != "hi" {
		t.Errorf("Whisper = %q", got)
	}
	b := core.NewBox(2)
	if got := core.Box_map(b, func(i int) int { return i * 2 }).Item; got != 4 {
		t.Errorf("Box_map = %d", got)
	}
	if got := core.Apply(b, func(i int) int { return i + 1 }); got != 3 {
		t.Errorf("Apply = %d", got)
	}
	if core.ColorGreen == core.ColorRed || len(core.ColorEntries) != 2 {
		t.Errorf("Color: %v", core.ColorEntries)
	}
	if got := core.Registry.Size(); got != 2 {
		t.Errorf("Registry.Size = %d", got)
	}
	// `internal` is an exported Go name (documented, outside the stability promise)
	if got := core.Hidden(); got != 42 {
		t.Errorf("Hidden = %d", got)
	}
}

// A Go type implements a Kotlin interface through its exported method names.
type dog struct{}

func (dog) Name() string { return "dog" }

// IsNamed_ is the marker of the Kotlin interface (P-354).
func (dog) IsNamed_() {}

var _ core.Named = dog{}

// The Kotlin package `api` calls the renamed and the internal declarations of `core`: the names agree at every reference.
func TestAnotherKotlinPackage(t *testing.T) {
	core.Tally = 0
	want := "n:1,s:a,6,11,2,7,5,HI!,hi,4,3,GREEN,2,42"
	if got := api.Describe(); got != want {
		t.Errorf("Describe = %q, want %q", got, want)
	}
}
