package chains_test

import (
	"flag"
	"fmt"
	"os"
	"strings"
	"testing"

	"example.com/collection_chains/gen/chains"
)

var update = flag.Bool("update", false, "rewrite testdata/expected.txt")

// The results of every chain for each size, compared with the baseline, so a faster version must compute the same values.
func TestResults(t *testing.T) {
	var b strings.Builder
	for _, n := range sizes {
		xs := chains.Books(n)
		first := chains.MapFirst(xs)
		firstText := "nil"
		if first != nil {
			firstText = fmt.Sprint(*first)
		}
		fmt.Fprintf(&b, "n=%d filterMap=%d/%v mapFilter=%d fourStages=%d filterMapSum=%d filterCount=%d mapReduce=%d filterFold=%d mapFirst=%s filterTake=%d filterSumOf=%d mapNotNullMap=%d filterSortedMap=%v\n",
			n, len(chains.FilterMap(xs)), chains.FilterMap(xs)[:3], sum(chains.MapFilter(xs)), sum(chains.FourStages(xs)), chains.FilterMapSum(xs),
			chains.FilterCount(xs), chains.MapReduce(xs), chains.FilterFold(xs), firstText, len(chains.FilterTake(xs)),
			chains.FilterSumOf(xs), sum(chains.MapNotNullMap(xs)), chains.FilterSortedMap(xs)[:3])
	}
	if *update {
		os.MkdirAll("testdata", 0o755)
		os.WriteFile("testdata/expected.txt", []byte(b.String()), 0o644)
		return
	}
	want, err := os.ReadFile("testdata/expected.txt")
	if err != nil {
		t.Fatal(err)
	}
	if b.String() != string(want) {
		t.Fatalf("results differ from the baseline:\ngot\n%swant\n%s", b.String(), want)
	}
}

func sum(xs []int) int {
	s := 0
	for _, x := range xs {
		s += x
	}
	return s
}
