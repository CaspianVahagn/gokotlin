// Command graphemegen writes tables.go of rt/grapheme from the data files of one Unicode version. It is run by hand, about once a year, see
// docs/unicode-update.md:
//
//	cd rt/grapheme && go run ../internal/graphemegen <directory with the data files>
package main

import (
	"bytes"
	"fmt"
	"go/format"
	"os"
	"path/filepath"
	"regexp"
	"strconv"
	"strings"
)

func main() {
	if len(os.Args) != 2 {
		fmt.Fprintln(os.Stderr, "usage: graphemegen <directory with GraphemeBreakProperty.txt, DerivedCoreProperties.txt and emoji-data.txt>")
		os.Exit(2)
	}
	d, err := read(os.Args[1])
	if err == nil {
		var out []byte
		if out, err = d.source(); err == nil {
			err = os.WriteFile("tables.go", out, 0o644)
		}
	}
	if err != nil {
		fmt.Fprintln(os.Stderr, "graphemegen:", err)
		os.Exit(1)
	}
}

const maxRune = 0x10FFFF

// data is one Unicode version: the name of the class (a constant of rules.go) of every code point.
type data struct {
	version string
	class   [maxRune + 1]string
}

// versionLine is how a data file names its version: `# GraphemeBreakProperty-17.0.0.txt`, in emoji-data.txt `# Version: 17.0`.
var versionLine = regexp.MustCompile(`(?m)^# (?:\w+-|Version: )(\d+\.\d+)(\.\d+)?(?:\.txt)?\s*$`)

func read(dir string) (*data, error) {
	d := &data{}
	breaks, err := d.file(dir, "GraphemeBreakProperty.txt", "")
	if err != nil {
		return nil, err
	}
	conjuncts, err := d.file(dir, "DerivedCoreProperties.txt", "InCB")
	if err != nil {
		return nil, err
	}
	pictures, err := d.file(dir, "emoji-data.txt", "Extended_Pictographic")
	if err != nil {
		return nil, err
	}
	for r := range d.class {
		if r >= 0xAC00 && r <= 0xD7A3 && breaks[r] == hangulBreak(r) && conjuncts[r] == "" && pictures[r] == "" {
			d.class[r] = "hangulSyllable"
			continue
		}
		if d.class[r], err = className(breaks[r], conjuncts[r], pictures[r] != ""); err != nil {
			return nil, fmt.Errorf("U+%04X: %w", r, err)
		}
	}
	return d, nil
}

// file is the value of one property for every code point, "" without one. A file with many properties (`0300..034E ; InCB; Extend`) names the wanted one;
// one without values (`00A9 ; Extended_Pictographic`) gives its name as the value.
func (d *data) file(dir, name, property string) ([]string, error) {
	text, err := os.ReadFile(filepath.Join(dir, name))
	if err != nil {
		return nil, err
	}
	head, _, _ := bytes.Cut(text, []byte("\n\n"))
	m := versionLine.FindSubmatch(head)
	switch {
	case m == nil:
		return nil, fmt.Errorf("%s names no version", name)
	case d.version == "":
		d.version = string(m[1]) + string(m[2])
	case !strings.HasPrefix(d.version+".", string(m[1])+string(m[2])+"."):
		return nil, fmt.Errorf("%s is of version %s%s, the other files of %s", name, m[1], m[2], d.version)
	}
	values := make([]string, maxRune+1)
	found := false
	for n, line := range strings.Split(string(text), "\n") {
		line, _, _ = strings.Cut(line, "#")
		fields := strings.Split(line, ";")
		if len(fields) < 2 {
			if strings.TrimSpace(line) != "" {
				return nil, fmt.Errorf("%s:%d: cannot read %q", name, n+1, line)
			}
			continue
		}
		if property != "" && strings.TrimSpace(fields[1]) != property {
			continue
		}
		from, to, isRange := strings.Cut(strings.TrimSpace(fields[0]), "..")
		if !isRange {
			to = from
		}
		a, err1 := strconv.ParseUint(from, 16, 32)
		b, err2 := strconv.ParseUint(to, 16, 32)
		if err1 != nil || err2 != nil || a > b || b > maxRune {
			return nil, fmt.Errorf("%s:%d: cannot read the code points %q", name, n+1, fields[0])
		}
		for r := a; r <= b; r++ {
			values[r] = strings.TrimSpace(fields[len(fields)-1])
			found = true
		}
	}
	if !found {
		return nil, fmt.Errorf("%s has no code points of %s", name, property)
	}
	return values, nil
}

var names = map[string]string{
	"": "other", "Control": "control", "CR": "cr", "LF": "lf", "ZWJ": "zwj", "SpacingMark": "spacingMark", "Prepend": "prepend",
	"Regional_Indicator": "regional", "L": "hangulL", "V": "hangulV", "T": "hangulT",
}

// hangulBreak is the property of the 11172 Hangul syllables, which rules.go computes: every 28th one has no T.
func hangulBreak(r int) string {
	if (r-0xAC00)%28 == 0 {
		return "LV"
	}
	return "LVT"
}

// className is the one class for the three properties. An overlap that rules.go does not know is an error: a new Unicode version can bring one, and
// then the rules have to be read again.
func className(graphemeBreak, conjunct string, picture bool) (string, error) {
	name, known := names[graphemeBreak]
	switch {
	case graphemeBreak == "Extend" && conjunct == "Extend" && !picture:
		return "extend", nil
	case graphemeBreak == "Extend" && conjunct == "Linker" && !picture:
		return "linker", nil
	case graphemeBreak == "Extend" && conjunct == "" && !picture:
		return "nonJoiner", nil
	case graphemeBreak == "" && conjunct == "Consonant" && !picture:
		return "consonant", nil
	case graphemeBreak == "" && conjunct == "" && picture:
		return "pictographic", nil
	case graphemeBreak == "ZWJ" && conjunct == "Extend" && !picture, known && conjunct == "" && !picture:
		return name, nil
	}
	return "", fmt.Errorf("Grapheme_Cluster_Break=%s, InCB=%s, Extended_Pictographic=%t have no class in rules.go", graphemeBreak, conjunct, picture)
}

func (d *data) source() ([]byte, error) {
	var b bytes.Buffer
	fmt.Fprintf(&b, `// Code generated by rt/internal/graphemegen from the data of Unicode %s. DO NOT EDIT.

// The data is copyright Unicode, Inc., see LICENSE-UNICODE.txt.

package grapheme

const unicodeVersion = %q

// classStarts holds the first code point of every run of one class, in bits 8 and up, and the class in the low 8 bits.
var classStarts = [...]class{
`, d.version, d.version)
	previous := ""
	for r, name := range d.class {
		if name != previous {
			fmt.Fprintf(&b, "0x%04X<<8 | %s,\n", r, name)
			previous = name
		}
	}
	b.WriteString("}\n")
	return format.Source(b.Bytes())
}
