package rt

import (
	"errors"
	"strings"
	"testing"
)

func TestUninitializedBase(t *testing.T) {
	tests := []struct {
		name, class, base, setter string
		want                      []string
	}{
		{"with setter", "Animal", "AnimalBase", "SetAnimalSelf", []string{"Animal:", "embedded AnimalBase", "SetAnimalSelf(&x.AnimalBase, x)"}},
		{"without setter", "Shape", "ShapeBase", "", []string{"Shape:", "embedded ShapeBase", "not initialised"}},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			ex := UninitializedBase(tc.class, tc.base, tc.setter)
			var ise IllegalStateException
			if !errors.As(ex, &ise) {
				t.Fatalf("not an IllegalStateException: %T", ex)
			}
			for _, w := range tc.want {
				if !strings.Contains(ex.Error(), w) {
					t.Errorf("%q lacks %q", ex.Error(), w)
				}
			}
		})
	}
}
