package rt

import (
	"fmt"
	"math"
	"testing"
)

type typedID int

func (v typedID) String() string    { return fmt.Sprintf("ID(%d)", int(v)) }
func (v typedID) HashCode() int     { return HashInt(int(v)) }
func (v typedID) Equals(o any) bool { x, ok := Unboxed[typedID](o); return ok && x == v }

// keyedPoint is a data class and keyedPointKey the struct that a Go map stores for it (P-18).
type keyedPoint struct{ x int }

func (p *keyedPoint) Equals(o any) bool { q, ok := o.(*keyedPoint); return ok && q.x == p.x }
func (p *keyedPoint) HashCode() int     { return HashInt(p.x) }

type keyedPointKey struct{ x int }

func (k keyedPointKey) AsValue() *keyedPoint { return &keyedPoint{k.x} }
func (k keyedPointKey) HashCode() int        { return k.AsValue().HashCode() }

type set[K comparable] = map[K]struct{}

// TestEqualsOfCollectionTypes compares every pair of the values of a group: Kotlin's equality of two collections depends on their elements, not on the Go type that
// the static element type gave them (P-481, Q1186). Two values of the same class (the number) are equal and have one hash, two of different ones are not.
func TestEqualsOfCollectionTypes(t *testing.T) {
	nan := math.NaN()
	groups := []struct {
		name   string
		values []any
		class  []int
	}{
		{"lists of numbers",
			[]any{[]int{1, 2}, []*int{Ptr(1), Ptr(2)}, []any{1, 2}, &[]int{1, 2}, []int64{1, 2}, []any{int64(1), int64(2)}, []*int64{Ptr(int64(1)), Ptr(int64(2))}, []any{1, int64(2)}, []int{2, 1}, []int{1}, []any{1, nil}, []*int{Ptr(1), nil}, []typedID{1, 2}, []any{typedID(1), typedID(2)}, []*typedID{Ptr(typedID(1)), Ptr(typedID(2))}},
			[]int{1, 1, 1, 1, 2, 2, 2, 3, 4, 5, 6, 6, 7, 7, 7}},
		{"empty lists, sets and maps",
			[]any{[]int{}, []any{}, []string{}, &[]int{}, []byte{}, []int8{}, set[int]{}, set[string]{}, HashSetOf[[]int](), map[string]int{}, map[int]any{}, HashMapOf[[]int, int]()},
			[]int{1, 1, 1, 1, 1, 1, 2, 2, 2, 3, 3, 3}},
		{"floats", []any{[]float64{nan, 0}, []any{nan, 0.0}, []*float64{Ptr(otherNaN()), Ptr(0.0)}, []float64{nan, math.Copysign(0, -1)}, []float32{float32(nan), 0}}, []int{1, 1, 1, 2, 3}},
		{"nested lists", []any{[][]int{{1}, {}}, []any{[]any{1}, []string{}}, [][]*int{{Ptr(1)}, {}}, []*[]int{{1}, {}}, []any{set[int]{1: {}}, set[int]{}}}, []int{1, 1, 1, 1, 2}},
		{"null in nested lists", []any{[][]int{nil, {1}}, []any{nil, []int{1}}, []*[]int{nil, {1}}, [][]int{{}, {1}}, []any{[]int{}, []any{1}}}, []int{1, 1, 1, 2, 2}},
		{"bytes", []any{[]uint8{200}, []any{uint8(200)}, []*uint8{Ptr(uint8(200))}, []int8{-56}, []any{int8(-56)}}, []int{1, 1, 1, 2, 2}},
		{"maps", []any{map[string]int{"a": 1, "b": 2}, map[string]*int{"a": Ptr(1), "b": Ptr(2)}, map[string]any{"a": 1, "b": 2}, map[string]int{"a": 2, "b": 1}, map[string]any{"a": 1, "c": 2}, map[string]any{"a": 1, "b": int64(2)}, map[typedColor]any{1: 1, 2: 2}}, []int{1, 1, 1, 2, 3, 4, 5}},
		{"maps of nullable lists", []any{map[int][]int{1: nil}, map[int]any{1: nil}, map[int][]int{1: {}}}, []int{1, 1, 2}},
		{"sets of numbers", []any{set[int]{1: {}, 2: {}}, set[int64]{1: {}, 2: {}}, HashSetOf[any](1, 2), HashSetOf(Ptr(2), Ptr(1)), HashSetOf[any](1, int64(2)), []int{1, 2}, HashSetOf(1.0, 2.0)}, []int{1, 2, 1, 1, 3, 4, 5}},
		{"sets of lists", []any{HashSetOf([]int{1}, []int{2}), HashSetOf([]any{2}, []any{1}), HashSetOf([]*int{Ptr(1)}, []*int{Ptr(2)}), HashSetOf([]int64{1}, []int64{2})}, []int{1, 1, 1, 2}},
		{"keys that are data classes",
			[]any{set[keyedPointKey]{{1}: {}, {2}: {}}, HashSetOf[any](&keyedPoint{2}, &keyedPoint{1}), HashSetOf(&keyedPoint{1}, &keyedPoint{2}), set[PairKey[int, int]]{{1, 2}: {}}, HashSetOf(&Pair[*int, int]{Ptr(1), 2}), HashSetOf(&Pair[any, int]{1, 2}), set[PairKey[int, typedID]]{{1, 2}: {}}},
			[]int{1, 1, 1, 2, 2, 2, 3}},
		{"hashed maps", []any{HashMapOf(Entry[[]int, int]{[]int{1}, 1}), HashMapOf(Entry[[]any, any]{[]any{1}, 1}), HashMapOf(Entry[[]*int, *int]{[]*int{Ptr(1)}, Ptr(1)}), HashMapOf(Entry[[]int, int]{[]int{1}, 2}), HashSetOf([]int{1})}, []int{1, 1, 1, 2, 3}},
		{"a hashed map and a Go map", []any{HashMapOf(Entry[any, any]{&keyedPoint{1}, 1}), map[keyedPointKey]int{{1}: 1}, map[keyedPointKey]any{{1}: 2}, map[keyedPointKey]*int{{1}: Ptr(1)}}, []int{1, 1, 2, 1}},
		{"pairs of lists", []any{MakePair([]int{1}, 1), MakePair([]any{1}, any(1)), MakePair([]*int{Ptr(1)}, Ptr(1)), MakePair([]int{2}, 1)}, []int{1, 1, 1, 2}},
	}
	for _, g := range groups {
		t.Run(g.name, func(t *testing.T) {
			for i, a := range g.values {
				for j, b := range g.values {
					want := g.class[i] == g.class[j]
					if got := Equals(a, b); got != want {
						t.Errorf("Equals(%T %s, %T %s) = %v, want %v", a, ToString(a), b, ToString(b), got, want)
					}
					if got := EqualsNulls(a, b, NullsAll, NullsAll); got != want {
						t.Errorf("EqualsNulls(%T %s, %T %s) = %v, want %v", a, ToString(a), b, ToString(b), got, want)
					}
					if want && HashCode(a) != HashCode(b) {
						t.Errorf("hashes of the equal %T and %T %s differ: %d and %d", a, b, ToString(a), HashCode(a), HashCode(b))
					}
				}
			}
		})
	}
}

// A `[]byte` in an `Any` and the `[]int8` of the same ByteArray are one array; a list of unsigned bytes is no list of signed ones with the same bits.
func TestEqualsOfBytes(t *testing.T) {
	arr := []int8{-56}
	for _, tt := range []struct {
		name string
		a, b any
		want bool
	}{
		{"the array and its view", arr, Bytes(arr), true},
		{"another array", arr, []byte{200}, false},
		{"List<UByte>, List<Byte>", []uint8{200}, []int8{-56}, false},
		{"List<List<UByte>>, List<List<Byte>>", [][]uint8{{200}}, [][]int8{{-56}}, false},
	} {
		t.Run(tt.name, func(t *testing.T) {
			if Equals(tt.a, tt.b) != tt.want || Equals(tt.b, tt.a) != tt.want {
				t.Errorf("Equals is not %v", tt.want)
			}
		})
	}
	if !Same(arr, Bytes(arr)) || Same(arr, []byte{200}) {
		t.Error("Same of an array and its view")
	}
}

func BenchmarkEqualsOfTypes(b *testing.B) {
	n := 100
	ints, boxes, anys := make([]int, n), make([]*int, n), make([]any, n)
	for i := range n {
		ints[i], boxes[i], anys[i] = i, Ptr(i), i
	}
	for _, bb := range []struct {
		name string
		a, b any
	}{{"ints ints", ints, ints}, {"ints boxes", ints, boxes}, {"ints anys", ints, anys}, {"anys anys", anys, anys}} {
		b.Run(bb.name, func(b *testing.B) {
			b.ReportAllocs()
			for b.Loop() {
				if !Equals(bb.a, bb.b) {
					b.Fatal("not equal")
				}
			}
		})
	}
}

func TestEntrySetEquals(t *testing.T) {
	a := Entries(map[int][]int{1: {1}, 2: {1}})
	for i := 0; i < 20; i++ { // the order of a Go map is random
		if !Equals(a, Entries(map[int][]any{2: {1}, 1: {1}})) || Equals(a, Entries(map[int][]int{1: {1}, 2: {2}})) || Equals(a, Entries(map[int][]int{1: {1}})) {
			t.Fatal("the entries of a map are a set")
		}
	}
	if h, s := HashCode(a), ToString(a[:1]); h != 67 || s != "[1=[1]]" && s != "[2=[1]]" {
		t.Errorf("hash %d, text %s", h, s)
	}
}

// A list of the entries is no Set, in any order, on either side and as an element (P-767).
func TestEntrySetAndList(t *testing.T) {
	a := Entries(map[int]string{1: "a"})
	l := append([]Entry[int, string]{}, a...)
	if Equals(a, l) || Equals(l, a) || Equals([]any{a}, []any{l}) || Equals([]any{l}, []any{a}) || !Equals(l, append([]Entry[int, string]{}, a...)) {
		t.Error("the entries of a map are not equal to a list of them")
	}
	if Equals(EntrySet[int, string]{}, []Entry[int, string]{}) || Equals([]Entry[int, string]{}, EntrySet[int, string]{}) {
		t.Error("no entries are not equal to an empty list")
	}
	if it := a.Iterator(); !it.HasNext() || it.Next() != l[0] || it.HasNext() {
		t.Error("the iterator of the entries")
	}
}

// Widen makes entries of other type arguments, and a list of entries a Collection of them and back (P-767); a nil box of an entry
// stays nil (P-778).
func TestWidenEntries(t *testing.T) {
	a := Entries(map[int]string{1: "a"})
	l := append([]Entry[int, string]{}, a...)
	if e := Widen[Entry[int, any]](a[0]); e.Key != 1 || e.Value != "a" {
		t.Errorf("entry %v", e)
	}
	if e := Widen[*Entry[int, any]](a[0]); e == nil || e.Key != 1 || e.Value != "a" {
		t.Errorf("box of an entry %v", e)
	}
	if e := Widen[*Entry[any, *string]](&a[0]); e == nil || e.Key != 1 || *e.Value != "a" {
		t.Errorf("box of a box %v", e)
	}
	if e := Widen[Entry[int, any]](&a[0]); e.Key != 1 || e.Value != "a" {
		t.Errorf("entry of a box %v", e)
	}
	if e := Widen[*Entry[int, any]]((*Entry[int, string])(nil)); e != nil {
		t.Errorf("null %v", e)
	}
	if xs := Widen[[]Entry[int, string]](a); len(xs) != 1 || !Equals(xs, l) {
		t.Errorf("list %v", xs)
	}
	if es := Widen[EntrySet[int, string]](l); !Equals(es, a) {
		t.Errorf("entries %v", es)
	}
	defer func() {
		if recover() == nil {
			t.Error("entries as a list of other elements")
		}
	}()
	Widen[[]int](a)
}

func TestEqualArrayCollections(t *testing.T) {
	i, j := []int{1}, []int{1}
	if !EqualArrayLists([][]int{i}, [][]int{i}) || EqualArrayLists([][]int{i}, [][]int{j}) || EqualArrayLists[int](nil, [][]int{}) || !EqualArrayLists[int](nil, nil) {
		t.Error("lists of arrays compare the arrays by identity, nil is null")
	}
	a, b := map[string][]int{"a": i}, map[string][]int{"a": j}
	if !EqualArrayMaps(a, a) || EqualArrayMaps(a, b) || EqualArrayMaps(nil, map[string][]int{}) {
		t.Error("maps of arrays compare the arrays by identity, nil is null")
	}
}

// The sets that `plus`, `minus` and `intersect` of the entries give (P-772): each entry once, equal by key and value; a key may be there with two values.
func TestEntrySetOperations(t *testing.T) {
	a := EntrySet[string, []int]{{Key: "a", Value: []int{1}}, {Key: "b", Value: []int{2}}}
	b := []Entry[string, []int]{{Key: "a", Value: []int{3}}, {Key: "b", Value: []int{2}}}
	u := EntriesPlus(a, b...)
	if len(u) != 3 || u[2].Key != "a" {
		t.Errorf("plus %v", u)
	}
	if w := EntriesPlus(EntrySet[string, []int](b), a...); !Equals(u, w) || !Equals(w, u) || u.HashCode() != w.HashCode() {
		t.Errorf("plus in the other order %v", w)
	}
	other := EntrySet[string, []int]{a[0], a[1], {Key: "c", Value: []int{3}}}
	if Equals(u, other) || Equals(other, u) || Equals(u, a) || Equals(a, u) {
		t.Error("sets of other entries are equal")
	}
	if m := EntriesMinus(a, b...); len(m) != 1 || m[0].Key != "a" {
		t.Errorf("minus %v", m)
	}
	if i := EntriesIntersect(a, b...); len(i) != 1 || i[0].Key != "b" {
		t.Errorf("intersect %v", i)
	}
	if e := EntriesMinus(a, a...); e == nil || len(e) != 0 {
		t.Errorf("minus of all %v", e)
	}
	linked := LinkedMapOf(Entry[string, int]{Key: "a", Value: 1}, Entry[string, int]{Key: "b", Value: 2})
	view := linked.EntryView()
	same := EntrySet[string, int]{{Key: "b", Value: 2}, {Key: "a", Value: 1}}
	if !Equals(same, view) || !Equals(view, same) || Equals(EntriesPlus(same, Entry[string, int]{Key: "a", Value: 3}), view) {
		t.Error("the entries of a linked map")
	}
}
