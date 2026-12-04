package rt

import (
	"strings"
	"testing"
)

func TestKotlinFunction(t *testing.T) {
	tests := []struct {
		name string
		fn   string
		want string
		ok   bool
	}{
		{"function", "main.Level3", "main.Level3", true},
		{"main", "main.main", "main.main", true},
		{"try body closure", "main.Guarded.func1", "main.Guarded", true},
		{"nested closure", "main.Outer.func2.1", "main.Outer", true},
		{"method", "main.(*Res).Close", "main.(*Res).Close", true},
		{"constructor is a Kotlin frame", "main.NewBoom", "main.NewBoom", true},
		{"runtime", "runtime.main", "", false},
		{"rt", "github.com/CaspianVahagn/gokotlin/rt.NewIllegalStateException", "", false},
		{"go library", "testing.tRunner", "", false},
		{"empty", "", "", false},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			got, ok := kotlinFunction(tt.fn)
			if got != tt.want || ok != tt.ok {
				t.Fatalf("kotlinFunction(%q) = %q, %v; want %q, %v", tt.fn, got, ok, tt.want, tt.ok)
			}
		})
	}
}

func TestKotlinFrame(t *testing.T) {
	tests := []struct {
		name string
		fn   string
		file string
		want string
		ok   bool
	}{
		{"main package", "main.Level3", "app.kt", "main.Level3", true},
		{"main package without a kt file", "main.Level3", "app.go", "main.Level3", true},
		{"library package", "example.com/app/gen/core.parseUser", "Core.kt", "core.parseUser", true},
		{"library closure", "example.com/app/gen/core.parseUser.func1", "/src/Core.kt", "core.parseUser", true},
		{"library method", "example.com/app/gen/core.(*Account).withdraw", "Core.kt", "core.(*Account).withdraw", true},
		{"rt", "github.com/CaspianVahagn/gokotlin/rt.Try[...]", "gocall.go", "", false},
		{"go library", "strconv.Atoi", "atoi.go", "", false},
		{"empty", "", "Core.kt", "", false},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			got, ok := kotlinFrame(tt.fn, tt.file)
			if got != tt.want || ok != tt.ok {
				t.Fatalf("kotlinFrame(%q, %q) = %q, %v; want %q, %v", tt.fn, tt.file, got, ok, tt.want, tt.ok)
			}
		})
	}
}

func TestIsConstructorOf(t *testing.T) {
	tests := []struct {
		name string
		want bool
	}{
		{"main.NewBoom", true}, {"main.initBoom", true}, {"core.NewBoom", true}, {"core.initBoom", true},
		{"main.NewOther", false}, {"core.boom", false}, {"NewBoom", true}, {"main.(*Boom).Kind", false},
	}
	for _, tt := range tests {
		if got := isConstructorOf(tt.name, []string{"Boom"}); got != tt.want {
			t.Errorf("isConstructorOf(%q) = %v, want %v", tt.name, got, tt.want)
		}
	}
}

func TestConstructorFramesOfNoStack(t *testing.T) {
	if n := constructorFrames(nil, []string{"Boom"}); n != 0 {
		t.Fatalf("constructorFrames(nil) = %d, want 0", n)
	}
}

func TestStackTraceHasNoRuntimeFrames(t *testing.T) {
	// the frames of this test binary are not the program's (package main), so the trace is the text alone
	tests := []struct {
		name string
		e    Throwable
		want string
	}{
		{"no cause", NewIllegalStateException(str("x"), nil), "IllegalStateException: x"},
		{"cause", NewRuntimeException(str("outer"), NewGoError(errTest{})), "RuntimeException: outer\nCaused by: GoError: test error"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			got := StackTraceToString(tt.e)
			if got != tt.want {
				t.Fatalf("StackTraceToString() = %q, want %q", got, tt.want)
			}
			if strings.Contains(got, "\tat ") {
				t.Fatalf("a frame of rt or the test binary is in the trace: %q", got)
			}
		})
	}
}

type errTest struct{}

func (errTest) Error() string { return "test error" }

type AppErrBase struct{ ExceptionBase }

type DbErr struct{ AppErrBase }

func (*DbErr) Kind() string { return "DbErr" }

func TestConstructorKinds(t *testing.T) {
	tests := []struct {
		name string
		e    Throwable
		want []string
	}{
		// the test package is the one of rt too, so the classes of rt count as well; in a program they are of another package and do not
		{"user subclass of a user class", &DbErr{}, []string{"DbErr", "AppErr", "Exception", "Throwable"}},
		{"stdlib class", NewIllegalStateException(nil, nil), []string{"IllegalStateException", "RuntimeException", "Exception", "Throwable"}},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			for round := 0; round < 2; round++ { // the second one is served from the cache
				got := constructorKinds(tt.e)
				if strings.Join(got, ",") != strings.Join(tt.want, ",") {
					t.Fatalf("constructorKinds() = %v, want %v", got, tt.want)
				}
			}
		})
	}
}
