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

func TestResultEquals(t *testing.T) {
	boom := ResultFailure[int](NewArithmeticException(str("/ by zero"), nil))
	cases := []struct {
		name string
		a, b any
		want bool
	}{
		{"same value", ResultSuccess(1), ResultSuccess(1), true},
		{"other value", ResultSuccess(1), ResultSuccess(2), false},
		{"other type argument", ResultSuccess(1), ResultSuccess[any](1), true},
		{"Unit", ResultSuccess(struct{}{}), ResultSuccess(struct{}{}), true},
		{"same exception", boom, ResultFailure[int](boom.Exception()), true},
		{"failure and success", boom, ResultSuccess(0), false},
		{"no Result", ResultSuccess(1), 1, false},
		{"null", ResultSuccess(1), (*Result[int])(nil), false},
	}
	for _, c := range cases {
		if got := c.a.(Equaler).Equals(c.b); got != c.want {
			t.Errorf("%s: Equals = %v, want %v", c.name, got, c.want)
		}
		if c.want && HashCode(c.a) != HashCode(c.b) {
			t.Errorf("%s: two equal Results with the hashes %d and %d", c.name, HashCode(c.a), HashCode(c.b))
		}
	}
}

// A nil slice as the value of a `Result<List<Int>?>` is null and not the empty list (P-731).
func TestResultNullCollection(t *testing.T) {
	null, empty := ResultSuccess[[]int](nil), ResultSuccess([]int{})
	if null.Equals(empty) || empty.Equals(null) || !null.Equals(ResultSuccess[[]int](nil)) {
		t.Error("Result of a nil list equals the one of an empty list")
	}
	if got := null.String(); got != "Success(null)" {
		t.Errorf("String = %q", got)
	}
	if got := null.HashCode(); got != 0 {
		t.Errorf("HashCode = %d", got)
	}
}

func TestWidenResult(t *testing.T) {
	boom := NewArithmeticException(str("/ by zero"), nil)
	if got := WidenResult[any](ResultSuccess(5)); got.Value() != any(5) || got.IsFailure() {
		t.Fatalf("an Int as Any: %v", got)
	}
	if got := WidenResult[*int](ResultSuccess(5)); *got.Value() != 5 {
		t.Fatalf("an Int as Int?: %v", got)
	}
	if got := WidenResult[int](ResultSuccess(Ptr(5))); got.Value() != 5 {
		t.Fatalf("a smart cast of Int? to Int: %v", got)
	}
	if got := WidenResult[any](ResultSuccess[*int](nil)); got.Value() != nil {
		t.Fatalf("a null box: %v", got)
	}
	if got := WidenResult[any](ResultSuccess[[]int](nil)); got.Value() != nil {
		t.Fatalf("a null list: %v", got)
	}
	if got := WidenResult[any](ResultFailure[int](boom)); got.Exception() != Throwable(boom) {
		t.Fatalf("a failure keeps its exception: %v", got)
	}
	if got := WidenResult[any, int](nil); got != nil {
		t.Fatalf("null stays null: %v", got)
	}
	list := WidenResultList[any]([]*Result[int]{ResultSuccess(1), nil})
	if len(list) != 2 || list[0].Value() != any(1) || list[1] != nil {
		t.Fatalf("a list: %v", list)
	}
	if got := WidenResultList[any, int](nil); got != nil {
		t.Fatalf("a nil list stays nil: %v", got)
	}
}
