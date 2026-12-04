package export_api_test

import (
	"testing"

	"example.com/export_api/gen/geom"
	"example.com/export_api/gen/util"
)

// The surface itself is pinned by api.txt (checked by the runner after the build); this test only proves that the names exist and work.
func TestSurface(t *testing.T) {
	c := geom.NewCircle(2)
	var s geom.Shape = c
	if s.Area() != 12 || c.Radius != 2 || c.Grow(1).Radius != 3 {
		t.Fatalf("circle %v", c)
	}
	if geom.Distance(geom.NewPoint(1, 2), geom.NewPoint(0, 0)) != 3 {
		t.Fatal("distance")
	}
	if geom.FirstOr([]string{}, "d") != "d" || geom.MAX_SIDES != 12 {
		t.Fatal("firstOr")
	}
	ctr := geom.NewCounter()
	ctr.Inc()
	if util.ResetAll(ctr) != 0 {
		t.Fatal("resetAll")
	}
	if util.NewDog("rex").Sound() != "woof" {
		t.Fatal("dog")
	}
}
