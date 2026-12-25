package rt

import (
	"slices"
	"strconv"
)

// The iterators of a list (P-498, P-499): Kotlin's ListIterator<T>, MutableIterator<T> and MutableListIterator<T>.

// ListIterator walks a list both ways.
type ListIterator[T any] interface {
	Iterator[T]
	HasPrevious() bool
	Previous() T
	NextIndex() int
	PreviousIndex() int
}

// MutableIterator can remove the element that Next returned last.
type MutableIterator[T any] interface {
	Iterator[T]
	Remove()
}

// MutableListIterator is the iterator of a MutableList.
type MutableListIterator[T any] interface {
	ListIterator[T]
	Remove()
	Set(T)
	Add(T)
}

// listCursor is at position i of *p; last is the index of the element returned last, or -1.
type listCursor[T any] struct {
	p       *[]T
	i, last int
}

func newCursor[T any](p *[]T, index int) *listCursor[T] {
	if index < 0 || index > len(*p) {
		message := "Index: " + strconv.Itoa(index) + ", Size: " + strconv.Itoa(len(*p))
		panic(NewIndexOutOfBoundsException(&message, nil))
	}
	return &listCursor[T]{p: p, i: index, last: -1}
}

// ListIteratorOf is `xs.listIterator(index)` of a List.
func ListIteratorOf[T any](xs []T, index int) ListIterator[T] { return newCursor(&xs, index) }

// MutableListIteratorOf is `xs.iterator()` and `xs.listIterator(index)` of a MutableList: what it changes is the list.
func MutableListIteratorOf[T any](p *[]T, index int) MutableListIterator[T] {
	return newCursor(p, index)
}

func (c *listCursor[T]) HasNext() bool { return c.i < len(*c.p) }

func (c *listCursor[T]) Next() T {
	if c.i >= len(*c.p) {
		panic(NewNoSuchElementException(nil, nil))
	}
	c.last = c.i
	c.i++
	return (*c.p)[c.last]
}

func (c *listCursor[T]) HasPrevious() bool { return c.i > 0 }

func (c *listCursor[T]) Previous() T {
	if c.i <= 0 || c.i > len(*c.p) {
		panic(NewNoSuchElementException(nil, nil))
	}
	c.i--
	c.last = c.i
	return (*c.p)[c.last]
}

func (c *listCursor[T]) NextIndex() int { return c.i }

func (c *listCursor[T]) PreviousIndex() int { return c.i - 1 }

// returned is the index of the element returned last; there is none before Next and after Remove and Add.
func (c *listCursor[T]) returned() int {
	if c.last < 0 || c.last >= len(*c.p) {
		panic(NewIllegalStateException(nil, nil))
	}
	return c.last
}

// Remove removes the element returned last; slices.Delete clears the slot behind the shortened list.
func (c *listCursor[T]) Remove() {
	i := c.returned()
	*c.p = slices.Delete(*c.p, i, i+1)
	c.i, c.last = i, -1
}

// Set replaces the element returned last.
func (c *listCursor[T]) Set(x T) { (*c.p)[c.returned()] = x }

// Add inserts x before the next element.
func (c *listCursor[T]) Add(x T) {
	*c.p = slices.Insert(*c.p, c.i, x)
	c.i++
	c.last = -1
}

// MapIterator is `m.iterator()` of a map as a value: an iterator over a copy of the entries.
func MapIterator[K comparable, V any](m map[K]V) Iterator[Entry[K, V]] {
	return SliceIterable[Entry[K, V]](Entries(m)).Iterator()
}
