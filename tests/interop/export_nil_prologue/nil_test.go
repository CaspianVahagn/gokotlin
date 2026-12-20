package nilprologue_test

import (
	"testing"

	"example.com/export_nil_prologue/gen/core"
)

// P-412 (Q903): Go passes nil for a non-null array, list, map or set parameter; Kotlin sees an empty one, not null, wherever the value reaches a nullable place.
func TestNilIsEmptyNotNull(t *testing.T) {
	if core.F(nil) {
		t.Error("F(nil): the ByteArray parameter is null in Kotlin")
	}
	if got := core.G(nil); got != "size 0" {
		t.Errorf("G(nil) = %q, want size 0", got)
	}
	s := core.NewStore()
	s.Keep(nil)
	if !s.Has() {
		t.Error("Keep(nil): the Set parameter was stored as null")
	}
	if s.ViaHidden(nil) {
		t.Error("ViaHidden(nil): the ByteArray parameter is null in Kotlin")
	}
}

// A parameter that never reaches a nullable place is used as it is (nil is an empty slice or map in Go and in the generated code).
func TestNilWhereHarmless(t *testing.T) {
	if got := core.Total(nil); got != 0 {
		t.Errorf("Total(nil) = %d", got)
	}
	if got := core.Count(nil); got != 0 {
		t.Errorf("Count(nil) = %d", got)
	}
}

func TestValuesPassThrough(t *testing.T) {
	if core.F([]int8{1}) || core.G([]int{1, 2}) != "size 2" || core.Total([]int{1, 2, 3}) != 6 || core.Count(map[string]int{"a": 1}) != 1 {
		t.Error("a non-nil argument changed")
	}
}
