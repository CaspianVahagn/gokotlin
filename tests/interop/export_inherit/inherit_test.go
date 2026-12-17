package inherit_test

import (
	"errors"
	"strings"
	"testing"

	"example.com/export_inherit/gen/shapes"
	"example.com/export_inherit/gen/zoo"
	"github.com/CaspianVahagn/gokotlin/rt"
)

// zoo.Cat extends shapes.Animal (another Kotlin package): the call through the interface value reaches the override
func TestSubclassInAnotherPackage(t *testing.T) {
	var a shapes.Animal = zoo.NewCat("tom")
	if a.Sound() != "meow" || a.Describe() != "tom says meow" || a.Name() != "tom" {
		t.Errorf("Cat: %s", a.Describe())
	}
	// Kotlin code of the base package calls the virtual member of the subclass
	if got := shapes.Introduce(a); got != "tom says meow" {
		t.Errorf("Introduce = %q", got)
	}
}

// two open levels in two packages: Kitten : Pet : Animal, each with its own `self`
func TestTwoLevelsAcrossPackages(t *testing.T) {
	k := zoo.NewKitten("kit", "ann")
	if got := shapes.Introduce(k); got != "kit says mew (purr)" {
		t.Errorf("Introduce(Kitten) = %q", got)
	}
	var p zoo.Pet = k
	if p.Owner() != "ann" || p.Describe() != "kit says mew (purr)" {
		t.Errorf("Pet view: %q", p.Describe())
	}
	if got := zoo.NewPet("p", "o").Describe(); got != "p says purr" {
		t.Errorf("NewPet: %q", got)
	}
}

// zoo.Robot implements shapes.Named, whose default bodies are the exported functions Named_Greet / Named_Shout (ADR-0030 #8)
func TestDefaultBodiesAcrossPackages(t *testing.T) {
	r := zoo.NewRobot(7)
	if r.Greet() != "Hello, robot-7" || r.Shout() != "HELLO, ROBOT-7" {
		t.Errorf("Robot: %s / %s", r.Greet(), r.Shout())
	}
	if got := shapes.Welcome(r); got != "Hello, robot-7 / HELLO, ROBOT-7" {
		t.Errorf("Welcome = %q", got)
	}
	// an override that calls the default body of the interface, and the default Shout that sees the override
	p := zoo.NewPolite("sir")
	if p.Greet() != "Dear Hello, sir" || p.Shout() != "DEAR HELLO, SIR" {
		t.Errorf("Polite: %s / %s", p.Greet(), p.Shout())
	}
	if got := zoo.All(); len(got) != 4 || got[0] != "tom says meow" || got[1] != "kit says mew (purr)" || got[2] != "Hello, robot-7" || got[3] != "DEAR HELLO, SIR" {
		t.Errorf("All = %v", got)
	}
}

// A Go type may implement the interface by calling the default functions. Subclassing a Kotlin class from Go is possible but NOT promised
// (ADR-0030 #8, documented unsupported): the recipe below is what the exported pieces allow, and it is tested only so that a change is noticed.
type goNamed struct{ n string }

func (g goNamed) Label() string { return g.n }
func (g goNamed) Greet() string { return shapes.Named_Greet(g) }
func (g goNamed) Shout() string { return shapes.Named_Shout(g) }

// IsNamed_ is the marker of Named (P-354): a Go type that implements a Kotlin interface declares it, so that Kotlin's `is Named` is true for it.
func (g goNamed) IsNamed_() {}

func TestGoImplementsDefaultBodyInterface(t *testing.T) {
	if got := shapes.Welcome(goNamed{"go"}); got != "Hello, go / HELLO, GO" {
		t.Errorf("Welcome(goNamed) = %q", got)
	}
}

type goDog struct{ shapes.AnimalBase }

func (d *goDog) Sound() string { return "woof" }

func newGoDog(name string) *goDog {
	d := &goDog{}
	shapes.SetAnimalSelf(&d.AnimalBase, d) // link first: the constructor body may call virtual members
	shapes.InitAnimal(&d.AnimalBase, name)
	return d
}

func TestGoSubclassRecipe(t *testing.T) {
	var a shapes.Animal = newGoDog("rex")
	if a.Describe() != "rex says woof" || shapes.Introduce(a) != "rex says woof" {
		t.Errorf("goDog: %s", a.Describe())
	}
}

// the trap of the spike: a Go type that embeds AnimalBase and is not initialised no longer nil-dereferences, it panics with a message that names the class
func TestUninitialisedBasePanicsWithTheClassName(t *testing.T) {
	d := &goDog{}
	_, err := rt.Try(func() string { return d.Describe() })
	if err == nil {
		t.Fatal("Describe of an uninitialised base did not panic")
	}
	var ise rt.IllegalStateException
	if !errors.As(err, &ise) {
		t.Fatalf("not an IllegalStateException: %T %v", err, err)
	}
	for _, want := range []string{"Animal", "AnimalBase", "SetAnimalSelf"} {
		if !strings.Contains(err.Error(), want) {
			t.Errorf("the message %q does not name %s", err.Error(), want)
		}
	}
	// a base that was linked but never initialised is a Kotlin object with empty state (no panic): only the missing link is the trap
	linked := &goDog{}
	shapes.SetAnimalSelf(&linked.AnimalBase, linked)
	if got := linked.Describe(); got != " says woof" {
		t.Errorf("linked only: %q", got)
	}
}
