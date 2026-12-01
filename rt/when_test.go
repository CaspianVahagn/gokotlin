package rt

import "testing"

func TestUnreachable(t *testing.T) {
	cases := []struct {
		name string
		want string
	}{
		{"panic value of a when that matched no branch", "NoWhenBranchMatchedException"},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			if got := Unreachable(); got != c.want {
				t.Errorf("Unreachable() = %q, want %q", got, c.want)
			}
		})
	}
}
