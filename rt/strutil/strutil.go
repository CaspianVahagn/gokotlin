// Package strutil holds the String conversions of the gokotlin stdlib that have no one-line Go mapping (S2-07).
//
// Lengths are byte lengths (D7), except padStart / padEnd, which count code points. A malformed number panics with a Kotlin NumberFormatException (S4-08).
package strutil

import (
	"errors"
	"math"
	"strconv"
	"strings"
	"unicode"
	"unicode/utf8"

	"github.com/CaspianVahagn/gokotlin/rt"
)

// Atoi is Kotlin's String.toInt: a decimal Int, or a panic on bad input.
func Atoi(s string) int {
	n, err := strconv.Atoi(s)
	if err != nil {
		panic(numberFormatError(s))
	}
	return n
}

// AtoiOrNil is Kotlin's String.toIntOrNull: the box of a decimal Int, or nil (null) on bad input (S3-09).
func AtoiOrNil(s string) *int {
	n, err := strconv.Atoi(s)
	if err != nil {
		return nil
	}
	return &n
}

// ParseInt64 is Kotlin's String.toLong.
func ParseInt64(s string) int64 {
	n, err := strconv.ParseInt(s, 10, 64)
	if err != nil {
		panic(numberFormatError(s))
	}
	return n
}

// ParseInt64OrNil is Kotlin's String.toLongOrNull (P-231): the box of a decimal Long, a leading - or + allowed, or nil (null) on bad input or a
// number outside the Long range.
func ParseInt64OrNil(s string) *int64 {
	n, err := strconv.ParseInt(s, 10, 64)
	if err != nil {
		return nil
	}
	return &n
}

// ParseUint64OrNil is Kotlin's String.toULongOrNull (P-258): the box of a decimal ULong, a leading + allowed (not on its own), or nil (null) on
// bad input, a - sign or a number beyond 2^64 - 1. Only ASCII digits count (Kotlin also takes the decimal digits of other scripts).
func ParseUint64OrNil(s string) *uint64 {
	if len(s) > 1 && s[0] == '+' {
		s = s[1:]
	}
	n, err := strconv.ParseUint(s, 10, 64)
	if err != nil {
		return nil
	}
	return &n
}

// ParseUint64 is Kotlin's String.toULong (P-258): as ParseUint64OrNil, a panic with Kotlin's NumberFormatException ("Invalid number format: 's'",
// the text of Kotlin's own unsigned parsing) on bad input.
func ParseUint64(s string) uint64 {
	n := ParseUint64OrNil(s)
	if n == nil {
		panic(rt.NewNumberFormatException(rt.Ptr("Invalid number format: '"+s+"'"), nil))
	}
	return *n
}

// SetLength is Kotlin's StringBuilder.setLength (P-257) with byte lengths (ADR-0020): the first n bytes are kept, a longer n appends zero bytes
// ('\u0000', as Kotlin pads), 0 empties the builder. A negative n panics with an IndexOutOfBoundsException, as Kotlin's StringIndexOutOfBoundsException.
func SetLength(b *strings.Builder, n int) {
	switch {
	case n < 0:
		panic(rt.NewIndexOutOfBoundsException(rt.Ptr("String index out of range: "+strconv.Itoa(n)), nil))
	case n == 0:
		b.Reset()
	case n < b.Len():
		kept := b.String()[:n]
		b.Reset()
		b.WriteString(kept)
	default:
		b.WriteString(strings.Repeat("\x00", n-b.Len()))
	}
}

// ParseFloat is Kotlin's String.toDouble. A value beyond the Double range is Infinity and one below it 0, as in Kotlin (P-439).
func ParseFloat(s string) float64 {
	f, err := parseJavaFloat(s, 64)
	if err != nil && !errors.Is(err, strconv.ErrRange) {
		panic(numberFormatError(s))
	}
	return f
}

// ParseFloatOrNil is Kotlin's String.toDoubleOrNull: the box of the number, or nil (null) on bad input (S3-09). A value beyond the Double range is
// Infinity, as in ParseFloat (P-439).
func ParseFloatOrNil(s string) *float64 {
	f, err := parseJavaFloat(s, 64)
	if err != nil && !errors.Is(err, strconv.ErrRange) {
		return nil
	}
	return &f
}

// ParseFloat32 is Kotlin's String.toFloat: a float32 of the text, or a panic on bad input. A value beyond the Float range is Infinity, as in Kotlin.
func ParseFloat32(s string) float32 {
	f, err := parseJavaFloat(s, 32)
	if err != nil && !errors.Is(err, strconv.ErrRange) {
		panic(numberFormatError(s))
	}
	return float32(f)
}

// ParseFloat32OrNil is Kotlin's String.toFloatOrNull: the box of the float32, or nil (null) on bad input.
func ParseFloat32OrNil(s string) *float32 {
	f, err := parseJavaFloat(s, 32)
	if err != nil && !errors.Is(err, strconv.ErrRange) {
		return nil
	}
	r := float32(f)
	return &r
}

// parseJavaFloat is strconv.ParseFloat with the syntax of Java's Double.parseDouble, which Kotlin's toDouble has (P-484): blanks and control
// characters around the number and a suffix f, F, d or D are allowed; the only words are NaN and Infinity, in this spelling and with a sign;
// there are no underscores.
func parseJavaFloat(s string, bits int) (float64, error) {
	s = trimControls(s)
	body := s
	if body != "" && (body[0] == '+' || body[0] == '-') {
		body = body[1:]
	}
	switch {
	case body == "NaN":
		return math.NaN(), nil
	case body == "Infinity":
		return strconv.ParseFloat(s, bits)
	case body == "" || body[0] != '.' && (body[0] < '0' || body[0] > '9') || strings.IndexByte(body, '_') >= 0:
		return 0, strconv.ErrSyntax
	}
	switch s[len(s)-1] {
	case 'f', 'F', 'd', 'D':
		s = s[:len(s)-1]
	}
	return strconv.ParseFloat(s, bits)
}

// trimControls is Java's String.trim: without the characters up to the blank at both ends.
func trimControls(s string) string {
	for s != "" && s[0] <= ' ' {
		s = s[1:]
	}
	for s != "" && s[len(s)-1] <= ' ' {
		s = s[:len(s)-1]
	}
	return s
}

// PadStart is Kotlin's String.padStart: s after as many copies of c as are needed to reach n code points (Q81).
func PadStart(s string, n int, c rune) string {
	checkPadLength(n)
	need := n - utf8.RuneCountInString(s)
	if need <= 0 {
		return s
	}
	return strings.Repeat(string(c), need) + s
}

// PadEnd is Kotlin's String.padEnd, see PadStart.
func PadEnd(s string, n int, c rune) string {
	checkPadLength(n)
	need := n - utf8.RuneCountInString(s)
	if need <= 0 {
		return s
	}
	return s + strings.Repeat(string(c), need)
}

// checkPadLength is the check of padStart and padEnd (P-484), with Kotlin's message.
func checkPadLength(n int) {
	if n < 0 {
		panic(rt.NewIllegalArgumentException(rt.Ptr("Desired length "+strconv.Itoa(n)+" is less than zero."), nil))
	}
}

// IsWhitespace is Kotlin's Char.isWhitespace (Character.isWhitespace or isSpaceChar): the separator categories Zs, Zl and Zp
// (including the no-break spaces) plus \t \n \u000B \f \r and the information separators U+001C..U+001F. Go's unicode.IsSpace
// differs in U+0085 (in Go, not in Kotlin) and U+001C..U+001F (in Kotlin, not in Go).
func IsWhitespace(r rune) bool {
	switch {
	case r >= '\t' && r <= '\r', r >= 0x1c && r <= 0x1f:
		return true
	case r < 0x80:
		return r == ' '
	}
	return unicode.Is(unicode.Z, r)
}

// Trim is Kotlin's String.trim: no leading or trailing characters of IsWhitespace.
func Trim(s string) string { return strings.TrimFunc(s, IsWhitespace) }

// TrimStart is Kotlin's String.trimStart.
func TrimStart(s string) string { return strings.TrimLeftFunc(s, IsWhitespace) }

// TrimEnd is Kotlin's String.trimEnd.
func TrimEnd(s string) string { return strings.TrimRightFunc(s, IsWhitespace) }

// IsBlank is Kotlin's String.isBlank: empty or only IsWhitespace characters.
func IsBlank(s string) bool {
	return strings.IndexFunc(s, func(r rune) bool { return !IsWhitespace(r) }) < 0
}

// IsNotBlank is Kotlin's String.isNotBlank.
func IsNotBlank(s string) bool { return !IsBlank(s) }

// Lines is Kotlin's String.lines: the text split at "\r\n", "\n" and "\r". A trailing line break gives a last empty line, "" is one empty line.
func Lines(s string) []string {
	var out []string
	start := 0
	for i := 0; i < len(s); i++ {
		switch s[i] {
		case '\n':
			out = append(out, s[start:i])
			start = i + 1
		case '\r':
			out = append(out, s[start:i])
			if i+1 < len(s) && s[i+1] == '\n' {
				i++
			}
			start = i + 1
		}
	}
	return append(out, s[start:])
}

// CharAt is Kotlin's s[i] (ADR-0020): the code point that starts at byte index i, as Go decodes it (a continuation byte or an invalid
// sequence is U+FFFD). An index out of range is the Go runtime error that becomes an IndexOutOfBoundsException.
func CharAt(s string, i int) rune {
	if b := s[i]; b < utf8.RuneSelf {
		return rune(b)
	}
	r, _ := utf8.DecodeRuneInString(s[i:])
	return r
}

// RuneWidth is the number of bytes of the code point that starts at byte index i, as a range loop over s steps: 1 for an invalid byte.
func RuneWidth(s string, i int) int {
	_, n := utf8.DecodeRuneInString(s[i:])
	return n
}

// LastIndex is Kotlin's s.lastIndexOf(sub): strings.LastIndex, except that an empty sub is found at the start of the last code point (Kotlin's
// lastIndex) and not at all in an empty s.
func LastIndex(s, sub string) int {
	if sub != "" {
		return strings.LastIndex(s, sub)
	}
	if s == "" {
		return -1
	}
	_, n := utf8.DecodeLastRuneInString(s)
	return len(s) - n
}

// Bytes is Kotlin's String.bytes: the UTF-8 bytes as signed Bytes.
func Bytes(s string) []int8 {
	out := make([]int8, len(s))
	for i := 0; i < len(s); i++ {
		out[i] = int8(s[i])
	}
	return out
}

func numberFormatError(s string) rt.Throwable {
	return rt.NewNumberFormatException(rt.Ptr("For input string: \""+s+"\""), nil)
}

// NewBuilder is Kotlin's StringBuilder(String): a builder that holds s.
func NewBuilder(s string) *strings.Builder {
	b := new(strings.Builder)
	b.WriteString(s)
	return b
}

// IndexFrom is Kotlin's String.indexOf(string, startIndex): the byte index of sub at or after start (a negative start is 0), or -1. A start beyond the end finds only the empty string, at the end.
func IndexFrom(s, sub string, start int) int {
	if start < 0 {
		start = 0
	}
	if start > len(s) {
		if sub == "" {
			return len(s)
		}
		return -1
	}
	i := strings.Index(s[start:], sub)
	if i < 0 {
		return -1
	}
	return i + start
}

// HasPrefixFrom is Kotlin's String.startsWith(prefix, startIndex) (P-257): prefix starts at the byte index start. A negative start or one past
// the end is false, also for an empty prefix (Kotlin's regionMatches); the end itself starts only the empty prefix.
func HasPrefixFrom(s, prefix string, start int) bool {
	return start >= 0 && start <= len(s) && strings.HasPrefix(s[start:], prefix)
}

// SplitAny is Kotlin's String.split(vararg delimiters: String) without a limit: the pieces between the matches of the delimiters, scanned from the left, the first delimiter of the list that
// matches at a position wins. Empty delimiters are ignored.
func SplitAny(s string, delims []string) []string {
	var out []string
	from := 0
	for i := 0; i < len(s); {
		matched := 0
		for _, d := range delims {
			if d != "" && strings.HasPrefix(s[i:], d) {
				matched = len(d)
				break
			}
		}
		if matched == 0 {
			i++
			continue
		}
		out = append(out, s[from:i])
		i += matched
		from = i
	}
	return append(out, s[from:])
}

// SplitAnyRunes is Kotlin's String.split(vararg delimiters: Char).
func SplitAnyRunes(s string, delims []rune) []string {
	strs := make([]string, len(delims))
	for i, r := range delims {
		strs[i] = string(r)
	}
	return SplitAny(s, strs)
}

func checkRadix(radix int) {
	if radix < 2 || radix > 36 {
		panic(rt.NewIllegalArgumentException(rt.Ptr("radix "+strconv.Itoa(radix)+" was not in valid range 2..36"), nil))
	}
}

// AtoiRadix is Kotlin's String.toInt(radix) (P-181): the Int of the digits in base radix, a leading - or + allowed. Bad digits panic with
// Kotlin's NumberFormatException, a radix outside 2..36 with an IllegalArgumentException. The compiler folds a call of two literals to a constant.
func AtoiRadix(s string, radix int) int {
	checkRadix(radix)
	n, err := strconv.ParseInt(s, radix, 64)
	if err != nil {
		panic(numberFormatError(s))
	}
	return int(n)
}

// ToIntOrNilRadix is Kotlin's String.toIntOrNull(radix): the box of the number, or nil. A radix outside 2..36 panics with an IllegalArgumentException.
func ToIntOrNilRadix(s string, radix int) *int {
	checkRadix(radix)
	n, err := strconv.ParseInt(s, radix, 64)
	if err != nil {
		return nil
	}
	v := int(n)
	return &v
}

// ParseInt64OrNilRadix is Kotlin's String.toLongOrNull(radix) (P-231): the box of the number, or nil. A radix outside 2..36 panics with an
// IllegalArgumentException.
func ParseInt64OrNilRadix(s string, radix int) *int64 {
	checkRadix(radix)
	n, err := strconv.ParseInt(s, radix, 64)
	if err != nil {
		return nil
	}
	return &n
}

// FormatRadix is Kotlin's Int.toString(radix) / Long.toString(radix).
func FormatRadix(n int64, radix int) string {
	checkRadix(radix)
	return strconv.FormatInt(n, radix)
}

// indentWidth is Kotlin's indentWidth: the number of leading IsWhitespace characters, the whole length of a blank line.
func indentWidth(s string) int {
	n := 0
	for _, r := range s {
		if !IsWhitespace(r) {
			break
		}
		n++
	}
	return n
}

// dropRunes is Kotlin's String.drop(n) for the whitespace prefix of a line: n code points (all whitespace, so one UTF-16 char each).
func dropRunes(s string, n int) string {
	for i := range s {
		if n == 0 {
			return s[i:]
		}
		n--
	}
	return ""
}

// reindent is Kotlin's reindent: a blank first and last line are dropped, cut maps a line (ok false keeps it unchanged), the result is prefixed with indent.
func reindent(lines []string, indent string, cut func(string) (string, bool)) string {
	last := len(lines) - 1
	out := make([]string, 0, len(lines))
	for i, l := range lines {
		if (i == 0 || i == last) && IsBlank(l) {
			continue
		}
		if c, ok := cut(l); ok {
			l = indent + c
		}
		out = append(out, l)
	}
	return strings.Join(out, "\n")
}

// ReplaceIndent is Kotlin's String.replaceIndent(newIndent): the minimal common indent of the non-blank lines is replaced by newIndent, a blank first and last
// line are dropped (P-301).
func ReplaceIndent(s, newIndent string) string {
	lines := Lines(s)
	minIndent := -1
	for _, l := range lines {
		if IsBlank(l) {
			continue
		}
		if w := indentWidth(l); minIndent < 0 || w < minIndent {
			minIndent = w
		}
	}
	if minIndent < 0 {
		minIndent = 0
	}
	return reindent(lines, newIndent, func(l string) (string, bool) { return dropRunes(l, minIndent), true })
}

// TrimIndent is Kotlin's String.trimIndent: ReplaceIndent with "".
func TrimIndent(s string) string { return ReplaceIndent(s, "") }

// ReplaceIndentByMargin is Kotlin's String.replaceIndentByMargin: a line whose first non-blank character starts marginPrefix loses everything up to and including
// it, any other line is kept. A blank marginPrefix is an IllegalArgumentException.
func ReplaceIndentByMargin(s, newIndent, marginPrefix string) string {
	if IsBlank(marginPrefix) {
		panic(rt.NewIllegalArgumentException(rt.Ptr("marginPrefix must be non-blank string."), nil))
	}
	return reindent(Lines(s), newIndent, func(l string) (string, bool) {
		rest := strings.TrimLeftFunc(l, IsWhitespace)
		if rest != "" && strings.HasPrefix(rest, marginPrefix) {
			return rest[len(marginPrefix):], true
		}
		return "", false
	})
}

// TrimMargin is Kotlin's String.trimMargin(marginPrefix).
func TrimMargin(s, marginPrefix string) string { return ReplaceIndentByMargin(s, "", marginPrefix) }

// PrependIndent is Kotlin's String.prependIndent: indent before every non-blank line, a blank line shorter than indent becomes indent.
func PrependIndent(s, indent string) string {
	lines := Lines(s)
	for i, l := range lines {
		switch {
		case !IsBlank(l):
			lines[i] = indent + l
		case utf8.RuneCountInString(l) < utf8.RuneCountInString(indent):
			lines[i] = indent
		}
	}
	return strings.Join(lines, "\n")
}

// LastIndexFrom is Kotlin's String.lastIndexOf(string, startIndex): the byte index of the last sub that starts at or before start, or -1. A negative start finds nothing; a start past the end searches the whole string.
func LastIndexFrom(s, sub string, start int) int {
	if start < 0 {
		return -1
	}
	end := start + len(sub)
	if end > len(s) {
		end = len(s)
	}
	return strings.LastIndex(s[:end], sub)
}

// LastRuneWidth is the number of bytes of the last code point of s, 0 for an empty string and 1 for an invalid last byte.
func LastRuneWidth(s string) int {
	_, n := utf8.DecodeLastRuneInString(s)
	return n
}
