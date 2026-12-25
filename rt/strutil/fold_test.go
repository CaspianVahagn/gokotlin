package strutil

import (
	"slices"
	"testing"
	"unicode/utf8"
)

func TestIgnoreCase(t *testing.T) {
	const kelvin = "\u212A"
	for _, c := range []struct {
		s, sub       string
		first, last  int
		prefix, suf  bool
		equal        bool
		replaced     string
		commonPrefix string
	}{
		{"ABC", "abc", 0, 0, true, true, true, "-", "ABC"},
		{"abcAbC", "b", 1, 4, false, false, false, "a-cA-C", ""},
		{kelvin + "m", "k", 0, 0, true, false, false, "-m", kelvin},
		{"\u00c9t\u00e9", "\u00e9", 0, 3, true, true, false, "-t-", "\u00c9"},
		{"a\xc3b", "\xc3", 1, 1, false, false, false, "a-b", ""},
		{"a\xc3b", "\ufffd", -1, -1, false, false, false, "a\xc3b", ""},
		{"abc", "", 0, 2, true, true, false, "-a-b-c-", ""},
		{"", "a", -1, -1, false, false, false, "", ""},
	} {
		check := func(name string, got, want any) {
			if got != want {
				t.Errorf("%s(%q, %q) = %v, want %v", name, c.s, c.sub, got, want)
			}
		}
		check("index", IndexIgnoreCase(c.s, c.sub), c.first)
		check("lastIndex", LastIndexIgnoreCase(c.s, c.sub), c.last)
		check("contains", ContainsIgnoreCase(c.s, c.sub), c.first >= 0)
		check("prefix", HasPrefixIgnoreCase(c.s, c.sub), c.prefix)
		check("suffix", HasSuffixIgnoreCase(c.s, c.sub), c.suf)
		check("equal", EqualIgnoreCase(c.s, c.sub), c.equal)
		check("replace", ReplaceIgnoreCase(c.s, c.sub, "-"), c.replaced)
		check("commonPrefix", CommonPrefix(c.s, c.sub, true), c.commonPrefix)
	}
	if got := CommonSuffix("x\u00e9", "y\u00c9", true); got != "\u00e9" {
		t.Errorf("CommonSuffix = %q", got)
	}
	if got := CommonPrefix("\u00e9", "\u00e8", false); got != "" || !utf8.ValidString(got) {
		t.Errorf("CommonPrefix cuts a character: %q", got)
	}
}

func TestSplitWith(t *testing.T) {
	for _, c := range []struct {
		s          string
		delimiters []string
		fold       bool
		limit      int
		want       []string
	}{
		{"a,b,c", []string{","}, false, 0, []string{"a", "b", "c"}},
		{"a,b,c", []string{","}, false, 2, []string{"a", "b,c"}},
		{"a,b,c", []string{","}, false, 1, []string{"a,b,c"}},
		{"aXbxc", []string{"x"}, true, 0, []string{"a", "b", "c"}},
		{"a;b,c", []string{",", ";"}, false, 2, []string{"a", "b,c"}},
		{"", []string{","}, true, 0, []string{""}},
		{"ab", []string{""}, false, 0, []string{"a", "b"}},
		{"ab", []string{"", "b"}, false, 0, []string{"a", ""}},
	} {
		if got := SplitWith(c.s, c.delimiters, c.fold, c.limit); !slices.Equal(got, c.want) {
			t.Errorf("SplitWith(%q, %q, %v, %d) = %q, want %q", c.s, c.delimiters, c.fold, c.limit, got, c.want)
		}
		if len(c.delimiters) == 1 && !c.fold {
			if got := SplitLimit(c.s, c.delimiters[0], c.limit); !slices.Equal(got, c.want) {
				t.Errorf("SplitLimit(%q, %q, %d) = %q, want %q", c.s, c.delimiters[0], c.limit, got, c.want)
			}
		}
	}
	for name, f := range map[string]func(){
		"limit":   func() { SplitLimit("a", ",", -1) },
		"removed": func() { RemoveRange("abc", 2, 1) },
		"byte":    func() { ParseInt8("300", 10) },
		"uint":    func() { ParseUint("4294967296") },
		"strict":  func() { ParseBoolStrict("yes") },
	} {
		if !panics(f) {
			t.Errorf("%s does not panic", name)
		}
	}
}

func FuzzSplitWith(f *testing.F) {
	f.Add("a,b;c", ",", 2)
	f.Add("a\xc3b", "\xc3", 0)
	f.Fuzz(func(t *testing.T, s, d string, limit int) {
		if d == "" || limit < 0 || !utf8.ValidString(d) {
			return
		}
		ReplaceIgnoreCase(s, d, "x")
		SplitWith(s, []string{d}, true, limit)
		HasSuffixIgnoreCase(s, d)
		if utf8.ValidString(s) {
			if got, want := SplitWith(s, []string{d}, false, limit), SplitLimit(s, d, limit); !slices.Equal(got, want) {
				t.Errorf("SplitWith(%q, %q, %d) = %q, want %q", s, d, limit, got, want)
			}
		}
	})
}
