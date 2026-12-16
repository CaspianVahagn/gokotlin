package after

import "testing"

var sinkOpt OptSegment

// Q812: Segment? as a value with a flag instead of the box *Segment.
func TestFindOptAllocs(t *testing.T) {
	segs := *Lines(source())
	run := func() { sinkOpt = FindOpt(segs, 13) }
	run()
	if !sinkOpt.Ok || sinkOpt.V.Len() != 13 {
		t.Fatalf("FindOpt = %v", sinkOpt)
	}
	t.Logf("%-40s %6.0f allocs/op", "FindOpt hit (value + flag)", testing.AllocsPerRun(200, run))
}
