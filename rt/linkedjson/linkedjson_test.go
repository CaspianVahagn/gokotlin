package linkedjson

import (
	"encoding/json"
	"testing"

	"github.com/CaspianVahagn/gokotlin/rt"
)

type name string

type level int

func (l level) MarshalText() ([]byte, error) { return []byte{'L', byte('0' + l)}, nil }

func (l *level) UnmarshalText(b []byte) error { *l = level(b[1] - '0'); return nil }

func TestMarshal(t *testing.T) {
	for _, c := range []struct {
		v    any
		want string
	}{
		{rt.LinkedMapOf(rt.Entry[string, int]{Key: "z", Value: 1}, rt.Entry[string, int]{Key: "a<", Value: 2}), `{"z":1,"a\u003c":2}`},
		{rt.LinkedMapOf[string, int](), `{}`},
		{(*rt.LinkedMap[string, int])(nil), `null`},
		{rt.LinkedMapOf(rt.Entry[int, []string]{Key: -3, Value: nil}, rt.Entry[int, []string]{Key: 1, Value: []string{"x"}}), `{"-3":null,"1":["x"]}`},
		{rt.LinkedMapOf(rt.Entry[uint8, bool]{Key: 200, Value: true}), `{"200":true}`},
		{rt.LinkedMapOf(rt.Entry[name, *int]{Key: "n", Value: rt.Ptr(4)}), `{"n":4}`},
		{rt.LinkedMapOf(rt.Entry[level, int]{Key: 2, Value: 0}), `{"L2":0}`},
		{struct {
			M *rt.LinkedMap[string, *rt.LinkedSet[int]]
		}{rt.LinkedMapOf(rt.Entry[string, *rt.LinkedSet[int]]{Key: "s", Value: rt.LinkedSetOf(3, 1)})}, `{"M":{"s":[3,1]}}`},
		{rt.HashSetOf(1.5, 0.5), `[1.5,0.5]`},
		{rt.LinkedSetOf[string](), `[]`},
	} {
		got, err := json.Marshal(c.v)
		if err != nil || string(got) != c.want {
			t.Errorf("%s, %v, want %s", got, err, c.want)
		}
	}
	if got, err := json.Marshal(rt.HashMapOf(rt.Entry[float64, int]{Key: 1.5, Value: 1})); err == nil {
		t.Errorf("a Double key: %s", got)
	}
}

func TestUnmarshal(t *testing.T) {
	type doc struct {
		M *rt.LinkedMap[string, int]
		N *rt.LinkedMap[int8, rt.LinkedSet[string]]
		L *rt.LinkedMap[level, int]
		S *rt.LinkedSet[int]
	}
	d := doc{M: rt.LinkedMapOf(rt.Entry[string, int]{Key: "a", Value: 0}, rt.Entry[string, int]{Key: "b", Value: 0})}
	if err := json.Unmarshal([]byte(`{"M":{"z":1,"b":2,"z":3},"N":{"-7":["y","x"]},"L":{"L4":1},"S":[3,1,3]}`), &d); err != nil {
		t.Fatal(err)
	}
	if got := rt.ToString(d.M) + rt.ToString(d.S) + rt.ToString(d.L.Has(4)); got != "{a=0, b=2, z=3}[3, 1]true" {
		t.Error(got)
	}
	if v, ok := d.N.Get(-7); !ok || v.String() != "[y, x]" {
		t.Error(v)
	}
	if err := json.Unmarshal([]byte(`{"M":null}`), &d); err != nil || d.M != nil {
		t.Error(err, d.M)
	}
	for _, bad := range []string{`{"M":[1]}`, `{"M":{"a":"x"}}`, `{"N":{"300":[]}}`, `{"N":{"x":[]}}`, `{"S":{"a":1}}`, `{"S":["a"]}`} {
		if err := json.Unmarshal([]byte(bad), &doc{}); err == nil {
			t.Errorf("%s: no error", bad)
		}
	}
}
