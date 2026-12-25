// Package regex is Kotlin's Regex on Go's regexp (ADR-0062): the syntax is RE2, ranges count bytes (ADR-0061). No other package of rt imports
// it, so a program without Regex does not carry it.
package regex

import (
	"iter"
	"regexp"
	"strconv"
	"strings"
	"sync"

	"github.com/CaspianVahagn/gokotlin/rt"
)

// RegexOption is Kotlin's RegexOption.
type RegexOption int

const (
	RegexOptionIgnoreCase RegexOption = iota
	RegexOptionMultiline
	RegexOptionLiteral
	RegexOptionDotMatchesAll
)

var optionNames = [...]string{"IGNORE_CASE", "MULTILINE", "LITERAL", "DOT_MATCHES_ALL"}

// String is the name of the option.
func (o RegexOption) String() string { return optionNames[o] }

// optionSet is a set of options as bits.
type optionSet uint8

// Regex is a compiled pattern. Two Regex of one pattern are two values, as on the JVM, also where they share what was compiled.
type Regex struct{ *compiled }

type compiled struct {
	pattern string
	options optionSet
	re      *regexp.Regexp
	fullMu  sync.Once
	full    *regexp.Regexp
}

// New compiles pattern; a pattern that Go's regexp cannot match as the JVM does is an IllegalArgumentException.
func New(pattern string, options ...RegexOption) *Regex {
	var set optionSet
	for _, o := range options {
		set |= 1 << o
	}
	return compile(pattern, set)
}

// NewSet is New with a set of options.
func NewSet(pattern string, options map[RegexOption]struct{}) *Regex {
	var set optionSet
	for o := range options {
		set |= 1 << o
	}
	return compile(pattern, set)
}

type constantKey struct {
	pattern string
	options optionSet
}

var constants sync.Map

// Constant is New for a pattern that is a constant of the program: it is compiled the first time it is used and the compiled form is kept.
func Constant(pattern string, options ...RegexOption) *Regex {
	var set optionSet
	for _, o := range options {
		set |= 1 << o
	}
	key := constantKey{pattern, set}
	c, ok := constants.Load(key)
	if !ok {
		c, _ = constants.LoadOrStore(key, compile(pattern, set).compiled)
	}
	return &Regex{c.(*compiled)}
}

func compile(pattern string, options optionSet) *Regex {
	r := &Regex{&compiled{pattern: pattern, options: options}}
	if !r.has(RegexOptionLiteral) {
		if p := problem(pattern); p != "" {
			badArgument("bad pattern `" + pattern + "`: " + p)
		}
	}
	re, err := regexp.Compile(r.expression())
	if err != nil {
		badArgument("bad pattern `" + pattern + "`: " + err.Error())
	}
	r.re = re
	return r
}

func (r *Regex) has(o RegexOption) bool { return r.options&(1<<o) != 0 }

// flags is the options as a flag group of Go.
func (r *Regex) flags() string {
	s := ""
	if r.has(RegexOptionIgnoreCase) {
		s += "i"
	}
	if r.has(RegexOptionMultiline) {
		s += "m"
	}
	if r.has(RegexOptionDotMatchesAll) {
		s += "s"
	}
	if s == "" {
		return ""
	}
	return "(?" + s + ")"
}

func (r *Regex) body() string {
	if r.has(RegexOptionLiteral) {
		return regexp.QuoteMeta(r.pattern)
	}
	return r.pattern
}

func (r *Regex) expression() string { return r.flags() + r.body() }

// fullMatch is the expression that matches only a whole text.
func (r *Regex) fullMatch() *regexp.Regexp {
	r.fullMu.Do(func() { r.full = regexp.MustCompile(r.flags() + `\A(?:` + r.body() + `)\z`) })
	return r.full
}

// Pattern is the pattern as it was written.
func (r *Regex) Pattern() string { return r.pattern }

// Options is the set of options.
func (r *Regex) Options() map[RegexOption]struct{} {
	set := map[RegexOption]struct{}{}
	for o := RegexOptionIgnoreCase; o <= RegexOptionDotMatchesAll; o++ {
		if r.has(o) {
			set[o] = struct{}{}
		}
	}
	return set
}

// String is the pattern.
func (r *Regex) String() string { return r.pattern }

// Escape is Regex.escape: a pattern that matches s.
func Escape(s string) string { return regexp.QuoteMeta(s) }

// EscapeReplacement is Regex.escapeReplacement: a replacement that stands for s.
func EscapeReplacement(s string) string {
	return strings.NewReplacer(`\`, `\\`, `$`, `\$`).Replace(s)
}

// Matches reports whether the whole of s matches r.
func Matches(s string, r *Regex) bool { return r.fullMatch().MatchString(s) }

// Contains reports whether some part of s matches r.
func Contains(s string, r *Regex) bool { return r.re.MatchString(s) }

// Matches reports whether the whole of s matches.
func (r *Regex) Matches(s string) bool { return Matches(s, r) }

// ContainsMatchIn reports whether some part of s matches.
func (r *Regex) ContainsMatchIn(s string) bool { return Contains(s, r) }

// MatchEntire is the match of the whole of s, or nil.
func (r *Regex) MatchEntire(s string) *MatchResult {
	full := r.fullMatch()
	index := full.FindStringSubmatchIndex(s)
	if index == nil {
		return nil
	}
	return &MatchResult{search: &search{re: full, text: s, found: [][]int{index}, complete: true}, index: index}
}

// Find is the first match in s, or nil.
func (r *Regex) Find(s string) *MatchResult {
	return (&search{re: r.re, text: s}).match(0)
}

// FindAll is the matches in s, each found when it is asked for.
func (r *Regex) FindAll(s string) iter.Seq[*MatchResult] {
	return func(yield func(*MatchResult) bool) {
		matches := &search{re: r.re, text: s}
		for i := 0; ; i++ {
			m := matches.match(i)
			if m == nil || !yield(m) {
				return
			}
		}
	}
}

// search is the matches of one expression in one text. Go has no search from a position that keeps the meaning of ^ and \b, so more of them are
// asked for from the start, four times as many each time.
type search struct {
	re       *regexp.Regexp
	text     string
	mu       sync.Mutex
	found    [][]int
	complete bool
}

func (s *search) match(i int) *MatchResult {
	s.mu.Lock()
	defer s.mu.Unlock()
	for i >= len(s.found) && !s.complete {
		n := max(1, 4*len(s.found))
		s.found = s.re.FindAllStringSubmatchIndex(s.text, n)
		s.complete = len(s.found) < n
	}
	if i >= len(s.found) {
		return nil
	}
	return &MatchResult{search: s, number: i, index: s.found[i]}
}

// MatchResult is one match.
type MatchResult struct {
	search *search
	number int
	index  []int
}

// Value is the text of the match.
func (m *MatchResult) Value() string { return m.search.text[m.index[0]:m.index[1]] }

// First is the byte index of the match.
func (m *MatchResult) First() int { return m.index[0] }

// Last is the last byte index of the match, First()-1 of an empty one.
func (m *MatchResult) Last() int { return m.index[1] - 1 }

// Next is the match after this one, or nil.
func (m *MatchResult) Next() *MatchResult { return m.search.match(m.number + 1) }

// Group is the text of group i, 0 being the whole match; "" for a group that did not take part.
func (m *MatchResult) Group(i int) string {
	m.checkGroup(i)
	if m.index[2*i] < 0 {
		return ""
	}
	return m.search.text[m.index[2*i]:m.index[2*i+1]]
}

// GroupValues is the text of every group.
func (m *MatchResult) GroupValues() []string {
	values := make([]string, m.GroupCount())
	for i := range values {
		values[i] = m.Group(i)
	}
	return values
}

// GroupCount is the number of groups with group 0.
func (m *MatchResult) GroupCount() int { return len(m.index) / 2 }

// GroupAt is group i, or nil for a group that did not take part.
func (m *MatchResult) GroupAt(i int) *MatchGroup {
	m.checkGroup(i)
	start, end := m.index[2*i], m.index[2*i+1]
	if start < 0 {
		return nil
	}
	return &MatchGroup{Value: m.search.text[start:end], start: start, end: end}
}

// GroupNamed is the group `(?<name>...)`, or nil if it did not take part; an IllegalArgumentException if the pattern has no such group.
func (m *MatchResult) GroupNamed(name string) *MatchGroup {
	i := m.search.re.SubexpIndex(name)
	if i < 0 {
		badArgument("No group with name <" + name + ">")
	}
	return m.GroupAt(i)
}

func (m *MatchResult) checkGroup(i int) {
	if i < 0 || i >= m.GroupCount() {
		noGroup(i)
	}
}

// MatchGroup is one group of a match.
type MatchGroup struct {
	Value      string
	start, end int
}

// First is the byte index of the group.
func (g *MatchGroup) First() int { return g.start }

// Last is the last byte index of the group.
func (g *MatchGroup) Last() int { return g.end - 1 }

// String is the text Kotlin prints.
func (g *MatchGroup) String() string {
	return "MatchGroup(value=" + g.Value + ", range=" + strconv.Itoa(g.start) + ".." + strconv.Itoa(g.end-1) + ")"
}

func badArgument(message string) {
	panic(rt.NewIllegalArgumentException(&message, nil))
}

func noGroup(i int) {
	message := "No group " + strconv.Itoa(i)
	panic(rt.NewIndexOutOfBoundsException(&message, nil))
}
