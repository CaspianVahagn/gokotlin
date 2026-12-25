package main

import (
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func write(t *testing.T, files map[string]string) string {
	t.Helper()
	dir := t.TempDir()
	for name, text := range files {
		if err := os.WriteFile(filepath.Join(dir, name), []byte(text), 0o644); err != nil {
			t.Fatal(err)
		}
	}
	return dir
}

func files() map[string]string {
	return map[string]string{
		"GraphemeBreakProperty.txt": "# GraphemeBreakProperty-17.0.0.txt\n# Date\n\n000D ; CR # Cc\n0300..0301 ; Extend # Mn [2]\n094D ; Extend\n200D ; ZWJ\n",
		"DerivedCoreProperties.txt": "# DerivedCoreProperties-17.0.0.txt\n\n0041 ; Alphabetic\n0300..0301 ; InCB; Extend # Mn\n200D ; InCB; Extend\n094D ; InCB; Linker\n0915 ; InCB; Consonant\n",
		"emoji-data.txt":            "# emoji-data.txt\n# Version: 17.0\n#\n\n00A9 ; Emoji\n00A9 ; Extended_Pictographic# E0.6 [1]\n",
	}
}

func TestGenerate(t *testing.T) {
	d, err := read(write(t, files()))
	if err != nil {
		t.Fatal(err)
	}
	out, err := d.source()
	if err != nil {
		t.Fatal(err)
	}
	want := `const unicodeVersion = "17.0.0"`
	if !strings.Contains(string(out), want) {
		t.Errorf("no %s in\n%s", want, out)
	}
	_, table, _ := strings.Cut(string(out), "class{\n")
	if want := `	0x0000<<8 | other,
	0x000D<<8 | cr,
	0x000E<<8 | other,
	0x00A9<<8 | pictographic,
	0x00AA<<8 | other,
	0x0300<<8 | extend,
	0x0302<<8 | other,
	0x0915<<8 | consonant,
	0x0916<<8 | other,
	0x094D<<8 | linker,
	0x094E<<8 | other,
	0x200D<<8 | zwj,
	0x200E<<8 | other,
}
`; table != want {
		t.Errorf("got\n%swant\n%s", table, want)
	}
}

func TestProblems(t *testing.T) {
	for _, c := range []struct{ file, old, new, want string }{
		{"emoji-data.txt", "17.0", "18.0", "emoji-data.txt is of version 18.0, the other files of 17.0.0"},
		{"DerivedCoreProperties.txt", "17.0.0", "17.0.1", "is of version 17.0.1"},
		{"GraphemeBreakProperty.txt", "# GraphemeBreakProperty-17.0.0.txt", "#", "names no version"},
		{"GraphemeBreakProperty.txt", "; CR", "; Glue", "U+000D: Grapheme_Cluster_Break=Glue"},
		{"DerivedCoreProperties.txt", "0915", "000D", "U+000D: Grapheme_Cluster_Break=CR, InCB=Consonant"},
		{"emoji-data.txt", "00A9 ; Ext", "0915 ; Ext", "U+0915: "},
		{"GraphemeBreakProperty.txt", "0300..0301", "0301..0300", "GraphemeBreakProperty.txt:5: cannot read the code points"},
		{"GraphemeBreakProperty.txt", "000D ;", "000D", "GraphemeBreakProperty.txt:4: cannot read"},
		{"DerivedCoreProperties.txt", "InCB", "Other", "no code points of InCB"},
	} {
		all := files()
		all[c.file] = strings.ReplaceAll(all[c.file], c.old, c.new)
		if _, err := read(write(t, all)); err == nil || !strings.Contains(err.Error(), c.want) {
			t.Errorf("%s with %q for %q: %v, want %q", c.file, c.new, c.old, err, c.want)
		}
	}
	if _, err := read(t.TempDir()); err == nil {
		t.Error("an empty directory gives no error")
	}
}
