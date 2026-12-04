// launcher-mirror is the offline stand-in for JitPack, Maven Central and the Temurin download that the launcher check uses (P-51; no real download in the gate):
//
//	go run scripts/launcher-mirror.go build <manifest> <libDir> <outDir> [<m2Dir>]
//	    lays out the jars of an installed JVM distribution (<libDir> = cli/build/install/gokt/lib) in the Maven layout below <outDir>, as the classpath manifest
//	    (cli-<v>-classpath.txt of :cli:classpathManifest) names them, and copies the manifest next to the cli jar. A jitpack entry that <m2Dir> (a mavenLocal that
//	    publishToMavenLocal filled) holds is taken from there, so the published bytes are the ones that are checked.
//	go run scripts/launcher-mirror.go serve <dir> <logFile> <addrFile>
//	    serves <dir> over HTTP on 127.0.0.1 (a free port, written to <addrFile> when it listens) and appends the path of every request to <logFile>.
//
// Only the standard library is used.
package main

import (
	"bufio"
	"crypto/sha256"
	"encoding/hex"
	"fmt"
	"io"
	"net"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"sync"
)

func fail(format string, args ...any) {
	fmt.Fprintf(os.Stderr, "launcher-mirror: "+format+"\n", args...)
	os.Exit(1)
}

func sha(path string) string {
	f, err := os.Open(path)
	if err != nil {
		fail("%v", err)
	}
	defer f.Close()
	h := sha256.New()
	if _, err := io.Copy(h, f); err != nil {
		fail("%v", err)
	}
	return hex.EncodeToString(h.Sum(nil))
}

func copyFile(from, to string) {
	if err := os.MkdirAll(filepath.Dir(to), 0o755); err != nil {
		fail("%v", err)
	}
	data, err := os.ReadFile(from)
	if err != nil {
		fail("%v", err)
	}
	if err := os.WriteFile(to, data, 0o644); err != nil {
		fail("%v", err)
	}
}

// libName is the file name of a jar in the lib/ of an installed distribution: Gradle names the modules of the project after the project (`driver`, not `compiler-driver`).
func libName(group, artifact, version string) string {
	if group == "com.github.CaspianVahagn.gokotlin" {
		artifact = strings.TrimPrefix(artifact, "compiler-")
	}
	return artifact + "-" + version + ".jar"
}

func build(manifest, lib, out, m2 string) {
	f, err := os.Open(manifest)
	if err != nil {
		fail("%v", err)
	}
	defer f.Close()
	sc := bufio.NewScanner(f)
	for sc.Scan() {
		line := strings.TrimSpace(sc.Text())
		if line == "" || strings.HasPrefix(line, "#") {
			continue
		}
		fs := strings.Fields(line)
		if len(fs) != 5 {
			fail("bad manifest line %q", line)
		}
		repo, group, artifact, version, want := fs[0], fs[1], fs[2], fs[3], fs[4]
		rel := filepath.Join(filepath.FromSlash(strings.ReplaceAll(group, ".", "/")), artifact, version, artifact+"-"+version+".jar")
		from := filepath.Join(lib, libName(group, artifact, version))
		if repo == "jitpack" && m2 != "" {
			if p := filepath.Join(m2, rel); fileExists(p) {
				from = p
			}
		}
		if got := sha(from); got != want {
			fail("%s has sha256 %s, the manifest says %s", from, got, want)
		}
		copyFile(from, filepath.Join(out, rel))
	}
	cli := filepath.Join("com", "github", "CaspianVahagn", "gokotlin", "cli")
	// the manifest sits next to the cli jar, from the mavenLocal when there is one (what JitPack would serve)
	name := filepath.Base(manifest)
	version := strings.TrimSuffix(strings.TrimPrefix(name, "cli-"), "-classpath.txt")
	copyFile(manifest, filepath.Join(out, cli, version, name))
}

func fileExists(p string) bool {
	st, err := os.Stat(p)
	return err == nil && !st.IsDir()
}

func serve(dir, logFile, addrFile string) {
	var mu sync.Mutex
	logf, err := os.OpenFile(logFile, os.O_CREATE|os.O_APPEND|os.O_WRONLY, 0o644)
	if err != nil {
		fail("%v", err)
	}
	files := http.FileServer(http.Dir(dir))
	handler := http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		mu.Lock()
		fmt.Fprintf(logf, "%s %s\n", r.Method, r.URL.Path)
		mu.Unlock()
		files.ServeHTTP(w, r)
	})
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		fail("%v", err)
	}
	if err := os.WriteFile(addrFile+".tmp", []byte(ln.Addr().String()), 0o644); err != nil {
		fail("%v", err)
	}
	if err := os.Rename(addrFile+".tmp", addrFile); err != nil {
		fail("%v", err)
	}
	fail("%v", http.Serve(ln, handler))
}

func main() {
	a := os.Args[1:]
	switch {
	case len(a) >= 4 && a[0] == "build":
		m2 := ""
		if len(a) > 4 {
			m2 = a[4]
		}
		build(a[1], a[2], a[3], m2)
	case len(a) == 4 && a[0] == "serve":
		serve(a[1], a[2], a[3])
	default:
		fail("usage: launcher-mirror build <manifest> <libDir> <outDir> [<m2Dir>] | serve <dir> <logFile> <addrFile>")
	}
}
