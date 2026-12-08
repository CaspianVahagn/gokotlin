package rt

import "testing"

func TestOpt(t *testing.T) {
	n := 4
	cases := []struct {
		name  string
		opt   Opt[int]
		null  bool
		text  string
		ptrIs bool
	}{
		{"zero", Opt[int]{}, true, "null", false},
		{"none", None[int](), true, "null", false},
		{"some", Some(7), false, "7", true},
		{"zero value present", Some(0), false, "0", true},
		{"box", OptBox(&n), false, "4", true},
		{"nil box", OptBox[int](nil), true, "null", false},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if tc.opt.IsNull() != tc.null || IsNil(tc.opt) != tc.null {
				t.Fatalf("null = %v, want %v", tc.opt.IsNull(), tc.null)
			}
			if got := ToString(tc.opt); got != tc.text {
				t.Fatalf("ToString = %q, want %q", got, tc.text)
			}
			if (tc.opt.Ptr() != nil) != tc.ptrIs {
				t.Fatalf("Ptr = %v", tc.opt.Ptr())
			}
		})
	}
}

func TestOptNilAndEquals(t *testing.T) {
	var p *struct{}
	if !OptNil(p).IsNull() || OptNil(&struct{}{}).IsNull() {
		t.Fatalf("OptNil must treat a typed nil pointer as null")
	}
	if !Equals(Some(3), Some(3)) || Equals(Some(3), None[int]()) || !Equals(None[int](), nil) {
		t.Fatalf("Equals of Opt values")
	}
	if HashCode(None[int]()) != 0 || HashCode(Some(5)) != HashCode(5) {
		t.Fatalf("HashCode of Opt values")
	}
}

func TestOptGetNull(t *testing.T) {
	defer func() {
		if _, ok := recover().(NullPointerException); !ok {
			t.Fatalf("Get of a null did not throw NullPointerException")
		}
	}()
	None[int]().Get()
}

func TestLookupOpt(t *testing.T) {
	m := map[string]int{"a": 0}
	if o := LookupOpt(m, "a"); o.IsNull() || o.Get() != 0 {
		t.Errorf("LookupOpt present = %v, want Some(0)", o)
	}
	if o := LookupOpt(m, "b"); !o.IsNull() {
		t.Errorf("LookupOpt missing = %v, want null", o)
	}
}
