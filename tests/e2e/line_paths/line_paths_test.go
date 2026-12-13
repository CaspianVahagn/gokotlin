package line_paths_test

import (
	"os"
	"os/exec"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// A Go file's //line directive is resolved against the directory of that Go file (P-298): every .kt path
// that a stack trace, an uncaught exception or a Go panic names must be a file that exists.
func TestKotlinPathsInTraces(t *testing.T) {
	bin := filepath.Join(t.TempDir(), "app")
	if runtime.GOOS == "windows" {
		bin += ".exe"
	}
	if out, err := exec.Command("go", "build", "-o", bin, "./gen/cmd/line_paths").CombinedOutput(); err != nil {
		t.Fatalf("go build: %v\n%s", err, out)
	}
	path := regexp.MustCompile(`[^\s()]+\.kt`)
	for _, mode := range []string{"stack", "exception", "panic"} {
		t.Run(mode, func(t *testing.T) {
			out, _ := exec.Command(bin, mode).CombinedOutput() // the last two exit with an error
			found := path.FindAllString(string(out), -1)
			if len(found) == 0 {
				t.Fatalf("no .kt path in the output:\n%s", out)
			}
			for _, p := range found {
				if _, err := os.Stat(p); err != nil {
					t.Errorf("the output names %s, which does not exist (%v):\n%s", p, err, out)
				}
				if !strings.HasSuffix(filepath.ToSlash(p), "src/main/kotlin/Main.kt") {
					t.Errorf("unexpected file %s", p)
				}
			}
		})
	}
}
