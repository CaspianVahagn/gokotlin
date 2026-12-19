package library_build_tags_test

import (
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// build compiles the generated program with the given environment and returns the binary.
func build(t *testing.T, env ...string) string {
	t.Helper()
	bin := filepath.Join(t.TempDir(), "app")
	if runtime.GOOS == "windows" {
		bin += ".exe"
	}
	cmd := exec.Command("go", "build", "-o", bin, "./gen/cmd/app")
	cmd.Env = append(os.Environ(), env...)
	if out, err := cmd.CombinedOutput(); err != nil {
		t.Fatalf("go build (%s): %v\n%s", strings.Join(env, " "), err, out)
	}
	return bin
}

func run(t *testing.T, bin string) string {
	t.Helper()
	out, err := exec.Command(bin).Output()
	if err != nil {
		t.Fatalf("run: %v", err)
	}
	return strings.TrimSpace(string(out))
}

// The library's constrained files are in gen/ with their //go:build lines (P-198f: copied from the library cache).
func TestTheLibraryKeepsItsBuildConstraints(t *testing.T) {
	for file, want := range map[string]string{"DriverCgo.go": "//go:build cgo\n", "DriverPure.go": "//go:build !cgo\n", "OsWindows.go": "//go:build windows\n", "OsOther.go": "//go:build !windows\n"} {
		b, err := os.ReadFile(filepath.Join("gen", "platform", file))
		if err != nil {
			t.Fatal(err)
		}
		if !strings.Contains(string(b), "\n"+want) {
			t.Errorf("gen/platform/%s lacks %q:\n%s", file, want, b)
		}
	}
}

func TestBuildConstraintsSelectTheLibrarysImplementation(t *testing.T) {
	if runtime.GOOS == "windows" {
		t.Skip("the expected os is 'other'")
	}
	want := "driver=modernc-purego dsn=file:app.db?_pragma=busy_timeout(5000) os=other\n[modernc-purego]\nendpoints=1 hits=2 driver=modernc-purego"
	if got := run(t, build(t, "CGO_ENABLED=0")); got != want {
		t.Errorf("CGO_ENABLED=0: %q", got)
	}
	if _, err := exec.LookPath("gcc"); err != nil {
		t.Log("no gcc: the cgo build is not run")
	} else if got := run(t, build(t, "CGO_ENABLED=1")); got != "driver=mattn-cgo dsn=file:app.db?cache=shared os=other\n[mattn-cgo]\nendpoints=1 hits=2 driver=mattn-cgo" {
		t.Errorf("CGO_ENABLED=1: %q", got)
	}
}

func TestOtherPlatformBuilds(t *testing.T) {
	// cross compiling selects the library's windows file; the binary cannot run here, building is the proof
	build(t, "CGO_ENABLED=0", "GOOS=windows", "GOARCH=amd64")
}
