// Package consumer_test is a pure Go module (P-44): it imports the exported tree of a gokotlin library from lib/ and is built and tested without a JDK or Kotlin on the
// machine (the runner removes java from PATH and unsets JAVA_HOME for this module and fails when java is still reachable).
package consumer_test

import (
	"errors"
	"os"
	"os/exec"
	"strings"
	"testing"

	"example.com/lib/shapes"
	"github.com/CaspianVahagn/gokotlin/rt"
)

func TestLibrary(t *testing.T) {
	list := []shapes.Shape{shapes.NewRect(2, 3), shapes.NewRect(1, 1)}
	if got := shapes.Total(list); got != 7 {
		t.Fatalf("Total = %v", got)
	}
	name, area := shapes.Largest(list)
	if name != "rect" || area != 6 {
		t.Fatalf("Largest = %v, %v", name, area)
	}
	if shapes.UnitInch.String() != "INCH" || len(shapes.UnitEntries) != 2 {
		t.Fatalf("unit %v", shapes.UnitEntries)
	}
}

func TestThrowsIsAnError(t *testing.T) {
	sq, err := shapes.SquareOf(3)
	if err != nil || sq.Area() != 9 {
		t.Fatalf("SquareOf(3) = %v, %v", sq, err)
	}
	_, err = shapes.SquareOf(-1)
	var neg *shapes.NegativeSize
	if !errors.As(err, &neg) || !strings.Contains(err.Error(), "side is negative") {
		t.Fatalf("SquareOf(-1) error = %v", err)
	}
	var th rt.Throwable
	if !errors.As(err, &th) {
		t.Fatalf("%v is not an rt.Throwable", err)
	}
}

// An exception that escapes the library is a panic. The library was exported without --no-line, so the stack trace names the Kotlin source file and line
// (the //line comments of the tree). The panic happens in a child process: the test binary runs itself.
func TestPanicShowsKotlinFrames(t *testing.T) {
	if os.Getenv("CONSUMER_PANIC") == "1" {
		shapes.Explode("boom")
		return
	}
	cmd := exec.Command(os.Args[0], "-test.run=^TestPanicShowsKotlinFrames$")
	cmd.Env = append(os.Environ(), "CONSUMER_PANIC=1")
	out, err := cmd.CombinedOutput()
	if err == nil {
		t.Fatalf("Explode did not panic:\n%s", out)
	}
	text := string(out)
	if !strings.Contains(text, "exploded: boom") || !strings.Contains(text, "Shapes.kt:") {
		t.Fatalf("the panic should name the message and a Shapes.kt line:\n%s", text)
	}
}
