package before

import (
	"strings"
	"testing"
)

// 64 lines, every fourth one blank (BlockParser.open returns null there), trailing spaces to trim.
func source() []int8 {
	var b strings.Builder
	for i := 0; i < 64; i++ {
		if i%4 == 3 {
			b.WriteString("\n")
		} else {
			b.WriteString("some words  \n")
		}
	}
	s := b.String()
	out := make([]int8, len(s))
	for i := range s {
		out[i] = int8(s[i])
	}
	return out
}

var sinkInt int
var sinkAny any

type workload struct {
	name string
	run  func()
}

func workloads() []workload {
	src := source()
	segs := *Lines(src)
	texts := *TextRuns(64)
	bp := NewParagraphParser(NewParagraph(0))
	opened := &[]*Block{}
	return []workload{
		{"Lines+TrimmedLength (64 lines)", func() { sinkInt = TrimmedLength(src, *Lines(src)) }},
		{"Find hit (Segment?)", func() { sinkAny = Find(segs, 13) }},
		{"TextRuns(64) (2 merges each)", func() { sinkAny = TextRuns(64) }},
		{"TotalSize, inlined call (64 texts)", func() { sinkInt = TotalSize(texts, src) }},
		{"TotalSize, noinline call (64 texts)", func() { sinkInt = TotalSizeNoInline(texts, src) }},
		{"OpenBlocks (64 lines, 48 opened)", func() { *opened = (*opened)[:0]; sinkInt = OpenBlocks(segs, src, bp, opened) }},
		{"Rows(64) (time.Time field)", func() { sinkAny = Rows(64) }},
	}
}

// The results are the same in both variants.
func TestSameResults(t *testing.T) {
	src := source()
	segs := *Lines(src)
	if got := TrimmedLength(src, segs); got != 640 {
		t.Fatalf("TrimmedLength = %d", got)
	}
	if f := Find(segs, 13); f == nil || f.Len() != 13 {
		t.Fatalf("Find = %v", f)
	}
	if Find(segs, 1) != nil {
		t.Fatal("Find(1) != nil")
	}
	texts := *TextRuns(64)
	if got := TotalSize(texts, src); got != 64*5 {
		t.Fatalf("TotalSize = %d", got)
	}
	if got := TotalSizeNoInline(texts, src); got != 64*5 {
		t.Fatalf("TotalSizeNoInline = %d", got)
	}
	opened := &[]*Block{}
	if got := OpenBlocks(segs, src, NewParagraphParser(NewParagraph(0)), opened); got != 96 || len(*opened) != 48 {
		t.Fatalf("OpenBlocks = %d, %d", got, len(*opened))
	}
	if got := (*Rows(3))[2].CreatedAt.Unix(); got != 1700000002 {
		t.Fatalf("Rows = %d", got)
	}
}

// go test -run TestAllocTable -v: allocations per call of each workload (testing.AllocsPerRun, after a warm-up).
func TestAllocTable(t *testing.T) {
	for _, w := range workloads() {
		w.run()
		t.Logf("%-40s %6.0f allocs/op", w.name, testing.AllocsPerRun(200, w.run))
	}
}

func BenchmarkWorkloads(b *testing.B) {
	for _, w := range workloads() {
		b.Run(strings.ReplaceAll(w.name, " ", "_"), func(b *testing.B) {
			b.ReportAllocs()
			for i := 0; i < b.N; i++ {
				w.run()
			}
		})
	}
}
