package strutil

import "testing"

func TestCodePoints(t *testing.T) {
	s := "a\u00e9\U0001F600\xc3b"
	tests := []struct {
		name      string
		got, want int
	}{
		{"before", int(CodePointBefore(s, 3)), 0xe9},
		{"before broken", int(CodePointBefore(s, 8)), 0xfffd},
		{"count", CodePointCount(s, 0, len(s)), 5},
		{"forward", OffsetByCodePoints(s, 0, 3), 7},
		{"over a broken byte", OffsetByCodePoints(s, 7, 1), 8},
		{"backward", OffsetByCodePoints(s, len(s), -3), 3},
		{"none", OffsetByCodePoints(s, 2, 0), 2},
	}
	for _, tt := range tests {
		if tt.got != tt.want {
			t.Errorf("%s: %d, want %d", tt.name, tt.got, tt.want)
		}
	}
	for name, f := range map[string]func(){
		"before 0":  func() { CodePointBefore(s, 0) },
		"count":     func() { CodePointCount(s, 2, 1) },
		"past end":  func() { OffsetByCodePoints(s, 0, 6) },
		"before it": func() { OffsetByCodePoints(s, 0, -1) },
	} {
		t.Run(name, func(t *testing.T) {
			defer func() {
				if recover() == nil {
					t.Error("no exception")
				}
			}()
			f()
		})
	}
}
