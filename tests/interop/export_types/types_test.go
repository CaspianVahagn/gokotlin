package types_test

import (
	"errors"
	"sort"
	"strings"
	"testing"

	"example.com/export_types/gen/extras"
	"example.com/export_types/gen/shapes"
	"github.com/CaspianVahagn/gokotlin/rt"
)

// One test per row of the table of shapes in docs/dialect.md ("Export to Go").

// class P(...): NewP(...) *P, the properties are fields (ADR-0030 #7)
func TestClassConstructorAndFields(t *testing.T) {
	p := shapes.NewPoint(1, 2)
	if p.X != 1 || p.Y != 2 || p.Sum() != 3 {
		t.Fatalf("Point: %+v", p)
	}
	p.MoveBy(5)
	p.Y = 10 // a var is a field Go may write
	if p.Sum() != 11 {
		t.Errorf("Sum = %d", p.Sum())
	}
}

// a property with a custom getter is a method, not a field
func TestCustomGetterIsMethod(t *testing.T) {
	temp := shapes.NewTemperature(100)
	if temp.Fahrenheit() != 212 || temp.Celsius != 100 {
		t.Errorf("Temperature: %d, %d", temp.Fahrenheit(), temp.Celsius)
	}
}

// class P private constructor + companion fun create(): the constructor is unexported, the companion function is PCreate (ADR-0030 #14)
func TestPrivateConstructorCompanion(t *testing.T) {
	m := shapes.MeterCreate(7)
	if m.Value != 7 {
		t.Errorf("Meter.Value = %d", m.Value)
	}
}

// class Box<T>: NewBox[T]; a generic member is a package function Box_map (methods cannot have type parameters)
func TestGenerics(t *testing.T) {
	b := shapes.NewBox(21)
	doubled := shapes.Box_map(b, func(n int) string { return strings.Repeat("x", n/7) })
	if doubled.Get() != "xxx" || b.Get() != 21 || b.Item != 21 {
		t.Errorf("Box: %v %v", doubled.Item, b.Item)
	}
	if shapes.FirstOr([]string{}, "d") != "d" || shapes.FirstOr([]int{4}, 0) != 4 {
		t.Error("FirstOr")
	}
	if shapes.NewBox[string]("s").Item != "s" {
		t.Error("NewBox[string]")
	}
}

// fun String.shout(): String_shout(s)
func TestExtension(t *testing.T) {
	if got := shapes.String_shout("hi"); got != "HI!" {
		t.Errorf("String_shout = %q", got)
	}
}

// data class: fields, Copy, Equals, HashCode, String; == on the pointers is NOT Kotlin's == (Q291)
func TestDataClass(t *testing.T) {
	a, b := shapes.NewNum(1, "a"), shapes.NewNum(1, "a")
	if a == b {
		t.Error("two pointers must differ: Go == compares the pointers")
	}
	if !a.Equals(b) || a.HashCode() != b.HashCode() {
		t.Error("Equals / HashCode are the Kotlin ones")
	}
	if a.Equals(shapes.NewNum(2, "a")) || a.Equals("a") || a.Equals(nil) {
		t.Error("Equals of a different value")
	}
	c := a.Copy(5, "c")
	if c.V != 5 || c.Label != "c" || a.V != 1 {
		t.Errorf("Copy: %+v of %+v", c, a)
	}
	if a.String() != "Num(v=1, label=a)" {
		t.Errorf("String = %q", a.String())
	}
}

// enum class: type Color int, ColorRed, ColorEntries, ColorValueOf, String(), members as methods
func TestEnum(t *testing.T) {
	if shapes.ColorRed.String() != "Red" || shapes.ColorBlue.Rgb() != 3 || shapes.ColorBlue.Next() != shapes.ColorRed {
		t.Error("enum members")
	}
	if len(shapes.ColorEntries) != 3 || shapes.ColorEntries[1] != shapes.ColorGreen {
		t.Error("ColorEntries")
	}
	if shapes.ColorValueOf("Green") != shapes.ColorGreen {
		t.Error("ColorValueOf")
	}
	var c shapes.Color = shapes.ColorGreen
	if int(c) != 1 {
		t.Error("an enum is its ordinal")
	}
	// ColorValueOf of an unknown name throws IllegalArgumentException
	_, err := rt.Try(func() shapes.Color { return shapes.ColorValueOf("Purple") })
	var iae *rt.IllegalArgumentExceptionBase
	if !errors.As(err, &iae) {
		t.Errorf("ColorValueOf(Purple): %v", err)
	}
}

// object Registry: the variable Registry of the exported type *RegistryType (multi-package library)
func TestObject(t *testing.T) {
	var r *shapes.RegistryType = shapes.Registry
	if r.Hello() != "hello #1" || shapes.Registry.Hello() != "hello #2" || shapes.Registry.Hits != 2 {
		t.Errorf("Registry: %d", shapes.Registry.Hits)
	}
}

// the Go type that implements the Kotlin interface Named (it has default bodies; Go implements every method) is passed to Kotlin and called back
type goNamed struct{ n string }

func (g goNamed) Name() string  { return g.n }
func (g goNamed) Greet() string { return "Hi " + g.n }

// IsNamed_ is the marker of Named (P-354): without it goNamed is no Named, as a Go type with the same methods is none in Kotlin.
func (g goNamed) IsNamed_() {}

// lookalike has the methods of Named but not its marker: Kotlin does not see a Named in it.
type lookalike struct{}

func (lookalike) Name() string  { return "look" }
func (lookalike) Greet() string { return "Hi look" }

func TestInterfaceImplementedByGo(t *testing.T) {
	var n shapes.Named = goNamed{"go"}
	if got := shapes.Describe(n); got != "Hi go / go" {
		t.Errorf("Describe = %q", got)
	}
	if extras.ShoutName(n) != "GO" {
		t.Error("ShoutName: a Go value through a Kotlin package")
	}
	// P-354: Kotlin's `is Named` holds for the Go type with the marker, not for one that only has the methods
	if !shapes.IsNamed(goNamed{"go"}) || shapes.IsNamed(lookalike{}) {
		t.Error("IsNamed: the marker decides")
	}
}

// a Go type that implements a Kotlin interface whose methods have Pair results (P-349): the same Go results, the marker too
type goSplitter struct{}

func (goSplitter) Split(s string) (string, string, bool) {
	k, v, ok := strings.Cut(s, "=")
	return k, v, ok
}

func (goSplitter) Named(s string) (shapes.Named, int) {
	if s == "" {
		return nil, 0
	}
	return goNamed{s}, len(s)
}

func (goSplitter) IsSplitter_() {}

func TestPairResultsImplementedByGo(t *testing.T) {
	if got := shapes.SplitAll(goSplitter{}, []string{"a=1", "b", "c=2"}); got != "a|1;c|2;" {
		t.Errorf("SplitAll = %q", got)
	}
	if got := shapes.FirstNamed(goSplitter{}, "go"); got != "go#2" {
		t.Errorf("FirstNamed = %q", got)
	}
	if got := shapes.FirstNamed(goSplitter{}, ""); got != "none" {
		t.Errorf("FirstNamed(empty) = %q", got)
	}
}

// fun interface Handler: a Go func is HandlerFunc (or any type with Handle and the marker IsHandler_)
func TestFunInterface(t *testing.T) {
	h := shapes.HandlerFunc(func(x int) int { return x + 1 })
	if shapes.RunHandler(h, 1) != 2 || extras.Twice(h, 1) != 3 {
		t.Error("HandlerFunc")
	}
	if extras.Doubler().Handle(4) != 8 {
		t.Error("a Kotlin lambda as a Handler")
	}
}

// sealed interface: closed for Go (the marker isExpr is unexported: `var _ shapes.Expr = bad{}` does not compile, not tested here), the type switch works
func TestSealed(t *testing.T) {
	e := shapes.NewAdd(shapes.NewLit(1), shapes.NewAdd(shapes.Literal(2), shapes.NewLit(3)))
	if shapes.Eval(e) != 6 {
		t.Error("Eval")
	}
	var seen []string
	var walk func(shapes.Expr)
	walk = func(e shapes.Expr) {
		switch e := e.(type) {
		case *shapes.Lit:
			seen = append(seen, "lit")
			_ = e.N
		case *shapes.Add:
			seen = append(seen, "add")
			walk(e.L)
			walk(e.R)
		default:
			t.Fatalf("unexpected %T", e)
		}
	}
	walk(e)
	if strings.Join(seen, ",") != "add,lit,add,lit,lit" {
		t.Errorf("type switch: %v", seen)
	}
}

// open class: an interface Animal, NewAnimal / NewDog, methods (no fields); calls reach the override
func TestOpenClass(t *testing.T) {
	var a shapes.Animal = shapes.NewDog("rex")
	if a.Name() != "rex" || a.Sound() != "woof" || a.Describe() != "rex says woof" {
		t.Errorf("Dog: %s", a.Describe())
	}
	if shapes.NewAnimal("x").Describe() != "x says ..." {
		t.Error("Animal")
	}
}

// MutableList<T> parameter is *[]T: the append Kotlin makes is seen by Go
func TestMutableList(t *testing.T) {
	xs := []int{1, 2}
	if got := shapes.Total(&xs); got != 103 {
		t.Errorf("Total = %d", got)
	}
	if len(xs) != 3 || xs[2] != 100 {
		t.Errorf("the append of Kotlin is not seen: %v", xs)
	}
	var fresh *[]int = shapes.NewList() // a MutableList result is *[]T too
	*fresh = append(*fresh, 4)
	if len(*fresh) != 4 || shapes.Total(fresh) != 110 {
		t.Errorf("NewList: %v", *fresh)
	}
}

// List<T> is []T, Map<K,V> map[K]V, Set<T> map[T]struct{}
func TestListMapSet(t *testing.T) {
	sq := shapes.Squares(4)
	if len(sq) != 4 || sq[3] != 16 {
		t.Errorf("Squares: %v", sq)
	}
	m := shapes.CountWords([]string{"a", "b", "a"})
	if m["a"] != 2 || m["b"] != 1 || len(m) != 2 {
		t.Errorf("CountWords: %v", m)
	}
	set := shapes.DistinctOf([]int{3, 1, 3})
	var keys []int
	for k := range set {
		keys = append(keys, k)
	}
	sort.Ints(keys)
	if len(keys) != 2 || keys[0] != 1 || keys[1] != 3 {
		t.Errorf("DistinctOf: %v", set)
	}
}

// String? / Int? are *string / *int; List<T>? is []T with nil as null (a nil slice is also an empty List: Q292)
func TestNullables(t *testing.T) {
	if shapes.LengthOrNull(nil) != nil {
		t.Error("null in, null out")
	}
	if n := shapes.LengthOrNull(rt.Ptr("abc")); n == nil || *n != 3 {
		t.Error("LengthOrNull(abc)")
	}
	if shapes.OrMinusOne(nil) != -1 || shapes.OrMinusOne(rt.Ptr(5)) != 5 {
		t.Error("OrMinusOne")
	}
	var absent []int // a nil List? parameter reads as null in Kotlin
	if shapes.SizeOrNeg(absent) != -1 || shapes.SizeOrNeg([]int{1, 2}) != 2 {
		t.Error("SizeOrNeg: nil is null")
	}
	if shapes.MaybeList(-1) != nil || len(shapes.MaybeList(3)) != 1 {
		t.Error("MaybeList")
	}
}

// A Pair result is Go results; a Pair parameter and Result are rt types (ADR-0030 #12, P-349)
func TestRtTypes(t *testing.T) {
	var n int
	var str string
	n, str = shapes.PairOf(1, "one")
	if n != 1 || str != "one" {
		t.Errorf("PairOf: %v, %v", n, str)
	}
	s, i := shapes.Swap(&rt.Pair[int, string]{First: n, Second: str})
	if s != "one" || i != 1 {
		t.Errorf("Swap: %v, %v", s, i)
	}
	var ok *rt.Result[int] = shapes.Attempt(4)
	if ok.IsFailure() || ok.Value() != 8 {
		t.Errorf("Attempt(4): %v", ok)
	}
	bad := shapes.Attempt(-1)
	if !bad.IsFailure() || !strings.Contains(bad.Exception().Error(), "negative") {
		t.Errorf("Attempt(-1): %v", bad)
	}
}

// an exception class of the library: a panic with *AppError (an error), errors.As finds it, its fields are readable
func TestExceptionClass(t *testing.T) {
	_, err := rt.Try(func() int { return shapes.Fail(7) })
	var ae *shapes.AppError
	if !errors.As(err, &ae) || ae.Code != 7 || *ae.Message() != "failed with 7" {
		t.Fatalf("Fail(7): %v", err)
	}
	var e error = shapes.NewAppError("direct", 1) // an exception is a Go error
	if !strings.Contains(e.Error(), "direct") {
		t.Errorf("Error() = %q", e.Error())
	}
}
