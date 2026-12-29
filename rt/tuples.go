package rt

import "reflect"

// Pair and Triple are Kotlin's kotlin.Pair and kotlin.Triple (S2-08, ADR-0007): immutable tuples that the generated code uses through a pointer
// (`*rt.Pair[int, string]`, like a final class, D11; a nullable Pair is the nil pointer). `Pair(a, b)` is the literal `&rt.Pair[A, B]{...}`, a read
// of `first` the field `First`, and `val (a, b) = p` reads the fields.

// Pair is `Pair<A, B>`.
type Pair[A, B any] struct {
	First  A
	Second B
}

// Triple is `Triple<A, B, C>`.
type Triple[A, B, C any] struct {
	First  A
	Second B
	Third  C
}

// Entry is `Map.Entry<K, V>`: the value that the lambda of `Map.filter` / `mapValues` receives. It is a plain struct passed by value, so the loop
// that visits the entries allocates nothing.
type Entry[K, V any] struct {
	Key   K
	Value V
}

// String is the text of `toString()`: `key=value` (P-481).
func (e Entry[K, V]) String() string {
	return ToString(component(e.Key)) + "=" + ToString(component(e.Value))
}

// Equals is Kotlin's `==` of two entries: equal keys and equal values, whatever the type arguments (P-481).
func (e Entry[K, V]) Equals(other any) bool {
	o, ok := other.(entryParts)
	if !ok || isNilValue(other) {
		return false
	}
	key, value := o.entry()
	return Equals(component(e.Key), key) && Equals(component(e.Value), value)
}

// entryParts is an Entry of any type arguments: its key and value as values of type any.
type entryParts interface{ entry() (any, any) }

func (e Entry[K, V]) entry() (any, any) { return component(e.Key), component(e.Value) }

// ofEntry is the entry e of other type arguments as an Entry[K, V]: Kotlin's Map.Entry<out K, out V> is covariant (Widen).
func (Entry[K, V]) ofEntry(e entryParts) any {
	key, value := e.entry()
	return Entry[K, V]{Key: Widen[K](key), Value: Widen[V](value)}
}

// ofEntryPtr is ofEntry for the box of an entry, a nullable `Map.Entry<K, V>?` (P-778). It is a method of the pointer: Widen may call it on a nil one.
func (*Entry[K, V]) ofEntryPtr(e entryParts) any {
	key, value := e.entry()
	return &Entry[K, V]{Key: Widen[K](key), Value: Widen[V](value)}
}

// HashCode is Kotlin's `key.hashCode() xor value.hashCode()`, in 32 bits also where a hashCode of the program gives more (P-806).
func (e Entry[K, V]) HashCode() int {
	return HashInt(HashCode(component(e.Key)) ^ HashCode(component(e.Value)))
}

// EntrySet is `map.entries` as a whole value (P-481), also a Collection of entries (P-767): a list for the generated code, and equal to another EntrySet as Kotlin's Set of entries is,
// in any order.
type EntrySet[K, V any] []Entry[K, V]

// Equals is Kotlin's `==` of two sets of entries: the same entries, in any order.
func (s EntrySet[K, V]) Equals(other any) bool {
	o, ok := other.(entrySet)
	if !ok || o.size() != len(s) {
		return false
	}
	m := o.hashed()
	// a key twice, with two values (`m.entries + n.entries`): the entries as a whole decide
	if m.Len() != len(s) || s.hashed().Len() != len(s) {
		all := o.whole()
		for _, e := range s {
			if !all.Has(anyEntry(e)) {
				return false
			}
		}
		return true
	}
	if equalsForNull { // the keys of other are asked, and the values of s, as on the JVM (P-712)
		mine := s.hashed()
		for key, value := range m.All() {
			if v, ok := mine.Get(key); !ok || !Equals(v, value) {
				return false
			}
		}
		return true
	}
	for _, e := range s {
		key, value := e.entry()
		if v, ok := m.Get(key); !ok || !Equals(value, v) {
			return false
		}
	}
	return true
}

// Iterator makes the entries an Iterable that is still equal to the entries of another map.
func (s EntrySet[K, V]) Iterator() Iterator[Entry[K, V]] {
	return SliceIterable[Entry[K, V]](s).Iterator()
}

// list and ofList are what Widen makes of an element: the entries of a map as a list of them, a list of entries as a Collection.
func (s EntrySet[K, V]) list() any { return []Entry[K, V](s) }

func (s EntrySet[K, V]) ofList(xs any) any {
	if es, ok := xs.([]Entry[K, V]); ok {
		return EntrySet[K, V](es)
	}
	return nil
}

// entrySet is what an [EntrySet] of any type arguments tells another one.
type entrySet interface {
	size() int
	hashed() *HashMap[any, any]
	whole() *HashMap[any, struct{}]
}

func (s EntrySet[K, V]) size() int { return len(s) }

// anyEntry is e with the type arguments that every entry set can hold.
func anyEntry[K, V any](e Entry[K, V]) Entry[any, any] {
	key, value := e.entry()
	return Entry[any, any]{Key: key, Value: value}
}

// whole is the entries as they are, each by its key and value.
func (s EntrySet[K, V]) whole() *HashMap[any, struct{}] {
	m := HashMapOf[any, struct{}]()
	for _, e := range s {
		m.Put(anyEntry(e), struct{}{})
	}
	return m
}

// EntriesPlus is Kotlin's `plus` and `union` of a set of entries: the entries of s and then those of add, each once, equal by key and value.
func EntriesPlus[K, V any](s EntrySet[K, V], add ...Entry[K, V]) EntrySet[K, V] {
	seen := HashMapOf[any, struct{}]()
	result := make(EntrySet[K, V], 0, len(s)+len(add))
	for _, entries := range [2][]Entry[K, V]{s, add} {
		for _, e := range entries {
			if w := anyEntry(e); !seen.Has(w) {
				seen.Put(w, struct{}{})
				result = append(result, e)
			}
		}
	}
	return result
}

// EntriesMinus is Kotlin's `minus` and `subtract` of a set of entries: those of s that are not in remove.
func EntriesMinus[K, V any](s EntrySet[K, V], remove ...Entry[K, V]) EntrySet[K, V] {
	return keepEntries(s, remove, false)
}

// EntriesIntersect is Kotlin's `intersect` of a set of entries: those of s that are in other as well.
func EntriesIntersect[K, V any](s EntrySet[K, V], other ...Entry[K, V]) EntrySet[K, V] {
	return keepEntries(s, other, true)
}

func keepEntries[K, V any](s EntrySet[K, V], other []Entry[K, V], in bool) EntrySet[K, V] {
	all := EntrySet[K, V](other).whole()
	result := make(EntrySet[K, V], 0, len(s))
	for _, e := range s {
		if all.Has(anyEntry(e)) == in {
			result = append(result, e)
		}
	}
	return result
}

// hashed is the entries by their keys.
func (s EntrySet[K, V]) hashed() *HashMap[any, any] {
	m := HashMapOf[any, any]()
	for _, e := range s {
		m.Put(e.entry())
	}
	return m
}

// HashCode is Kotlin's hash of a Set: the sum of the hashes of the entries.
func (s EntrySet[K, V]) HashCode() int {
	h := 0
	for _, e := range s {
		h += e.HashCode()
	}
	return HashInt(h)
}

// component is the component x of a tuple as the `any` that its text, equality and hash read: a nil slice or map is null (the nil interface) where
// the component's type is a slice or map, the null of a `List<Int>?` component (ADR-0019, P-346; a non-null one is never nil: the program makes
// none, and the tuples of Go results are made non-nil); a component of type Any (an interface) keeps what it holds.
func component[T any](x T) any {
	v := any(x)
	switch v.(type) {
	case nil, int, int8, int16, int32, int64, uint, uint8, uint16, uint32, uint64, float32, float64, string, bool:
		return v // the common components, without the type's kind
	}
	if k := reflect.TypeFor[T]().Kind(); (k == reflect.Slice || k == reflect.Map) && reflect.ValueOf(v).IsNil() && !isValueClass(v) {
		return nil
	}
	return v
}

// isValueClass reports whether the slice or map v is a value class over a list or a map, by its generated methods: its nil is a value (`Ids(null)`),
// the null of a `Ids?` is the nil pointer (P-731).
func isValueClass(v any) bool {
	_, ok := v.(interface {
		Equals(other any) bool
		HashCode() int
		String() string
	})
	return ok
}

// String is the text of `toString()`: `(1, 2)`, each component printed as Kotlin prints it (`null`, `5.0`, ...).
func (p *Pair[A, B]) String() string {
	return "(" + ToString(component(p.First)) + ", " + ToString(component(p.Second)) + ")"
}

// Equals is `equals` of a data class (D20): the other is a Pair too and every component is Equals to its counterpart. The other Pair may have other
// type arguments (P-195): Kotlin's Pair is one class whose type arguments are erased, so a `Pair<Int?, String>` equals the same pair widened to a
// `Pair<Any?, Any>` (a `*Pair[any, any]`, whose first component is the value of the box).
func (p *Pair[A, B]) Equals(other any) bool {
	o, ok := other.(pairParts)
	if !ok || isNilValue(other) {
		return false
	}
	if any(p) == other {
		return true
	}
	first, second := o.parts()
	return Equals(component(p.First), first) && Equals(component(p.Second), second)
}

// pairParts is a *Pair of any type arguments: its components as values of type any (P-195).
type pairParts interface{ parts() (any, any) }

func (p *Pair[A, B]) parts() (any, any) { return component(p.First), component(p.Second) }

// HashCode is Kotlin's `31 * first.hashCode() + second.hashCode()`.
func (p *Pair[A, B]) HashCode() int {
	return HashCombine(HashAny(component(p.First)), HashAny(component(p.Second)))
}

// String is the text of `toString()`: `(1, 2, 3)`.
func (t *Triple[A, B, C]) String() string {
	return "(" + ToString(component(t.First)) + ", " + ToString(component(t.Second)) + ", " + ToString(component(t.Third)) + ")"
}

// Equals is `equals` of a data class (D20), as for Pair also against a Triple of other type arguments (P-195).
func (t *Triple[A, B, C]) Equals(other any) bool {
	o, ok := other.(tripleParts)
	if !ok || isNilValue(other) {
		return false
	}
	if any(t) == other {
		return true
	}
	first, second, third := o.parts()
	return Equals(component(t.First), first) && Equals(component(t.Second), second) && Equals(component(t.Third), third)
}

// tripleParts is a *Triple of any type arguments: its components as values of type any (P-195).
type tripleParts interface{ parts() (any, any, any) }

func (t *Triple[A, B, C]) parts() (any, any, any) {
	return component(t.First), component(t.Second), component(t.Third)
}

// HashCode is Kotlin's hash of a data class of three properties.
func (t *Triple[A, B, C]) HashCode() int {
	return HashCombine(HashCombine(HashAny(component(t.First)), HashAny(component(t.Second))), HashAny(component(t.Third)))
}

// HashAny is `x.hashCode()` of a value of type Any? that is a Kotlin primitive, a collection, a Pair or Triple, or a class with a HashCode method; null is 0. The box
// of a value type (`Int?`, a `*int`) hashes as its value, which it equals (P-195: a component of a tuple and of its widened copy). Any other value has
// no hash that is Kotlin's (the identity hash), so it hashes to 0.
func HashAny(v any) int {
	if isNilValue(v) {
		return 0
	}
	v = unbox(unOpt(v))
	switch x := v.(type) {
	case interface{ HashCode() int }:
		return x.HashCode()
	case int:
		return HashInt(x)
	case int64:
		return HashLong(x)
	case rune:
		return HashChar(x)
	case bool:
		return HashBool(x)
	case float64:
		return HashDouble(x)
	case float32:
		return HashFloat(x)
	case string:
		return HashString(x)
	}
	if rv, ok := collectionOf(v); ok {
		return collectionHash(rv, NullsAll)
	}
	h, _ := definedHash(reflect.ValueOf(v))
	return h
}

// isPair and isTriple are the marker methods of the tuples: a Go type of an uninstantiated generic type cannot be tested for (`x is Pair<*, *>`
// has no type arguments to name), so IsPair / IsTriple test for the method (S3-27).
func (p *Pair[A, B]) isPair()        {}
func (t *Triple[A, B, C]) isTriple() {}

// IsPair is `x is Pair<*, *>` (S3-27): a *Pair of any type arguments, and not a nil pointer.
func IsPair(v any) bool {
	_, ok := v.(interface{ isPair() })
	return ok && !isNilValue(v)
}

// IsTriple is `x is Triple<*, *, *>` (S3-27): a *Triple of any type arguments, and not a nil pointer.
func IsTriple(v any) bool {
	_, ok := v.(interface{ isTriple() })
	return ok && !isNilValue(v)
}

// Widen is the value v as the type T of a supertype of its static type (S3-27, Q125): a component of a tuple that is copied with WidenPair. A nil
// value (also a typed nil pointer) is the zero T, which is nil for an interface and for a pointer. A value whose nullable form is a box (`String`
// as `String?`: a string as a *string, `Int` as `Int?`, ADR-0019) is a pointer to a copy of it, as rt.Ptr makes it (P-190). Where T is an interface
// (`Any`, an interface of the program), v is the value Kotlin holds there (P-222, Q569): a box (`*int` of an `Int?`, `*Label` of a value class, also
// `*Ids` of a value class over a list, P-228) is the value inside it, an Opt (a `T?` of a generic declaration) its value; an interface never holds a box,
// so `x is Int` / `x is Label` see the value.
func Widen[T any](v any) T {
	var zero T
	if isNilValue(v) {
		return zero
	}
	// where T is an interface type (the zero value of any other type is a non-nil interface value), v is the value Kotlin holds there: the value of a
	// box when that value is a T, the value of an Opt; the box of a type whose methods are on the pointer only (its value is no T) stays the pointer
	if any(zero) == nil {
		switch t := reflect.TypeOf(v); t.Kind() {
		case reflect.Pointer:
			// the value of a box: a Kotlin primitive or an enum, or a value class, also one over a list or a map (P-228); a class pointer (every element of a
			// widened list of classes) pays only the kind test, as before (P-222)
			e := t.Elem()
			if k := e.Kind(); k != reflect.Struct && (isScalarKind(k) || isCollectionValueClass(e, k)) && e.Implements(reflect.TypeFor[T]()) {
				v = reflect.ValueOf(v).Elem().Interface()
			}
		case reflect.Struct:
			if o, ok := v.(optValue); ok {
				v = o.optAny()
			}
		}
	}
	if t, ok := assert[T](v); ok {
		return t
	}
	if box := reflect.TypeFor[T](); box.Kind() == reflect.Pointer && reflect.TypeOf(v) == box.Elem() {
		p := reflect.New(box.Elem())
		p.Elem().Set(reflect.ValueOf(v))
		return p.Interface().(T)
	}
	if e, ok := v.(entryParts); ok {
		if w, ok := any(zero).(interface{ ofEntryPtr(e entryParts) any }); ok {
			return w.ofEntryPtr(e).(T)
		}
		if w, ok := any(zero).(interface{ ofEntry(e entryParts) any }); ok {
			return w.ofEntry(e).(T)
		}
	}
	if e, ok := v.(indexedParts); ok {
		if w, ok := any(zero).(interface{ ofIndexedPtr(v indexedParts) any }); ok {
			return w.ofIndexedPtr(e).(T)
		}
		if w, ok := any(zero).(interface{ ofIndexed(v indexedParts) any }); ok {
			return w.ofIndexed(e).(T)
		}
	}
	if s, ok := v.(interface{ list() any }); ok {
		if t, ok := s.list().(T); ok {
			return t
		}
	}
	if s, ok := any(zero).(interface{ ofList(any) any }); ok {
		if t, ok := s.ofList(v).(T); ok {
			return t
		}
	}
	return v.(T) // no conversion of Kotlin: the panic of the type assertion
}

// WidenPair is the Pair p as a Pair of the type arguments A2 and B2 that are wider than its own (S3-27, Q125): Kotlin's Pair<out A, out B> is
// covariant, Go's generic types are not, so the tuple is copied (it is immutable: the copy is as good as the original).
func WidenPair[A2, B2, A, B any](p *Pair[A, B]) *Pair[A2, B2] {
	if p == nil {
		return nil
	}
	return &Pair[A2, B2]{First: Widen[A2](p.First), Second: Widen[B2](p.Second)}
}

// WidenTriple is WidenPair for Triple.
func WidenTriple[A2, B2, C2, A, B, C any](t *Triple[A, B, C]) *Triple[A2, B2, C2] {
	if t == nil {
		return nil
	}
	return &Triple[A2, B2, C2]{First: Widen[A2](t.First), Second: Widen[B2](t.Second), Third: Widen[C2](t.Third)}
}

// IndexedValue is Kotlin's `IndexedValue<T>` (P-129, Q435): the element `xs.withIndex()` yields to `map { }` / `filter { }`. A struct value, like Entry.
type IndexedValue[T any] struct {
	Index int
	Value T
}

// String is the text of `toString()`: `IndexedValue(index=0, value=a)`.
func (v IndexedValue[T]) String() string {
	return "IndexedValue(index=" + ToString(v.Index) + ", value=" + ToString(component(v.Value)) + ")"
}

// Equals is Kotlin's `==` of the data class (P-812): equal indices and equal values, whatever the type arguments.
func (v IndexedValue[T]) Equals(other any) bool {
	o, ok := other.(indexedParts)
	if !ok || isNilValue(other) {
		return false
	}
	index, value := o.indexed()
	return v.Index == index && Equals(component(v.Value), value)
}

// HashCode is Kotlin's `31 * index.hashCode() + value.hashCode()`.
func (v IndexedValue[T]) HashCode() int {
	return HashCombine(HashInt(v.Index), HashAny(component(v.Value)))
}

// indexedParts is an IndexedValue of any type argument: its index, and its value as a value of type any.
type indexedParts interface{ indexed() (int, any) }

func (v IndexedValue[T]) indexed() (int, any) { return v.Index, component(v.Value) }

// ofIndexed is the value v of another type argument as an IndexedValue[T]: Kotlin's IndexedValue<out T> is covariant (Widen).
func (IndexedValue[T]) ofIndexed(v indexedParts) any {
	index, value := v.indexed()
	return IndexedValue[T]{Index: index, Value: Widen[T](value)}
}

// ofIndexedPtr is ofIndexed for the box, a nullable `IndexedValue<T>?`. It is a method of the pointer: Widen may call it on a nil one.
func (*IndexedValue[T]) ofIndexedPtr(v indexedParts) any {
	index, value := v.indexed()
	return &IndexedValue[T]{Index: index, Value: Widen[T](value)}
}

// WithIndex is `xs.withIndex()` of a list used as a value: a new list of the index / element pairs, never nil.
func WithIndex[T any](xs []T) []IndexedValue[T] {
	out := make([]IndexedValue[T], len(xs))
	for i, x := range xs {
		out[i] = IndexedValue[T]{Index: i, Value: x}
	}
	return out
}
