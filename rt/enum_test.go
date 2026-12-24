package rt

import "testing"

func TestEnumOrdinal(t *testing.T) {
	names := []string{"RED", "GREEN", "green"}
	tests := []struct {
		name  string
		names []string
		want  int
		fails string
	}{
		{name: "RED", names: names, want: 0},
		{name: "GREEN", names: names, want: 1},
		{name: "green", names: names, want: 2},
		{name: "Red", names: names, fails: "No enum constant a.Color.Red"},
		{name: "", names: names, fails: "No enum constant a.Color."},
		{name: "RED", names: nil, fails: "No enum constant a.Color.RED"},
	}
	for _, tt := range tests {
		func() {
			defer func() {
				r := recover()
				if tt.fails == "" {
					if r != nil {
						t.Errorf("EnumOrdinal(%q): panic %v", tt.name, r)
					}
					return
				}
				e, ok := r.(IllegalArgumentException)
				if !ok || e.Message() == nil || *e.Message() != tt.fails {
					t.Errorf("EnumOrdinal(%q): panic %v, want IllegalArgumentException %q", tt.name, r, tt.fails)
				}
			}()
			if got := EnumOrdinal(tt.names, tt.name, "a.Color"); got != tt.want {
				t.Errorf("EnumOrdinal(%q) = %d, want %d", tt.name, got, tt.want)
			}
		}()
	}
}
