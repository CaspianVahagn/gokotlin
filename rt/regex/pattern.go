package regex

import (
	"regexp"
	"strings"
)

// What Kotlin/JVM patterns have that RE2 lacks, or reads differently without an error (ADR-0062). The compiler has the same scanner for constant
// patterns; testdata/patterns.tsv is the table of test cases of both.

var quantifierBraces = regexp.MustCompile(`^\{\d+(,\d*)?\}`)

// problem names the first construct of pattern that is rejected, or is "".
func problem(pattern string) string {
	inClass := false
	quantified := false
	for i := 0; i < len(pattern); i++ {
		c := pattern[i]
		rest := pattern[i:]
		after := quantified
		quantified = false
		if c == '\\' {
			if i+1 == len(pattern) {
				return ""
			}
			e := pattern[i+1]
			switch {
			case e == 'Q' && !inClass:
				end := strings.Index(pattern[i+2:], `\E`)
				if end < 0 {
					return ""
				}
				i += end + 3
				continue
			case e >= '1' && e <= '9':
				return "`\\" + string(e) + "` is a back reference, which Go's regexp (RE2) does not have"
			case e == 'k':
				return "`\\k` is a back reference, which Go's regexp (RE2) does not have"
			case e == '0':
				return "`\\0` is an octal escape, which Go reads differently: write `\\x41`"
			case e == 'v':
				return "`\\v` is a vertical tab in Go and a class of line breaks on the JVM: write `\\x0B` or `[\\n\\x0B\\f\\r]`"
			case e == 'b' && strings.HasPrefix(rest, `\b{`):
				return "`\\b{` is a boundary of the JVM, which Go reads differently"
			case strings.IndexByte("GZRXhHVuec", e) >= 0:
				return "`\\" + string(e) + "` is not in Go's regexp (RE2)"
			}
			i++
			continue
		}
		if inClass {
			switch {
			case c == ']':
				inClass = false
			case c == '[':
				return "a class inside a class is read as ordinary characters by Go (`[a-z[0-9]]`, `[[:alpha:]]`): write one class"
			case strings.HasPrefix(rest, "&&"):
				return "`&&` (intersection of classes) is read as ordinary characters by Go: write the class without it"
			}
			continue
		}
		switch c {
		case '[':
			inClass = true
			// a `^` and a `]` that come first belong to the class
			if i+1 < len(pattern) && pattern[i+1] == '^' {
				i++
			}
			if i+1 < len(pattern) && pattern[i+1] == ']' {
				i++
			}
		case '(':
			if p := groupProblem(rest); p != "" {
				return p
			}
			if strings.HasPrefix(rest, "(?") {
				i++
			}
		case '*', '+', '?':
			if after {
				if c == '+' {
					return "a possessive quantifier (`*+`, `++`, `?+`) is not in Go's regexp (RE2)"
				}
				// `*?` is the lazy form
				continue
			}
			quantified = true
		case '{':
			if m := quantifierBraces.FindString(rest); m != "" {
				i += len(m) - 1
				quantified = true
			}
		}
	}
	return ""
}

// groupProblem looks at the start of a group, `(` and what follows.
func groupProblem(s string) string {
	switch {
	case strings.HasPrefix(s, "(?="), strings.HasPrefix(s, "(?!"):
		return "`" + s[:3] + "` is a lookahead, which Go's regexp (RE2) does not have"
	case strings.HasPrefix(s, "(?<="), strings.HasPrefix(s, "(?<!"):
		return "`" + s[:4] + "` is a lookbehind, which Go's regexp (RE2) does not have"
	case strings.HasPrefix(s, "(?>"):
		return "`(?>` is an atomic group, which Go's regexp (RE2) does not have"
	case !strings.HasPrefix(s, "(?"):
		return ""
	}
	for i := 2; i < len(s); i++ {
		switch s[i] {
		case 'i', 'm', 's', '-':
		case 'U':
			return "`(?U)` swaps greedy and lazy in Go and means Unicode classes on the JVM"
		case 'd', 'u', 'x':
			return "the flag `" + string(s[i]) + "` is not in Go's regexp (RE2)"
		default:
			return ""
		}
	}
	return ""
}
