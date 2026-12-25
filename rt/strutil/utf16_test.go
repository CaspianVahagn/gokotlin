package strutil

import (
	"testing"
	"unicode/utf16"
)

func TestUTF16(t *testing.T) {
	for _, c := range []struct {
		s       string
		length  int
		offsets []int // of every byte index 0 .. len(s)
		indexes []int // of every UTF-16 offset 0 .. length
	}{
		{"", 0, []int{0}, []int{0}},
		{"ab", 2, []int{0, 1, 2}, []int{0, 1, 2}},
		{"\u00e9t", 2, []int{0, 0, 1, 2}, []int{0, 2, 3}},
		{"e\u0301", 2, []int{0, 1, 1, 2}, []int{0, 1, 3}},
		{"\U0001F1E9\U0001F1EA", 4, []int{0, 0, 0, 0, 2, 2, 2, 2, 4}, []int{0, 0, 4, 4, 8}},
		{"a\xc3b", 3, []int{0, 1, 2, 3}, []int{0, 1, 2, 3}},
		{"\xe2\x82", 2, []int{0, 1, 2}, []int{0, 1, 2}},
		{"a\U0001F600", 3, []int{0, 1, 1, 1, 1, 3}, []int{0, 1, 1, 5}},
	} {
		if got := UTF16Length(c.s); got != c.length || got != len(utf16.Encode([]rune(c.s))) {
			t.Errorf("UTF16Length(%q) = %d, want %d", c.s, got, c.length)
		}
		for i, want := range c.offsets {
			if got := UTF16OffsetOf(c.s, i); got != want {
				t.Errorf("UTF16OffsetOf(%q, %d) = %d, want %d", c.s, i, got, want)
			}
		}
		for i, want := range c.indexes {
			if got := IndexOfUTF16Offset(c.s, i); got != want {
				t.Errorf("IndexOfUTF16Offset(%q, %d) = %d, want %d", c.s, i, got, want)
			}
		}
		for name, f := range map[string]func(){
			"index below":  func() { UTF16OffsetOf(c.s, -1) },
			"index above":  func() { UTF16OffsetOf(c.s, len(c.s)+1) },
			"offset below": func() { IndexOfUTF16Offset(c.s, -1) },
			"offset above": func() { IndexOfUTF16Offset(c.s, c.length+1) },
		} {
			if !panics(f) {
				t.Errorf("%q: %s does not panic", c.s, name)
			}
		}
	}
}

func panics(f func()) (panicked bool) {
	defer func() { panicked = recover() != nil }()
	f()
	return false
}
