package rt

import (
	"fmt"
	"iter"
	"maps"
	"slices"
	"strings"
	"testing"
)

// naturals is the infinite sequence 1, 2, 3, ... and records how many elements were asked for.
func naturals(asked *int) iter.Seq[int] {
	return func(yield func(int) bool) {
		for i := 1; ; i++ {
			*asked++
			if !yield(i) {
				return
			}
		}
	}
}

func TestSeqOperators(t *testing.T) {
	xs := slices.Values([]int{1, 2, 3, 4, 5, 6})
	even := func(n int) bool { return n%2 == 0 }
	tests := []struct {
		name string
		got  []int
		want []int
	}{
		{"map", SeqToList(SeqMap(xs, func(n int) int { return n * n })), []int{1, 4, 9, 16, 25, 36}},
		{"mapIndexed", SeqToList(SeqMapIndexed(xs, func(i, n int) int { return i * n })), []int{0, 2, 6, 12, 20, 30}},
		{"filter", SeqToList(SeqFilter(xs, even)), []int{2, 4, 6}},
		{"filterNot", SeqToList(SeqFilterNot(xs, even)), []int{1, 3, 5}},
		{"take", SeqToList(SeqTake(xs, 2)), []int{1, 2}},
		{"take more than there is", SeqToList(SeqTake(xs, 10)), []int{1, 2, 3, 4, 5, 6}},
		{"take zero", SeqToList(SeqTake(xs, 0)), []int{}},
		{"drop", SeqToList(SeqDrop(xs, 4)), []int{5, 6}},
		{"drop all", SeqToList(SeqDrop(xs, 9)), []int{}},
		{"takeWhile", SeqToList(SeqTakeWhile(xs, func(n int) bool { return n < 4 })), []int{1, 2, 3}},
		{"dropWhile", SeqToList(SeqDropWhile(xs, func(n int) bool { return n < 4 })), []int{4, 5, 6}},
		{"dropWhile keeps later matches", SeqToList(SeqDropWhile(slices.Values([]int{1, 5, 1}), func(n int) bool { return n < 3 })), []int{5, 1}},
		{"flatMap", SeqToList(SeqFlatMap(SeqTake(xs, 3), func(n int) iter.Seq[int] { return SeqTake(xs, n) })), []int{1, 1, 2, 1, 2, 3}},
		{"empty", SeqToList(SeqEmpty[int]()), []int{}},
		{"range", SeqToList(SeqRange(2, 5)), []int{2, 3, 4, 5}},
		{"empty range", SeqToList(SeqRange(5, 2)), []int{}},
		{"range until", SeqToList(SeqRangeUntil(2, 5)), []int{2, 3, 4}},
		{"set", func() []int {
			l := SeqToList(SeqOfSet(map[int]struct{}{3: {}, 1: {}, 2: {}}))
			slices.Sort(l)
			return l
		}(), []int{1, 2, 3}},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if !slices.Equal(tc.got, tc.want) || tc.got == nil {
				t.Errorf("got %v, want %v", tc.got, tc.want)
			}
		})
	}
}

func TestSeqNever(t *testing.T) {
	walks := 0
	s := SeqNever[string](func(func(struct{}) bool) { walks++ })
	if walks != 0 {
		t.Fatal("the sequence was walked before anyone asked for it")
	}
	if got := SeqToList(s); len(got) != 0 || walks != 1 {
		t.Errorf("got %v after %d walks, want none after 1", got, walks)
	}
}

func TestSeqLaziness(t *testing.T) {
	var log []string
	asked := 0
	s := SeqOnEach(SeqMap(naturals(&asked), func(n int) int { log = append(log, "map"+string(rune('0'+n))); return n * 10 }),
		func(n int) { log = append(log, "each"+string(rune('0'+n/10))) })
	if len(log) != 0 || asked != 0 {
		t.Fatalf("building the chain ran something: %v %d", log, asked)
	}
	got := SeqToList(SeqTake(s, 2))
	if !slices.Equal(got, []int{10, 20}) {
		t.Fatalf("got %v", got)
	}
	// the elements pass through the whole chain one at a time, and the source is not asked for a third one
	if want := "map1 each1 map2 each2"; strings.Join(log, " ") != want || asked != 2 {
		t.Errorf("log %q, asked %d; want %q, 2", strings.Join(log, " "), asked, want)
	}
}

func TestSeqRangeDoesNotWrap(t *testing.T) {
	const max = int64(1<<63 - 1)
	got := SeqToList(SeqRange(max-1, max))
	if !slices.Equal(got, []int64{max - 1, max}) {
		t.Errorf("got %v", got)
	}
}

func TestSeqSortedBy(t *testing.T) {
	words := slices.Values([]string{"bb", "a", "ccc", "dd"})
	got := SeqToList(SeqSortedBy(words, func(w string) int { return len(w) }))
	if !slices.Equal(got, []string{"a", "bb", "dd", "ccc"}) { // stable: bb before dd
		t.Errorf("got %v", got)
	}
	if got := SeqToList(SeqSortedBy(SeqEmpty[string](), func(w string) int { return len(w) })); got == nil || len(got) != 0 {
		t.Errorf("got %v", got)
	}
}

func TestSeqZip(t *testing.T) {
	a := slices.Values([]int{1, 2, 3})
	b := slices.Values([]string{"x", "y"})
	pairs := SeqToList(SeqZip(a, b))
	if len(pairs) != 2 || *pairs[0] != (Pair[int, string]{1, "x"}) || *pairs[1] != (Pair[int, string]{2, "y"}) {
		t.Errorf("got %v", pairs)
	}
	sums := SeqToList(SeqZipWith(a, slices.Values([]int{10, 20, 30, 40}), func(x, y int) int { return x + y }))
	if !slices.Equal(sums, []int{11, 22, 33}) {
		t.Errorf("got %v", sums)
	}
}

func TestSeqChunked(t *testing.T) {
	xs := slices.Values([]int{1, 2, 3, 4, 5})
	got := SeqToList(SeqChunked(xs, 2))
	if len(got) != 3 || !slices.Equal(got[0], []int{1, 2}) || !slices.Equal(got[2], []int{5}) {
		t.Errorf("got %v", got)
	}
	if got := SeqToList(SeqChunked(SeqEmpty[int](), 3)); len(got) != 0 {
		t.Errorf("got %v", got)
	}
}

func TestSeqIndexedAndFlatten(t *testing.T) {
	var is []int
	var vs []string
	for i, v := range SeqIndexed(slices.Values([]string{"a", "b"})) {
		is, vs = append(is, i), append(vs, v)
	}
	if !slices.Equal(is, []int{0, 1}) || !slices.Equal(vs, []string{"a", "b"}) {
		t.Errorf("got %v %v", is, vs)
	}
	nested := slices.Values([]iter.Seq[int]{slices.Values([]int{1, 2}), SeqEmpty[int](), slices.Values([]int{3})})
	if got := SeqToList(SeqFlatten(nested)); !slices.Equal(got, []int{1, 2, 3}) {
		t.Errorf("got %v", got)
	}
}

func TestSeqOfIterable(t *testing.T) {
	got := SeqToList(SeqOfIterable[int](SliceIterable[int]([]int{4, 5})))
	if !slices.Equal(got, []int{4, 5}) {
		t.Errorf("got %v", got)
	}
	m := SeqToList(SeqOfMap(map[string]int{"a": 1}))
	if len(m) != 1 || m[0] != (Entry[string, int]{"a", 1}) {
		t.Errorf("got %v", m)
	}
}

func TestSeqRequirements(t *testing.T) {
	xs := slices.Values([]int{1})
	tests := []struct {
		name string
		f    func()
		want string
	}{
		{"take", func() { SeqTake(xs, -1) }, "Requested element count -1 is less than zero."},
		{"drop", func() { SeqDrop(xs, -2) }, "Requested element count -2 is less than zero."},
		{"chunked", func() { SeqChunked(xs, 0) }, "size 0 must be greater than zero."},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			err := TryErr(tc.f)
			e, ok := err.(IllegalArgumentException)
			if !ok || e.Message() == nil || *e.Message() != tc.want {
				t.Errorf("got %v, want IllegalArgumentException %q", err, tc.want)
			}
		})
	}
}

func TestSeq2Pairs(t *testing.T) {
	tests := []struct {
		name  string
		in    map[string]int
		stopN int // stop after this many pairs, 0 = run to the end
		want  []string
	}{
		{"all", map[string]int{"a": 1, "b": 2}, 0, []string{"a=1", "b=2"}},
		{"empty", map[string]int{}, 0, nil},
		{"stop early", map[string]int{"a": 1, "b": 2, "c": 3}, 1, []string{"a=1"}},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			keys := slices.Sorted(maps.Keys(tt.in))
			src := func(yield func(string, int) bool) {
				for _, k := range keys {
					if !yield(k, tt.in[k]) {
						return
					}
				}
			}
			var got []string
			for p := range Seq2ToPairs(src) {
				got = append(got, fmt.Sprintf("%s=%d", p.First, p.Second))
				if tt.stopN > 0 && len(got) == tt.stopN {
					break
				}
			}
			if !slices.Equal(got, tt.want) {
				t.Errorf("pairs = %v, want %v", got, tt.want)
			}
			// the round trip is the original iterator
			var back []string
			for k, v := range PairsToSeq2(Seq2ToPairs(iter.Seq2[string, int](src))) {
				back = append(back, fmt.Sprintf("%s=%d", k, v))
				if tt.stopN > 0 && len(back) == tt.stopN {
					break
				}
			}
			if !slices.Equal(back, tt.want) {
				t.Errorf("round trip = %v, want %v", back, tt.want)
			}
		})
	}
	var nilSeq iter.Seq2[int, int]
	if Seq2ToPairs(nilSeq) != nil || PairsToSeq2[int, int](nil) != nil {
		t.Error("a nil iterator must stay nil")
	}
}

func TestSeq2PairsPanicPasses(t *testing.T) {
	src := func(yield func(int, int) bool) { yield(1, 2); panic("boom") }
	defer func() {
		if r := recover(); r != "boom" {
			t.Errorf("recovered %v, want boom", r)
		}
	}()
	for range Seq2ToPairs(src) {
	}
}

func TestSeqPtrsAndDerefs(t *testing.T) {
	type pt struct{ X int }
	src := slices.Values([]pt{{1}, {2}, {3}})
	var got []int
	for p := range SeqPtrs(src) {
		got = append(got, p.X)
		if p.X == 2 {
			break
		}
	}
	if !slices.Equal(got, []int{1, 2}) {
		t.Errorf("SeqPtrs: %v", got)
	}
	back := slices.Collect(SeqDerefs(SeqPtrs(src)))
	if !slices.Equal(back, []pt{{1}, {2}, {3}}) {
		t.Errorf("SeqDerefs: %v", back)
	}
	if SeqPtrs[pt](nil) != nil || SeqDerefs[pt](nil) != nil {
		t.Error("a nil iterator stays nil")
	}
	zero := slices.Collect(SeqDerefs(slices.Values([]*pt{nil})))
	if len(zero) != 1 || zero[0].X != 0 {
		t.Errorf("nil element: %v", zero)
	}
}

func TestSeqBytes(t *testing.T) {
	src := slices.Values([][]byte{[]byte("ab"), []byte("c")})
	got := slices.Collect(SeqInt8s(src))
	if len(got) != 2 || got[0][1] != 'b' {
		t.Errorf("SeqInt8s: %v", got)
	}
	back := slices.Collect(SeqBytes(SeqInt8s(src)))
	if string(back[0]) != "ab" || string(back[1]) != "c" {
		t.Errorf("SeqBytes: %q", back)
	}
}

func TestSeqWithIndex(t *testing.T) {
	s := SeqWithIndex(slices.Values([]string{"a", "b"}))
	want := []IndexedValue[string]{{Index: 0, Value: "a"}, {Index: 1, Value: "b"}}
	for range 2 { // the second iteration counts from 0 again
		if got := SeqToList(s); !slices.Equal(got, want) {
			t.Errorf("got %v, want %v", got, want)
		}
	}
	if got := SeqToList(SeqWithIndex(SeqEmpty[int]())); len(got) != 0 {
		t.Errorf("got %v for the empty sequence", got)
	}
	for v := range s { // leaving the loop stops the source
		if v.Index != 0 {
			t.Errorf("got %v", v)
		}
		break
	}
}

// P-505: `sequence(block)` of a block that is a value: it runs again for each iteration and stops where the consumer stops.
func TestSeqOfBlock(t *testing.T) {
	calls := 0
	s := SeqOfBlock(func(yield func(int) bool) bool {
		for i := 0; ; i++ {
			calls++
			if !yield(i) {
				return false
			}
		}
	})
	for range 2 {
		calls = 0
		if got := SeqToList(SeqTake(s, 3)); !slices.Equal(got, []int{0, 1, 2}) || calls != 3 {
			t.Errorf("got %v after %d calls of yield", got, calls)
		}
	}
	if got := SeqToList(SeqOfBlock(func(yield func(int) bool) bool { return yield(1) })); !slices.Equal(got, []int{1}) {
		t.Errorf("got %v", got)
	}
}
