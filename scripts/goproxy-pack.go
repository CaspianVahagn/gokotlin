// goproxy-pack writes a Go module proxy directory (GOPROXY=file://<dir>) from the working tree, for the release dry run (S8-10, docs/release.md):
//
//	go run scripts/goproxy-pack.go <repo> <proxyDir> <version> <subdir>...
//
// Every <subdir> (rt, bind) is a module of the repository; its module path is read from its go.mod. The zip holds the tracked and untracked-but-not-ignored files below
// the directory (git decides), without the files of nested modules, as the real proxy would serve the tag `<subdir>/<version>`. Only the standard library is used.
package main

import (
	"archive/zip"
	"bytes"
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"sort"
	"strings"
)

// escape is the module path encoding of the proxy protocol: an upper case letter is `!` and its lower case.
func escape(path string) string {
	var b strings.Builder
	for _, r := range path {
		if r >= 'A' && r <= 'Z' {
			b.WriteByte('!')
			b.WriteRune(r + ('a' - 'A'))
		} else {
			b.WriteRune(r)
		}
	}
	return b.String()
}

func modulePath(goMod []byte) string {
	for _, line := range strings.Split(string(goMod), "\n") {
		if rest, ok := strings.CutPrefix(strings.TrimSpace(line), "module "); ok {
			return strings.Trim(strings.TrimSpace(rest), `"`)
		}
	}
	return ""
}

func pack(repo, proxy, version, subdir string) error {
	root := filepath.Join(repo, subdir)
	goMod, err := os.ReadFile(filepath.Join(root, "go.mod"))
	if err != nil {
		return err
	}
	path := modulePath(goMod)
	if path == "" {
		return fmt.Errorf("%s/go.mod has no module line", subdir)
	}
	cmd := exec.Command("git", "ls-files", "-z", "--cached", "--others", "--exclude-standard", "--", subdir)
	cmd.Dir = repo
	out, err := cmd.Output()
	if err != nil || len(out) == 0 {
		// not a git work tree (the launcher module that the dry run generates into a temporary directory): every file below the directory
		out = nil
		werr := filepath.WalkDir(root, func(p string, d os.DirEntry, werr error) error {
			if werr == nil && !d.IsDir() {
				rel, _ := filepath.Rel(repo, p)
				out = append(out, []byte(filepath.ToSlash(rel)+"\x00")...)
			}
			return werr
		})
		if werr != nil {
			return fmt.Errorf("git ls-files: %v; walking %s: %w", err, root, werr)
		}
	}
	var files []string
	for _, f := range strings.Split(string(out), "\x00") {
		if f == "" {
			continue
		}
		rel := strings.TrimPrefix(f, subdir+"/")
		// a nested module (a directory with its own go.mod) is not part of this one
		nested := false
		for dir := filepath.Dir(rel); dir != "."; dir = filepath.Dir(dir) {
			if _, err := os.Stat(filepath.Join(root, dir, "go.mod")); err == nil {
				nested = true
			}
		}
		if !nested {
			files = append(files, rel)
		}
	}
	sort.Strings(files)

	dir := filepath.Join(proxy, filepath.FromSlash(escape(path)), "@v")
	if err := os.MkdirAll(dir, 0o755); err != nil {
		return err
	}
	var buf bytes.Buffer
	zw := zip.NewWriter(&buf)
	for _, rel := range files {
		data, err := os.ReadFile(filepath.Join(root, rel))
		if err != nil {
			return err
		}
		w, err := zw.CreateHeader(&zip.FileHeader{Name: path + "@" + version + "/" + rel, Method: zip.Deflate})
		if err != nil {
			return err
		}
		if _, err := w.Write(data); err != nil {
			return err
		}
	}
	if err := zw.Close(); err != nil {
		return err
	}
	write := func(name string, data []byte) error { return os.WriteFile(filepath.Join(dir, name), data, 0o644) }
	for name, data := range map[string][]byte{
		version + ".zip":  buf.Bytes(),
		version + ".mod":  goMod,
		version + ".info": []byte(fmt.Sprintf("{\"Version\":%q,\"Time\":\"2026-01-01T00:00:00Z\"}\n", version)),
		"list":            []byte(version + "\n"),
	} {
		if err := write(name, data); err != nil {
			return err
		}
	}
	fmt.Printf("%s@%s: %d files -> %s\n", path, version, len(files), dir)
	return nil
}

func main() {
	if len(os.Args) < 5 {
		fmt.Fprintln(os.Stderr, "usage: go run scripts/goproxy-pack.go <repo> <proxyDir> <version> <subdir>...")
		os.Exit(2)
	}
	for _, sub := range os.Args[4:] {
		if err := pack(os.Args[1], os.Args[2], os.Args[3], sub); err != nil {
			fmt.Fprintln(os.Stderr, "goproxy-pack:", err)
			os.Exit(1)
		}
	}
}
