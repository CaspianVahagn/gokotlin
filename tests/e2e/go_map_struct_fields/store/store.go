// Package store has fields of the type map[K]Struct, whose values Go holds by value (P-452).
package store

import "fmt"

// Item is a value of the maps.
type Item struct {
	Name  string
	Count int
	Tags  []string
	Size  Size
}

// Size is held by value in an Item.
type Size struct{ W, H int }

// Rename changes the item it is called on.
func (i *Item) Rename(s string) { i.Name = s }

// Shelf holds maps.
type Shelf struct {
	Items map[string]Item
	ByID  map[int]Item
	Names map[string]string
}

// Common is a package variable.
var Common map[string]Item

// Store has shelves by pointer and by value.
type Store struct {
	Main    *Shelf
	Shelves []Shelf
}

// NewShelf fills the map in Go.
func NewShelf() *Shelf {
	return &Shelf{Items: map[string]Item{"a": {Name: "go"}}, ByID: map[int]Item{}}
}

// Text is what Go sees, in the order of the keys.
func (s *Shelf) Text() string { return Show(s.Items) }

// Show prints a map in the order of its keys.
func Show(m map[string]Item) string {
	if m == nil {
		return "nil"
	}
	return fmt.Sprintf("%+v", m)
}

// Fill changes the map it is given.
func Fill(m map[string]Item) { m["filled"] = Item{Name: "by Go"} }
