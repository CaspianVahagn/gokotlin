package strutil

import (
	"strings"
	"testing"
	"unicode"
)

func TestBuilderChanges(t *testing.T) {
	for name, c := range map[string]struct {
		text string
		do   func(b *strings.Builder)
		want string
	}{
		"insert":            {"abc", func(b *strings.Builder) { Insert(b, 1, "X") }, "aXbc"},
		"insert at end":     {"", func(b *strings.Builder) { Insert(b, 0, "X") }, "X"},
		"replace past end":  {"abc", func(b *strings.Builder) { Replace(b, 1, 9, "XX") }, "aXX"},
		"delete":            {"abcdef", func(b *strings.Builder) { Delete(b, 1, 3) }, "adef"},
		"delete char":       {"a\u00e9b", func(b *strings.Builder) { DeleteCharAt(b, 2) }, "ab"},
		"delete broken":     {"a\xc3b", func(b *strings.Builder) { DeleteCharAt(b, 1) }, "ab"},
		"set":               {"a\u00e9b", func(b *strings.Builder) { SetCharAt(b, 1, 'x') }, "axb"},
		"reverse":           {"ab\u00e9\U0001F600", func(b *strings.Builder) { Reverse(b) }, "\U0001F600\u00e9ba"},
		"reverse broken":    {"a\xc3b", func(b *strings.Builder) { Reverse(b) }, "b\xc3a"},
		"reverse the empty": {"", func(b *strings.Builder) { Reverse(b) }, ""},
	} {
		b := NewBuilder(c.text)
		before := b.String()
		c.do(b)
		if b.String() != c.want {
			t.Errorf("%s: %q, want %q", name, b.String(), c.want)
		}
		if before != c.text {
			t.Errorf("%s: a text given before changed to %q", name, before)
		}
	}
	for name, f := range map[string]func(){
		"insert":          func() { Insert(NewBuilder("a"), 2, "x") },
		"delete":          func() { Delete(NewBuilder("a"), 2, 3) },
		"delete char":     func() { DeleteCharAt(NewBuilder("a"), 1) },
		"set inside":      func() { SetCharAt(NewBuilder("\u00e9"), 1, 'x') },
		"set outside":     func() { SetCharAt(NewBuilder(""), 0, 'x') },
		"radix":           func() { DigitToIntOrNilRadix('1', 37) },
		"digit":           func() { DigitToInt('x') },
		"digit of radix":  func() { DigitToIntRadix('2', 2) },
		"to char":         func() { DigitToChar(10) },
		"to char radix":   func() { DigitToCharRadix(16, 16) },
		"char below zero": func() { CharOf(-1) },
	} {
		if !panics(f) {
			t.Errorf("%s does not panic", name)
		}
	}
}

func TestDigits(t *testing.T) {
	// every decimal digit of Unicode has a value, in runs from 0 to 9
	count := 0
	for r := rune(0); r <= unicode.MaxRune; r++ {
		if !unicode.IsDigit(r) {
			continue
		}
		if got := DigitToInt(r); got != count%10 {
			t.Fatalf("DigitToInt(%U) = %d, want %d", r, got, count%10)
		}
		count++
	}
	if got := DigitToIntRadix('\uFF26', 16); got != 15 {
		t.Errorf("fullwidth F = %d", got)
	}
}
