package chains_test

import (
	"fmt"
	"testing"

	"example.com/collection_chains/gen/chains"
)

var sizes = []int{100, 10_000, 100_000}

var sinkInt int
var sinkAny any

func bench(b *testing.B, name string, f func([]*chains.Book)) {
	for _, n := range sizes {
		books := chains.Books(n)
		b.Run(fmt.Sprintf("%s/n=%d", name, n), func(b *testing.B) {
			b.ReportAllocs()
			for b.Loop() {
				f(books)
			}
		})
	}
}

func BenchmarkChains(b *testing.B) {
	bench(b, "filterMap", func(xs []*chains.Book) { sinkAny = chains.FilterMap(xs) })
	bench(b, "mapFilter", func(xs []*chains.Book) { sinkAny = chains.MapFilter(xs) })
	bench(b, "fourStages", func(xs []*chains.Book) { sinkAny = chains.FourStages(xs) })
	bench(b, "filterMapSum", func(xs []*chains.Book) { sinkInt = chains.FilterMapSum(xs) })
	bench(b, "filterCount", func(xs []*chains.Book) { sinkInt = chains.FilterCount(xs) })
	bench(b, "mapReduce", func(xs []*chains.Book) { sinkInt = chains.MapReduce(xs) })
	bench(b, "filterFold", func(xs []*chains.Book) { sinkInt = chains.FilterFold(xs) })
	bench(b, "mapFirst", func(xs []*chains.Book) { sinkAny = chains.MapFirst(xs) })
	bench(b, "filterTake", func(xs []*chains.Book) { sinkAny = chains.FilterTake(xs) })
	bench(b, "filterSumOf", func(xs []*chains.Book) { sinkInt = chains.FilterSumOf(xs) })
	bench(b, "mapNotNullMap", func(xs []*chains.Book) { sinkAny = chains.MapNotNullMap(xs) })
	bench(b, "filterSortedMap", func(xs []*chains.Book) { sinkAny = chains.FilterSortedMap(xs) })
}
