package strutil

import (
	"strconv"
	"strings"
	"unicode"
	"unicode/utf8"

	"github.com/CaspianVahagn/gokotlin/rt"
)

// The text functions with ignoreCase (P-500): one code point against one, equal when their upper cases or the lower cases of those are, as
// Kotlin/JVM compares two Chars. A match can have another number of bytes than the text it was searched with (the Kelvin sign and "k"), so no
// function assumes len of one for the other. A byte that is not valid UTF-8 matches only the same byte.

func foldRune(a, b rune) bool {
	if a == b {
		return true
	}
	ua, ub := unicode.ToUpper(a), unicode.ToUpper(b)
	return ua == ub || unicode.ToLower(ua) == unicode.ToLower(ub)
}

// foldPrefix is the number of bytes of s that prefix matches at the start of s, ignoring case.
func foldPrefix(s, prefix string) (int, bool) {
	n := 0
	for prefix != "" {
		if n == len(s) {
			return 0, false
		}
		a, na := utf8.DecodeRuneInString(s[n:])
		b, nb := utf8.DecodeRuneInString(prefix)
		if a == utf8.RuneError || b == utf8.RuneError {
			if s[n:n+na] != prefix[:nb] {
				return 0, false
			}
		} else if !foldRune(a, b) {
			return 0, false
		}
		n += na
		prefix = prefix[nb:]
	}
	return n, true
}

// EqualIgnoreCase is Kotlin's a.equals(b, ignoreCase = true) of two strings.
func EqualIgnoreCase(a, b string) bool {
	n, ok := foldPrefix(a, b)
	return ok && n == len(a)
}

// HasPrefixIgnoreCase is Kotlin's startsWith with ignoreCase.
func HasPrefixIgnoreCase(s, prefix string) bool {
	_, ok := foldPrefix(s, prefix)
	return ok
}

// HasSuffixIgnoreCase is Kotlin's endsWith with ignoreCase.
func HasSuffixIgnoreCase(s, suffix string) bool {
	i := len(s)
	for range suffix {
		if i == 0 {
			return false
		}
		_, width := utf8.DecodeLastRuneInString(s[:i])
		i -= width
	}
	n, ok := foldPrefix(s[i:], suffix)
	return ok && n == len(s)-i
}

// IndexIgnoreCase is the byte index of the first match of sub, or -1.
func IndexIgnoreCase(s, sub string) int { return IndexIgnoreCaseFrom(s, sub, 0) }

// IndexIgnoreCaseFrom is IndexIgnoreCase from the byte index start on (a negative start is 0; past the end only "" is found, at the end).
func IndexIgnoreCaseFrom(s, sub string, start int) int {
	start = max(start, 0)
	if start >= len(s) {
		if sub == "" {
			return len(s)
		}
		return -1
	}
	for i := range s[start:] {
		if _, ok := foldPrefix(s[start+i:], sub); ok {
			return start + i
		}
	}
	return -1
}

// LastIndexIgnoreCase is the byte index of the last match of sub, or -1; an empty sub is found where LastIndex finds it.
func LastIndexIgnoreCase(s, sub string) int {
	if sub == "" {
		return LastIndex(s, sub)
	}
	last := -1
	for i := range s {
		if _, ok := foldPrefix(s[i:], sub); ok {
			last = i
		}
	}
	return last
}

// ContainsIgnoreCase is Kotlin's contains with ignoreCase.
func ContainsIgnoreCase(s, sub string) bool { return IndexIgnoreCase(s, sub) >= 0 }

// ReplaceIgnoreCase replaces every match of old, ignoring case.
func ReplaceIgnoreCase(s, old, new string) string {
	if old == "" {
		return strings.ReplaceAll(s, old, new)
	}
	var b strings.Builder
	rest := 0
	for i := 0; i < len(s); {
		if n, ok := foldPrefix(s[i:], old); ok {
			b.WriteString(s[rest:i])
			b.WriteString(new)
			i += n
			rest = i
		} else {
			i += RuneWidth(s, i)
		}
	}
	b.WriteString(s[rest:])
	return b.String()
}

// ReplaceFirstIgnoreCase replaces the first match of old, ignoring case.
func ReplaceFirstIgnoreCase(s, old, new string) string {
	i := IndexIgnoreCase(s, old)
	if i < 0 {
		return s
	}
	n, _ := foldPrefix(s[i:], old)
	return s[:i] + new + s[i+n:]
}

func checkLimit(limit int) {
	if limit < 0 {
		panic(rt.NewIllegalArgumentException(rt.Ptr("Limit must be non-negative, but was "+strconv.Itoa(limit)), nil))
	}
}

// SplitLimit is Kotlin's split with a limit: at most limit pieces, 0 for all of them. An empty delimiter splits as strings.Split does.
func SplitLimit(s, delimiter string, limit int) []string {
	checkLimit(limit)
	if limit == 0 {
		limit = -1
	}
	return strings.SplitN(s, delimiter, limit)
}

// SplitWith is Kotlin's split at one of several delimiters, with ignoreCase and a limit (0 for none): as SplitAny, at each place the first listed
// delimiter that matches ends the piece and an empty delimiter is ignored. A single empty delimiter splits as SplitLimit does.
func SplitWith(s string, delimiters []string, ignoreCase bool, limit int) []string {
	checkLimit(limit)
	if len(delimiters) == 1 && delimiters[0] == "" {
		return SplitLimit(s, "", limit)
	}
	out := []string{}
	start := 0
	for i := 0; i < len(s) && (limit == 0 || len(out) < limit-1); {
		n := 0
		for _, d := range delimiters {
			if d == "" {
				continue
			}
			if ignoreCase {
				if m, ok := foldPrefix(s[i:], d); ok {
					n = m
					break
				}
			} else if strings.HasPrefix(s[i:], d) {
				n = len(d)
				break
			}
		}
		if n == 0 {
			i += RuneWidth(s, i)
			continue
		}
		out = append(out, s[start:i])
		i += n
		start = i
	}
	return append(out, s[start:])
}

// Strings is the characters as strings, the delimiters of SplitWith.
func Strings(chars []rune) []string {
	out := make([]string, len(chars))
	for i, c := range chars {
		out[i] = string(c)
	}
	return out
}

// IndexOfAny is Kotlin's indexOfAny of strings: the first byte index from start on at which one of them starts (-1 when none does).
func IndexOfAny(s string, any []string, start int, ignoreCase bool) int {
	for i := max(start, 0); i <= len(s); {
		for _, a := range any {
			if ignoreCase {
				if _, ok := foldPrefix(s[i:], a); ok {
					return i
				}
			} else if strings.HasPrefix(s[i:], a) {
				return i
			}
		}
		if i == len(s) {
			break
		}
		i += RuneWidth(s, i)
	}
	return -1
}

// RegionMatches is Kotlin's String.regionMatches: the n bytes at at of s and at from of other are equal; false for a range outside either.
func RegionMatches(s string, at int, other string, from, n int, ignoreCase bool) bool {
	if at < 0 || from < 0 || at > len(s)-n || from > len(other)-n {
		return false
	}
	n = max(n, 0)
	a, b := s[at:at+n], other[from:from+n]
	if ignoreCase {
		return EqualIgnoreCase(a, b)
	}
	return a == b
}

// CommonPrefix is Kotlin's commonPrefixWith: the longest start of s that other starts with too, whole characters.
func CommonPrefix(s, other string, ignoreCase bool) string {
	i, j := 0, 0
	for i < len(s) && j < len(other) {
		na, nb := RuneWidth(s, i), RuneWidth(other, j)
		if !sameChar(s[i:i+na], other[j:j+nb], ignoreCase) {
			break
		}
		i += na
		j += nb
	}
	return s[:i]
}

// CommonSuffix is Kotlin's commonSuffixWith.
func CommonSuffix(s, other string, ignoreCase bool) string {
	i, j := len(s), len(other)
	for i > 0 && j > 0 {
		_, na := utf8.DecodeLastRuneInString(s[:i])
		_, nb := utf8.DecodeLastRuneInString(other[:j])
		if !sameChar(s[i-na:i], other[j-nb:j], ignoreCase) {
			break
		}
		i -= na
		j -= nb
	}
	return s[i:]
}

func sameChar(a, b string, ignoreCase bool) bool {
	if ignoreCase {
		return EqualIgnoreCase(a, b)
	}
	return a == b
}
