package regex

import (
	"strconv"
	"strings"
)

// A replacement is Kotlin's: `$1` and `${name}` are groups, `\` takes the next character as it is. It is read at the first match, so a
// wrong one is an exception only then, as on the JVM.

// piece is a text of a replacement, or a group (text is then "").
type piece struct {
	text  string
	group int
}

func (m *MatchResult) pieces(replacement string) []piece {
	var pieces []piece
	var text strings.Builder
	group := func(n int) {
		if n >= m.GroupCount() {
			noGroup(n)
		}
		pieces = append(pieces, piece{text: text.String(), group: -1}, piece{group: n})
		text.Reset()
	}
	digit := func(i int) int {
		if i < len(replacement) && replacement[i] >= '0' && replacement[i] <= '9' {
			return int(replacement[i] - '0')
		}
		return -1
	}
	for i := 0; i < len(replacement); i++ {
		switch c := replacement[i]; c {
		case '\\':
			i++
			if i == len(replacement) {
				badArgument("character to be escaped is missing")
			}
			text.WriteByte(replacement[i])
		case '$':
			i++
			switch {
			case i < len(replacement) && replacement[i] == '{':
				end := strings.IndexByte(replacement[i:], '}')
				if end < 0 {
					badArgument("named capturing group is missing trailing '}'")
				}
				name := replacement[i+1 : i+end]
				n := m.search.re.SubexpIndex(name)
				if name == "" || n < 0 {
					badArgument("No group with name {" + name + "}")
				}
				group(n)
				i += end
			case digit(i) >= 0:
				n := digit(i)
				for digit(i+1) >= 0 && n*10+digit(i+1) < m.GroupCount() {
					n = n*10 + digit(i+1)
					i++
				}
				group(n)
			default:
				badArgument("Illegal group reference at " + strconv.Itoa(i-1))
			}
		default:
			text.WriteByte(c)
		}
	}
	return append(pieces, piece{text: text.String(), group: -1})
}

// replace writes s with the text that value gives for each match, at most limit of them (all if limit is negative).
func (r *Regex) replace(s string, limit int, value func(out *strings.Builder, m *MatchResult)) string {
	matches := &search{re: r.re, text: s}
	if limit < 0 {
		matches.found = r.re.FindAllStringSubmatchIndex(s, -1)
		matches.complete = true
	}
	var out strings.Builder
	end := 0
	for i := 0; limit < 0 || i < limit; i++ {
		m := matches.match(i)
		if m == nil {
			break
		}
		out.WriteString(s[end:m.index[0]])
		value(&out, m)
		end = m.index[1]
	}
	out.WriteString(s[end:])
	return out.String()
}

func (r *Regex) replaceText(s string, limit int, replacement string) string {
	var pieces []piece
	return r.replace(s, limit, func(out *strings.Builder, m *MatchResult) {
		if pieces == nil {
			pieces = m.pieces(replacement)
		}
		for _, p := range pieces {
			if p.group < 0 {
				out.WriteString(p.text)
			} else {
				out.WriteString(m.Group(p.group))
			}
		}
	})
}

// Replace is s with every match replaced by replacement.
func Replace(s string, r *Regex, replacement string) string {
	return r.replaceText(s, -1, replacement)
}

// ReplaceFirst is s with the first match replaced by replacement.
func ReplaceFirst(s string, r *Regex, replacement string) string {
	return r.replaceText(s, 1, replacement)
}

// ReplaceBy is s with every match replaced by the text of transform, which is taken as it is.
func ReplaceBy(s string, r *Regex, transform func(*MatchResult) string) string {
	return r.replace(s, -1, func(out *strings.Builder, m *MatchResult) { out.WriteString(transform(m)) })
}

// Split cuts s at the matches into at most limit pieces (0: no limit), as Kotlin's Regex.split: the empty pieces stay.
func Split(s string, r *Regex, limit int) []string {
	if limit < 0 {
		badArgument("Limit must be non-negative, but was " + strconv.Itoa(limit))
	}
	n := limit - 1
	if limit == 0 {
		n = -1
	}
	found := r.re.FindAllStringIndex(s, n)
	parts := make([]string, 0, len(found)+1)
	start := 0
	for _, m := range found {
		parts = append(parts, s[start:m[0]])
		start = m[1]
	}
	return append(parts, s[start:])
}

// Replace is s with every match replaced by replacement.
func (r *Regex) Replace(s, replacement string) string { return Replace(s, r, replacement) }

// ReplaceFirst is s with the first match replaced by replacement.
func (r *Regex) ReplaceFirst(s, replacement string) string { return ReplaceFirst(s, r, replacement) }

// Split is Split(s, r, limit).
func (r *Regex) Split(s string, limit int) []string { return Split(s, r, limit) }
