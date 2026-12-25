// Package level has defined Go types of every basic kind, most of them without a String method.
package level

import "strconv"

type Name string

const (
	Low  Name = "low"
	High Name = "high \"x\""
)

func (n Name) Len() int { return len(n) }

type On bool

const Yes On = true

type Level int

const Three Level = 3

type Big int64

type Small uint8

type Letter rune

type Rate float64

type Slow float32

// Tag has a String method that is not its text.
type Tag string

func (t Tag) String() string { return "#" + string(t) }

// Flag has a String method.
type Flag bool

func (f Flag) String() string { return "flag:" + strconv.FormatBool(bool(f)) }

// Code is an error, which fmt prints by Error.
type Code int

func (c Code) Error() string { return "code " + strconv.Itoa(int(c)) }

// Own has a method of the name that the stub would add.
type Own string

func (o Own) ToPlainString() string { return "own " + string(o) }

type Item struct {
	Name Name
	On   On
	Rate Rate
}

func Find(n Name) *Item { return &Item{Name: n, On: n == Low, Rate: 1.5} }

func Join(ns ...Name) Name {
	out := Name("")
	for _, n := range ns {
		out += n
	}
	return out
}
