package rt

import "testing"

func TestResultMembers(t *testing.T) {
	boom := NewArithmeticException(str("/ by zero"), nil)
	tests := []struct {
		name      string
		r         *Result[int]
		isFailure bool
		value     int
		exception Throwable
		text      string
	}{
		{"success", ResultSuccess(5), false, 5, nil, "Success(5)"},
		{"zero success", ResultSuccess(0), false, 0, nil, "Success(0)"},
		{"failure", ResultFailure[int](boom), true, 0, boom, "Failure(ArithmeticException: / by zero)"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			if got := tt.r.IsFailure(); got != tt.isFailure {
				t.Fatalf("IsFailure() = %v, want %v", got, tt.isFailure)
			}
			if got := tt.r.Value(); got != tt.value {
				t.Fatalf("Value() = %d, want %d", got, tt.value)
			}
			if got := tt.r.Exception(); got != tt.exception {
				t.Fatalf("Exception() = %v, want %v", got, tt.exception)
			}
			if got := tt.r.String(); got != tt.text {
				t.Fatalf("String() = %q, want %q", got, tt.text)
			}
		})
	}
}

func TestResultFailureKeepsTheException(t *testing.T) {
	e := NewIllegalStateException(str("x"), nil)
	if got := ResultFailure[string](e).Exception(); got != e {
		t.Fatal("a failure must keep the same exception object")
	}
}
