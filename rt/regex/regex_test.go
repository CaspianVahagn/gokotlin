package regex

import (
	"os"
	"slices"
	"strings"
	"testing"
)

func TestProblem(t *testing.T) {
	table, err := os.ReadFile("testdata/patterns.tsv")
	if err != nil {
		t.Fatal(err)
	}
	for line := range strings.Lines(string(table)) {
		pattern, want, _ := strings.Cut(strings.TrimSuffix(line, "\n"), "\t")
		got := problem(pattern)
		if (want == "") != (got == "") || !strings.Contains(got, want) {
			t.Errorf("problem(%q) = %q, want %q", pattern, got, want)
		}
		if want == "" {
			New(pattern)
		}
	}
}

func TestMatchesAreFoundOnDemand(t *testing.T) {
	text := strings.Repeat("a1 ", 30)
	var values []string
	for m := New(`[0-9]`).Find(text); m != nil; m = m.Next() {
		values = append(values, m.Value())
	}
	var all []string
	for m := range New(`[0-9]`).FindAll(text) {
		all = append(all, m.Value())
	}
	if len(values) != 30 || !slices.Equal(values, all) {
		t.Errorf("Next gave %d matches, FindAll %d", len(values), len(all))
	}
}

func TestReplaceAndSplit(t *testing.T) {
	tests := []struct{ got, want string }{
		{Replace("ab12", New(`([a-z]+)([0-9]+)`), `$2\$$1$0`), "12$abab12"},
		{Replace("ab", New(`(?<k>a)`), `${k}x$19`[:5]), "axb"},
		{ReplaceFirst("a1a2", New(`a`), "b"), "b1a2"},
		{Replace("x", New(`y`), `$`), "x"},
		{ReplaceBy("a1b2", New(`[0-9]`), func(m *MatchResult) string { return "$" + m.Value() }), "a$1b$2"},
		{strings.Join(Split("a1b2c", New(`[0-9]`), 0), "|"), "a|b|c"},
		{strings.Join(Split("abc", New(``), 0), "|"), "|a|b|c|"},
		{strings.Join(Split("a1b2c", New(`[0-9]`), 2), "|"), "a|b2c"},
		{Replace("a.b", New(".", RegexOptionLiteral), "-"), "a-b"},
	}
	for _, tt := range tests {
		if tt.got != tt.want {
			t.Errorf("got %q, want %q", tt.got, tt.want)
		}
	}
}

func TestConstantIsCompiledOnce(t *testing.T) {
	if a, b := Constant("a+"), Constant("a+"); a == b || a.compiled != b.compiled || a.compiled == Constant("a+", RegexOptionIgnoreCase).compiled {
		t.Error("the cache of constant patterns")
	}
}
