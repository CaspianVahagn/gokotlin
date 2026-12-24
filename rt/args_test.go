package rt

import "testing"

func TestArgumentChecks(t *testing.T) {
	cases := []struct {
		name  string
		check func()
		want  string
	}{
		{"element ok", func() { CheckElementCount(0) }, ""},
		{"element", func() { CheckElementCount(-1) }, "IllegalArgumentException: Requested element count -1 is less than zero."},
		{"char", func() { CheckCharCount(-2) }, "IllegalArgumentException: Requested character count -2 is less than zero."},
		{"repeat", func() { CheckRepeatCount(-1) }, "IllegalArgumentException: Count 'n' must be non-negative, but was -1."},
		{"chunk", func() { CheckChunkSize(0) }, "IllegalArgumentException: size 0 must be greater than zero."},
		{"chunk ok", func() { CheckChunkSize(1) }, ""},
		{"window", func() { CheckWindowSize(-1) }, "IllegalArgumentException: Both size -1 and step 1 must be greater than zero."},
		{"capacity", func() { CheckCapacity(-1) }, "IllegalArgumentException: Illegal Capacity: -1"},
		{"initial capacity", func() { CheckInitialCapacity(-1) }, "IllegalArgumentException: Illegal initial capacity: -1"},
		{"subList", func() { CheckSubList(2, 1) }, "IllegalArgumentException: fromIndex(2) > toIndex(1)"},
		{"subList out of bounds", func() { CheckSubList(-1, -2) }, ""},
		{"copy", func() { CheckCopyRange(3, 1) }, "IllegalArgumentException: 3 > 1"},
		{"decode", func() { CheckDecodeRange(4, 3) }, "IllegalArgumentException: startIndex: 4 > endIndex: 3"},
		{"fill ok", func() { CheckFill(3, 3, 3) }, ""},
		{"fill order", func() { CheckFill(2, 1, 3) }, "IllegalArgumentException: fromIndex(2) > toIndex(1)"},
		{"fill from", func() { CheckFill(-1, 2, 3) }, "IndexOutOfBoundsException: Array index out of range: -1"},
		{"fill to", func() { CheckFill(4, 4, 3) }, "IndexOutOfBoundsException: Array index out of range: 4"},
	}
	for _, c := range cases {
		if got := argumentFailure(c.check); got != c.want {
			t.Errorf("%s: got %q, want %q", c.name, got, c.want)
		}
	}
}

// argumentFailure is the class and message of the exception check throws, "" when it throws none.
func argumentFailure(check func()) (text string) {
	defer func() {
		switch e := recover().(type) {
		case nil:
		case IllegalArgumentException:
			text = "IllegalArgumentException: " + *e.Message()
		case IndexOutOfBoundsException:
			text = "IndexOutOfBoundsException: " + *e.Message()
		default:
			text = "other"
		}
	}()
	check()
	return ""
}
