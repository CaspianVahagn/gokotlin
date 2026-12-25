package strutil

import (
	"slices"
	"strings"
	"testing"
	"unicode/utf8"
)

// The texts of ADR-0061: ASCII, "é" in both forms, a flag, a family emoji, broken UTF-8 and the empty string.
var texts = []string{
	"", "abc", "\u00e9t\u00e9", "e\u0301te\u0301", "\U0001F1E9\U0001F1EA", "\U0001F468\u200D\U0001F469\u200D\U0001F467\u200D\U0001F466",
	"a\xc3b", "\xe2\x82", "\u00e9\x80", "\x80\x80\x80\x80\x80", "\xf0\x9f\x98", "a\xed\xa0\x80z",
}

// chars is s as its characters, each with its own bytes: what a range loop steps over.
func chars(s string) []string {
	out := []string{}
	for i := range s {
		out = append(out, s[i:i+RuneWidth(s, i)])
	}
	return out
}

func checkCounts(t *testing.T, s string, n int) {
	t.Helper()
	all := chars(s)
	k := min(n, len(all))
	for _, c := range []struct{ name, got, want string }{
		{"take", Take(s, n), strings.Join(all[:k], "")},
		{"drop", Drop(s, n), strings.Join(all[k:], "")},
		{"takeLast", TakeLast(s, n), strings.Join(all[len(all)-k:], "")},
		{"dropLast", DropLast(s, n), strings.Join(all[:len(all)-k], "")},
	} {
		if c.got != c.want {
			t.Errorf("%s(%q, %d) = %q, want %q", c.name, s, n, c.got, c.want)
		}
	}
	if got := Take(s, n) + Drop(s, n); got != s {
		t.Errorf("take + drop of %q at %d = %q", s, n, got)
	}
	if got := DropLast(s, n) + TakeLast(s, n); got != s {
		t.Errorf("dropLast + takeLast of %q at %d = %q", s, n, got)
	}
}

func TestCharacterCounts(t *testing.T) {
	for _, s := range texts {
		for n := range len(s) + 2 {
			checkCounts(t, s, n)
		}
		if s != "" {
			last := []rune(s)
			if got := LastChar(s); got != last[len(last)-1] {
				t.Errorf("LastChar(%q) = %q", s, got)
			}
		}
	}
}

func FuzzCharacterCounts(f *testing.F) {
	for _, s := range texts {
		f.Add(s, 2)
	}
	f.Fuzz(func(t *testing.T, s string, n int) {
		if n < 0 {
			return
		}
		checkCounts(t, s, n)
		if got := strings.Join(Chunked(s, n%7+1), ""); got != s {
			t.Errorf("chunked %q = %q", s, got)
		}
		if got := len(chars(s)); got != utf8.RuneCountInString(s) {
			t.Errorf("count of %q = %d", s, got)
		}
	})
}

func TestWindowed(t *testing.T) {
	for _, c := range []struct {
		s          string
		size, step int
		partial    bool
		want       []string
	}{
		{"", 2, 1, true, []string{}},
		{"abcde", 2, 2, true, []string{"ab", "cd", "e"}},
		{"abcde", 2, 2, false, []string{"ab", "cd"}},
		{"\u00e9t\u00e9", 2, 1, false, []string{"\u00e9t", "t\u00e9"}},
		{"abc", 3, 2, true, []string{"abc", "c"}},
		{"abcde", 1, 3, false, []string{"a", "d"}},
		{"a\xc3b", 1, 1, false, []string{"a", "\xc3", "b"}},
		{"ab", 5, 9, true, []string{"ab"}},
	} {
		if got := Windowed(c.s, c.size, c.step, c.partial); !slices.Equal(got, c.want) || got == nil {
			t.Errorf("Windowed(%q, %d, %d, %v) = %q, want %q", c.s, c.size, c.step, c.partial, got, c.want)
		}
	}
}

func TestCountArguments(t *testing.T) {
	for name, f := range map[string]func(){
		"take":    func() { Take("a", -1) },
		"drop":    func() { Drop("a", -1) },
		"last":    func() { TakeLast("a", -1) },
		"chunked": func() { Chunked("a", 0) },
		"step":    func() { Windowed("a", 1, 0, false) },
	} {
		t.Run(name, func(t *testing.T) {
			defer func() {
				if recover() == nil {
					t.Error("no panic")
				}
			}()
			f()
		})
	}
}
