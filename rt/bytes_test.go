package rt

import (
	"encoding/json"
	"fmt"
	"testing"
)

func TestByteViews(t *testing.T) {
	tests := []struct {
		name string
		in   []int8
	}{
		{"nil stays nil", nil},
		{"empty", []int8{}},
		{"signed bytes", []int8{1, -56, 127, -128}},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			b := Bytes(tc.in)
			if (b == nil) != (tc.in == nil) || len(b) != len(tc.in) {
				t.Fatalf("Bytes(%v) = %v", tc.in, b)
			}
			for i, x := range tc.in {
				if b[i] != byte(x) {
					t.Fatalf("Bytes(%v)[%d] = %d, want %d", tc.in, i, b[i], byte(x))
				}
			}
			back := Int8s(b)
			if (back == nil) != (tc.in == nil) || fmt.Sprint(back) != fmt.Sprint(tc.in) {
				t.Fatalf("Int8s(Bytes(%v)) = %v", tc.in, back)
			}
			if len(tc.in) > 0 {
				// the same memory: a write through the view is seen by the array
				b[0] = 200
				if tc.in[0] != -56 {
					t.Fatalf("a write through Bytes is not seen: %v", tc.in)
				}
			}
		})
	}
}

func TestByteViewKeepsCapacity(t *testing.T) {
	s := make([]int8, 2, 8)
	b := Bytes(s)
	if cap(b) != 8 || len(b) != 2 {
		t.Fatalf("len %d cap %d, want 2 8", len(b), cap(b))
	}
	// an append within the capacity writes into the array the Kotlin side holds
	b = append(b, 7)
	if s[:3][2] != 7 {
		t.Fatalf("append wrote elsewhere: %v", s[:3])
	}
}

func TestBytesPtr(t *testing.T) {
	tests := []struct {
		name   string
		assign []byte
		want   string
	}{
		{"a Go function assigns a new slice", []byte("blob"), "[98 108 111 98]"},
		{"and nil", nil, "[]"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			ct := []int8{9}
			p := BytesPtr(&ct)
			*p = tc.assign
			if fmt.Sprint(ct) != tc.want || (ct == nil) != (tc.assign == nil) {
				t.Fatalf("ct = %v, want %s", ct, tc.want)
			}
		})
	}
	if BytesPtr(nil) != nil {
		t.Fatal("BytesPtr(nil) is not nil")
	}
}

func TestInt8sPtr(t *testing.T) {
	tests := []struct {
		name   string
		assign []int8
		want   string
	}{
		{"Kotlin assigns a new array", []int8{98, -1}, "[98 255]"},
		{"and null", nil, "[]"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			field := []byte{9}
			p := Int8sPtr(&field)
			*p = tc.assign
			if fmt.Sprint(field) != tc.want || (field == nil) != (tc.assign == nil) {
				t.Fatalf("field = %v, want %s", field, tc.want)
			}
			if BytesPtr(p) != &field {
				t.Fatal("BytesPtr(Int8sPtr(p)) is not p")
			}
		})
	}
	if Int8sPtr(nil) != nil {
		t.Fatal("Int8sPtr(nil) is not nil")
	}
}

func TestBytesAsAny(t *testing.T) {
	tests := []struct {
		name     string
		in       any
		wantType string
		wantJSON string
	}{
		{"a ByteArray is a []byte", any(Bytes([]int8{120})), "[]uint8", `"eA=="`},
		{"a ByteArray? holding bytes", BytesOrNil([]int8{120}), "[]uint8", `"eA=="`},
		{"a null ByteArray? is the nil interface", BytesOrNil(nil), "<nil>", "null"},
		{"a List<ByteArray>", BytesList([][]int8{{120}}), "[][]uint8", `["eA=="]`},
		{"a Map<String, ByteArray>", BytesValues(map[string][]int8{"k": {120}}), "map[string][]uint8", `{"k":"eA=="}`},
		{"a nil map stays nil", BytesValues[string](nil), "map[string][]uint8", "null"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := fmt.Sprintf("%T", tc.in); got != tc.wantType {
				t.Fatalf("%%T = %s, want %s", got, tc.wantType)
			}
			j, err := json.Marshal(tc.in)
			if err != nil || string(j) != tc.wantJSON {
				t.Fatalf("json = %s (%v), want %s", j, err, tc.wantJSON)
			}
		})
	}
}

func TestUnbytes(t *testing.T) {
	arr := []int8{1, -1}
	tests := []struct {
		name      string
		in        any
		wantBytes bool
		want      string
	}{
		{"a Go []byte is the ByteArray view", []byte{1, 255}, true, "[1 -1]"},
		{"a []int8 as it is", arr, true, "[1 -1]"},
		{"a string is no ByteArray", "x", false, "x"},
		{"null", nil, false, "<nil>"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			got := Unbytes(tc.in)
			if Is[[]int8](got) != tc.wantBytes || fmt.Sprint(got) != tc.want {
				t.Fatalf("Unbytes(%v) = %v (%T)", tc.in, got, got)
			}
		})
	}
	if v := As[[]int8](Unbytes([]byte("x")), "ByteArray"); len(v) != 1 || v[0] != 120 {
		t.Fatalf("As = %v", v)
	}
}

func TestByteArrayInAnyIsKotlins(t *testing.T) {
	// a ByteArray that went to Go as an `Any` is equal to the Kotlin array it is and hashes as it; its text is the one of a `List<UByte>`, the same Go value (P-481)
	arr := []int8{1, -56}
	tests := []struct {
		name, text string
		a          any
	}{
		{"the []byte view", "[1, 200]", Bytes(arr)},
		{"the []int8 itself", "[1, -56]", arr},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := ToString(tc.a); got != tc.text {
				t.Fatalf("ToString = %s", got)
			}
			if !Equals(tc.a, arr) || !Equals(arr, tc.a) {
				t.Fatal("not equal to the array")
			}
			if HashCode(tc.a) != HashCode(arr) {
				t.Fatal("hash differs from the array's")
			}
		})
	}
}

func TestCastsSeeBytesAsByteArray(t *testing.T) {
	// a cast to a type parameter whose argument is ByteArray (`a as T`, the []int8) of an Any that holds the []byte view
	view := Bytes([]int8{120, -1})
	tests := []struct {
		name string
		got  func() ([]int8, bool)
	}{
		{"AsView", func() ([]int8, bool) { return AsView[[]int8](view, "T"), true }},
		{"AsOrNilView", func() ([]int8, bool) { v := AsOrNilView[[]int8](view); return v, v != nil }},
		{"AsPtrOrNil", func() ([]int8, bool) { p := AsPtrOrNil[[]int8](view); return *p, p != nil }},
		{"AsOpt", func() ([]int8, bool) { o := AsOpt[[]int8](view); return o.Value(), o.ok }},
		{"AsOrNilCast", func() ([]int8, bool) { return AsOrNilCast[[]int8](view, "T"), true }},
		{"Widen", func() ([]int8, bool) { return Widen[[]int8](view), true }},
		{"IsView", func() ([]int8, bool) { return nil, IsView[[]int8](view) && IsOrNil[[]int8](view) }},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			v, ok := tc.got()
			if !ok || (v != nil && fmt.Sprint(v) != "[120 -1]") {
				t.Fatalf("%v %v", v, ok)
			}
		})
	}
	// another type is still no ByteArray, and a []int8 is no []byte
	if IsView[[]int8]("x") || AsOrNilView[[]int8](42) != nil || IsView[[]byte]([]int8{1}) {
		t.Fatal("the fallback accepted another type")
	}
	// P-369: the plain forms are Go's assertion and see no view (the emitter picks the View forms for a type parameter or ByteArray target)
	if Is[[]int8](view) || AsOrNil[[]int8](view) != nil {
		t.Fatal("the plain forms accepted the []byte view")
	}
}

func TestUnsafeStringAndBytes(t *testing.T) {
	b := []int8{104, 105, -61, -87}
	s := UnsafeString(b)
	if s != "hié" {
		t.Fatalf("UnsafeString = %q", s)
	}
	b[0] = 72 // the string shares the memory
	if s != "Hié" {
		t.Fatalf("string does not alias: %q", s)
	}
	if UnsafeString(nil) != "" || UnsafeString([]int8{}) != "" {
		t.Fatal("empty")
	}
	lit := "abc"
	u := UnsafeBytes(lit)
	if len(u) != 3 || cap(u) != 3 || u[0] != 97 || u[2] != 99 {
		t.Fatalf("UnsafeBytes = %v cap %d", u, cap(u))
	}
	if e := UnsafeBytes(""); e == nil || len(e) != 0 {
		t.Fatalf("empty = %v", e)
	}
}

func TestAppendString(t *testing.T) {
	b := AppendString(nil, "hé")
	b = AppendString(b, "!")
	if got := DecodeToString(b); got != "hé!" {
		t.Fatalf("got %q", got)
	}
}

func TestByteBuilder(t *testing.T) {
	b := NewByteBuilder(2)
	b.AppendByte(97)
	b.AppendBytes([]int8{98, 99})
	b.AppendRange([]int8{1, 100, 101, 2}, 1, 3)
	b.AppendString("é")
	if got := DecodeToString(b.Bytes()); got != "abcdeé" || b.Len() != 7 {
		t.Fatalf("got %q len %d", got, b.Len())
	}
	if c := b.Bytes(); cap(c) != len(c) {
		t.Fatalf("view capacity %d", cap(c))
	}
	cp := b.Copy()
	b.Clear()
	if b.Len() != 0 || DecodeToString(cp) != "abcdeé" {
		t.Fatal("clear / copy")
	}
	b.AppendString("Z")
	if DecodeToString(b.Bytes()) != "Z" || DecodeToString(cp) != "abcdeé" {
		t.Fatal("reuse")
	}
}

func TestByteArraySearchAndEquality(t *testing.T) {
	b := []int8{1, 2, -3, 2}
	for _, c := range []struct {
		name string
		got  int
		want int
	}{
		{"first", IndexByte(b, 2), 1},
		{"last", LastIndexByte(b, 2), 3},
		{"negative", IndexByte(b, -3), 2},
		{"absent", IndexByte(b, 9), -1},
		{"absent last", LastIndexByte(b, 9), -1},
		{"nil", IndexByte(nil, 1), -1},
		{"empty", LastIndexByte([]int8{}, 1), -1},
	} {
		if c.got != c.want {
			t.Errorf("%s: got %d, want %d", c.name, c.got, c.want)
		}
	}
	if !EqualBytes(nil, []int8{}) || !EqualBytes(b, []int8{1, 2, -3, 2}) || EqualBytes(b, b[:3]) || EqualBytes(b, []int8{1, 2, 3, 2}) {
		t.Error("EqualBytes")
	}
}
