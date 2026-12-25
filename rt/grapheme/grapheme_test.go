package grapheme

import (
	"fmt"
	"math/rand"
	"os"
	"os/exec"
	"slices"
	"strconv"
	"strings"
	"testing"
	"time"
	"unicode/utf8"

	"github.com/CaspianVahagn/gokotlin/rt"
)

func clustersOf(s string) []string { return slices.AppendSeq([]string{}, All(s)) }

// check compares every function with the clusters of s, which are want.
func check(t *testing.T, s string, want []string) {
	t.Helper()
	got := clustersOf(s)
	if !slices.Equal(got, want) {
		t.Fatalf("All(%+q) = %+q, want %+q", s, got, want)
	}
	if strings.Join(want, "") != s {
		t.Fatalf("%+q: the clusters %+q are not the text", s, want)
	}
	if got := Count(s); got != len(want) {
		t.Errorf("Count(%+q) = %d, want %d", s, got, len(want))
	}
	starts := []int{0}
	for _, c := range want {
		starts = append(starts, starts[len(starts)-1]+len(c))
	}
	for n := 0; n <= len(want)+1; n++ {
		at, back := starts[min(n, len(want))], starts[max(0, len(want)-n)]
		if Take(s, n) != s[:at] || Drop(s, n) != s[at:] {
			t.Errorf("%+q: Take(%d) = %+q, Drop = %+q", s, n, Take(s, n), Drop(s, n))
		}
		if TakeLast(s, n) != s[back:] || DropLast(s, n) != s[:back] {
			t.Errorf("%+q: TakeLast(%d) = %+q, DropLast = %+q", s, n, TakeLast(s, n), DropLast(s, n))
		}
	}
	for i := 0; i <= len(s); i++ {
		before, after := 0, len(s)
		for _, b := range starts {
			if b < i {
				before = b
			}
			if b > i {
				after = b
				break
			}
		}
		if got := BoundaryBefore(s, i); got != before {
			t.Errorf("BoundaryBefore(%+q, %d) = %d, want %d", s, i, got, before)
		}
		if got := BoundaryAfter(s, i); got != after {
			t.Errorf("BoundaryAfter(%+q, %d) = %d, want %d", s, i, got, after)
		}
	}
}

// The official test of Unicode, a line is `÷ 0020 × 0308 ÷ 0020 ÷	# comment`.
func TestUnicode(t *testing.T) {
	text, err := os.ReadFile("testdata/GraphemeBreakTest.txt")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.HasPrefix(string(text), "# GraphemeBreakTest-"+unicodeVersion+".txt") {
		t.Errorf("testdata is not of the version of tables.go, %s", unicodeVersion)
	}
	cases := 0
	for n, line := range strings.Split(string(text), "\n") {
		line, _, _ = strings.Cut(line, "#")
		if line = strings.TrimSpace(line); line == "" {
			continue
		}
		var want []string
		for _, cluster := range strings.Split(strings.Trim(line, "÷ "), "÷") {
			var sb strings.Builder
			for _, char := range strings.Split(cluster, "×") {
				r, err := strconv.ParseUint(strings.TrimSpace(char), 16, 32)
				if err != nil {
					t.Fatalf("line %d: %v", n+1, err)
				}
				sb.WriteRune(rune(r))
			}
			want = append(want, sb.String())
		}
		check(t, strings.Join(want, ""), want)
		cases++
	}
	if cases < 700 {
		t.Errorf("only %d cases read", cases)
	}
}

func TestClusters(t *testing.T) {
	for _, c := range [][]string{
		{},
		{"a"},
		{"a", "b", "c"},
		{"\u00e9", "t", "\u00e9"},
		{"e\u0301", "t", "e\u0301"},
		{"\u0301", "a"},
		{"\r\n", "\r", "\r\n", "\n", "\n"},
		{"a", "\r\n", "\u0301", "b"},
		// GB12, GB13: flags in pairs, and half a flag
		{"\U0001F1E9\U0001F1EA", "\U0001F1EB\U0001F1F7", "\U0001F1E9"},
		{"a", "\U0001F1E9\U0001F1EA\u0301", "\U0001F1E9"},
		{"\U0001F1E9\u0301", "\U0001F1EA\U0001F1E9", "\U0001F1EA"},
		// GB11: a family, a skin tone, a joiner that joins nothing
		{"\U0001F468\u200d\U0001F469\u200d\U0001F467\u200d\U0001F466", "!"},
		{"\U0001F44D\U0001F3FD", "\U0001F44D"},
		{"\U0001F468\U0001F3FD\u200d\U0001F469", "\U0001F468\u200d\u200d", "\U0001F469"},
		{"a\u200d", "\U0001F469"},
		{"\U0001F468\u200d", "a"},
		// GB9c: a conjunct, one with a nukta and a joiner, a non-joiner ends it
		{"\u0915\u094d\u0937\u093f"},
		{"\u0915\u093c\u094d\u200d\u0937", "\u0915"},
		{"\u0915\u094d\u200c", "\u0937"},
		{"\u0915\u0903\u094d", "\u0937"},
		{"a\u094d", "\u0937"},
		{"\u0915\u094d", "a"},
		// GB6 to GB8: Hangul in parts and as syllables
		{"\u1100\u1161\u11a8", "\u1100"},
		{"\uac00\u11a8", "\uac01\u11a8", "\uac00", "\uac00\u11a8\u11a8", "\u1161"},
		// GB9b
		{"\u0600\u0600a", "\u0600", "\n", "\u0600"},
		{"\u0600\U0001F1E9\U0001F1EA", "\U0001F1E9"},
		// a byte that is not valid UTF-8 is alone, U+FFFD is a character
		{"a", "\xc3", "b"},
		{"\xc3", "\u0301", "\xe2", "\x82", "a"},
		{"\ufffd\u0301"},
		{"\u0600", "\xff", "\r", "\xff", "\n"},
		{"\U0001F468\u200d", "\xf0", "\x9f", "\x91", "\U0001F469"},
	} {
		check(t, strings.Join(c, ""), c)
	}
}

// Texts of characters with rules between them: the functions that read from the end or from an index agree with the ones that read from the start.
func TestRandom(t *testing.T) {
	parts := []string{"a", "\r", "\n", "\u0301", "\U0001F3FD", "\u200c", "\u200d", "\u094d", "\u0915", "\u0937", "\u0903", "\u0600", "\U0001F468", "\u00a9",
		"\U0001F1E9", "\U0001F1EA", "\u1100", "\u1161", "\u11a8", "\uac00", "\uac01", "\ufffd", "\xc3", "\xe2\x82", "\xf0\x9f", "\x80", "\u00e9"}
	r := rand.New(rand.NewSource(1))
	for range 100_000 {
		var sb strings.Builder
		for range 1 + r.Intn(9) {
			sb.WriteString(parts[r.Intn(len(parts))])
		}
		s := sb.String()
		check(t, s, clustersOf(s))
		if t.Failed() {
			return
		}
	}
}

// mayJoin is derived from join: a pair of classes that it calls a sure break is one in every state that the first class can leave behind.
func TestMayJoin(t *testing.T) {
	behind := map[class]map[state]bool{}
	for a := other; a < hangulSyllable; a++ {
		behind[a] = map[state]bool{begin(a): true}
	}
	for changed := true; changed; {
		changed = false
		for a := other; a < hangulSyllable; a++ {
			for at := range behind[a] {
				for b := other; b < hangulSyllable; b++ {
					if after, joined := join(at, b); joined && !behind[b][after] {
						behind[b][after], changed = true, true
					}
				}
			}
		}
	}
	for a := other; a < hangulSyllable; a++ {
		for b := other; b < hangulSyllable; b++ {
			want := false
			for at := range behind[a] {
				_, joined := join(at, b)
				want = want || joined
			}
			if got := mayJoin(a, b); got != want {
				t.Errorf("mayJoin(%d, %d) = %t, want %t", a, b, got, want)
			}
		}
	}
}

func TestEarlyStop(t *testing.T) {
	n := 0
	for g := range All("abc") {
		n++
		if g == "b" {
			break
		}
	}
	if n != 2 {
		t.Errorf("%d clusters before the break, want 2", n)
	}
}

// The clusters are parts of the text.
func TestNoCopy(t *testing.T) {
	s := strings.Repeat("e\u0301\U0001F1E9\U0001F1EA", 100)
	if n := testing.AllocsPerRun(10, func() {
		for g := range All(s) {
			_ = g
		}
		_ = TakeLast(DropLast(Take(Drop(s, 3), 50), 3), 9)
	}); n != 0 {
		t.Errorf("%v allocations, want none", n)
	}
}

// Every function is linear in the length of one cluster and of a run of flags.
func TestLongClusters(t *testing.T) {
	const n = 300_000
	start := time.Now()
	for _, s := range []string{
		"e" + strings.Repeat("\u0301", n),
		strings.Repeat("\U0001F1E9", n),
		strings.Repeat("\U0001F468\u200d", n),
		strings.Repeat("\u0915\u094d", n),
		strings.Repeat("\u0600", n),
		strings.Repeat("\u0301", n),
	} {
		count := Count(s)
		if len(TakeLast(s, 1))+len(DropLast(s, 1)) != len(s) || TakeLast(s, count) != s || DropLast(s, count/2+1) == s ||
			BoundaryBefore(s, len(s)) != len(DropLast(s, 1)) || BoundaryAfter(s, 0) != len(Take(s, 1)) {
			t.Errorf("%+q...: wrong", s[:8])
		}
	}
	if d := time.Since(start); d > 20*time.Second {
		t.Errorf("took %v", d)
	}
}

func TestErrors(t *testing.T) {
	message := func(f func()) (text string) {
		defer func() { text = fmt.Sprint(rt.ToThrowable(recover())) }()
		f()
		return "no panic"
	}
	for name, f := range map[string]func(){
		"Take": func() { Take("", -1) }, "Drop": func() { Drop("a", -1) }, "TakeLast": func() { TakeLast("a", -1) }, "DropLast": func() { DropLast("a", -1) },
	} {
		if got := message(f); !strings.Contains(got, "Requested character count -1 is less than zero.") {
			t.Errorf("%s(-1): %s", name, got)
		}
	}
	for name, f := range map[string]func(){
		"-1": func() { BoundaryBefore("a", -1) }, "2": func() { BoundaryBefore("a", 2) },
	} {
		if got := message(f); !strings.Contains(got, "Index "+name+" out of bounds for length 1") {
			t.Errorf("BoundaryBefore(%s): %s", name, got)
		}
	}
	for name, f := range map[string]func(){
		"-1": func() { BoundaryAfter("a", -1) }, "2": func() { BoundaryAfter("a", 2) },
	} {
		if got := message(f); !strings.Contains(got, "Index "+name+" out of bounds for length 1") {
			t.Errorf("BoundaryAfter(%s): %s", name, got)
		}
	}
}

func TestClassOf(t *testing.T) {
	for r, want := range map[rune]class{
		0: control, 'a': other, 0xAD: control, 0x2FF: other, 0x300: extend, 0x36F: extend, 0x370: other, 0xABFF: other, 0xAC00: hangulLV, 0xAC01: hangulLVT,
		0xD7A3: hangulLVT, 0xD7A4: other, utf8.RuneError: other, 0xE01EF: extend, 0xE01F0: control, 0xE1000: other, utf8.MaxRune: other,
	} {
		if got := classOf(r); got != want {
			t.Errorf("classOf(%U) = %d, want %d", r, got, want)
		}
	}
	if !slices.IsSorted(classStarts[:]) || classStarts[0]>>8 != 0 {
		t.Error("classStarts is not sorted from 0")
	}
}

// ADR-0061, "no use, no cost": Go links what is imported, so no other package of rt may import this one, directly or not.
func TestNoOtherPackageImportsTheTables(t *testing.T) {
	const own = "github.com/CaspianVahagn/gokotlin/rt/grapheme"
	out, err := exec.Command("go", "list", "-f", `{{.ImportPath}}:{{range .Deps}} {{.}}{{end}}`, "github.com/CaspianVahagn/gokotlin/rt/...").CombinedOutput()
	if err != nil {
		t.Fatalf("go list: %v\n%s", err, out)
	}
	packages := 0
	for line := range strings.Lines(string(out)) {
		path, deps, ok := strings.Cut(line, ":")
		if !ok || path == own {
			continue
		}
		packages++
		if slices.Contains(strings.Fields(deps), own) {
			t.Errorf("%s imports %s: every program that uses it would carry the Unicode tables", path, own)
		}
	}
	if packages < 3 {
		t.Errorf("only %d other packages found:\n%s", packages, out)
	}
}

func BenchmarkCount(b *testing.B) {
	for _, c := range []struct{ name, text string }{
		{"ascii", "The quick brown fox jumps over the lazy dog.\n"},
		{"german", "Größe, Übermut und müßige Füße in Köln. "},
		{"russian", "Съешь же ещё этих мягких французских булок. "},
		{"chinese", "我能吞下玻璃而不伤身体。"},
		{"korean", "키스의 고유조건은 입술끼리 만나야 하고 "},
		{"hindi", "ऋषियों को सताने वाले दुष्ट राक्षसों के राजा "},
		{"emoji", "\U0001F468\u200d\U0001F469\u200d\U0001F467\u200d\U0001F466\U0001F1E9\U0001F1EA\U0001F44D\U0001F3FD\U0001F600"},
	} {
		text := strings.Repeat(c.text, 200)
		b.Run(c.name, func(b *testing.B) {
			b.SetBytes(int64(len(text)))
			for b.Loop() {
				Count(text)
			}
		})
	}
}
