package rt

import (
	"strings"
	"testing"
)

func TestCompareUTF16(t *testing.T) {
	tests := []struct {
		name string
		a, b string
		want int
	}{
		{"equal", "abc", "abc", 0},
		{"both empty", "", "", 0},
		{"ascii less", "a", "b", -1},
		{"ascii greater", "b", "a", 1},
		{"prefix", "ab", "abc", -1},
		{"prefix reversed", "abc", "ab", 1},
		{"empty first", "", "a", -1},
		{"two byte", "é", "z", 1},
		{"U+FFFF is above a supplementary", "\uFFFF", "😀", 1},
		{"supplementary is below U+FFFF", "😀", "\uFFFF", -1},
		{"U+E000 is above a supplementary", "\uE000", "\U00010000", 1},
		{"U+D7FF is below a supplementary", "\uD7FF", "\U00010000", -1},
		{"two supplementary", "\U0001F600", "\U0001F601", -1},
		{"after a shared character", "a\uFFFF", "a😀", 1},
		{"after a shared supplementary", "😀a", "😀b", -1},
		{"shared lead bytes of a three-byte character", "\uE001", "\uE002", -1},
		{"invalid byte against a character", "\xff", "a", 1},
		{"invalid byte against a supplementary", "\xff", "😀", 1},
		{"two invalid bytes", "\xfe", "\xff", -1},
		{"truncated sequence is U+FFFD", "a\xe2\x82", "a\u20ac", 1},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := CompareUTF16(tc.a, tc.b); got != tc.want {
				t.Errorf("CompareUTF16(%q, %q) = %d, want %d", tc.a, tc.b, got, tc.want)
			}
			if got := CompareUTF16(tc.b, tc.a); got != -tc.want {
				t.Errorf("CompareUTF16(%q, %q) = %d, want %d", tc.b, tc.a, got, -tc.want)
			}
		})
	}
}

// The sign agrees with the oracle compareStringsUTF16 (Kotlin's compareTo) for every pair of a mixed alphabet, invalid bytes included.
func TestCompareUTF16AgainstcompareStringsUTF16(t *testing.T) {
	parts := []string{"", "a", "z", "é", "\u20ac", "\uD7FF", "\uE000", "\uFFFF", "\U00010000", "😀", "\xff", "\xe2\x82"}
	var all []string
	for _, p := range parts {
		for _, q := range parts {
			all = append(all, p+q)
		}
	}
	sign := func(n int) int {
		switch {
		case n < 0:
			return -1
		case n > 0:
			return 1
		}
		return 0
	}
	for _, a := range all {
		for _, b := range all {
			want := sign(compareStringsUTF16(a, b))
			if want == 0 {
				want = strings.Compare(a, b) // strings that differ in invalid bytes only
			}
			if got := CompareUTF16(a, b); got != want {
				t.Fatalf("CompareUTF16(%q, %q) = %d, compareStringsUTF16 says %d", a, b, got, want)
			}
		}
	}
}
