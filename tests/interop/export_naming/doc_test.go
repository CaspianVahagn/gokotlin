package naming_test

import (
	"os/exec"
	"strings"
	"testing"
)

// The KDoc of the Kotlin declarations is the Go doc comment of their Go form (P-247): `go doc` shows it, without the //line directives.
func TestDocComments(t *testing.T) {
	tests := []struct {
		symbol string
		want   []string
	}{
		{"ParseUser", []string{"Parses a user name.", "@param strict counts twice"}},
		{"Counter", []string{"Counts up.", "// The current count.", "Value int"}},
		{"Counter.Bump", []string{"Adds one and returns the count."}},
		{"StartCounter", []string{"A counter that starts at 10."}},
		{"Tally", []string{"The running tally."}},
		{"NewPtOnAxis", []string{"A point on the x axis."}},
		{"Color", []string{"Two colours.", "// The first colour."}},
		{"Registry", []string{"Knows its size."}},
		{"Named", []string{"Something with a name.", "// The name."}},
	}
	for _, tt := range tests {
		t.Run(tt.symbol, func(t *testing.T) {
			out, err := exec.Command("go", "doc", "-all", "./gen/core", tt.symbol).CombinedOutput()
			if err != nil {
				t.Fatalf("go doc %s: %v\n%s", tt.symbol, err, out)
			}
			text := string(out)
			for _, w := range tt.want {
				if !strings.Contains(text, w) {
					t.Errorf("go doc %s: no %q in\n%s", tt.symbol, w, text)
				}
			}
			if strings.Contains(text, "line ") && strings.Contains(text, ".kt:") {
				t.Errorf("go doc %s shows a //line directive:\n%s", tt.symbol, text)
			}
		})
	}
}
