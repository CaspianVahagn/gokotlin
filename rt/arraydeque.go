package rt

import "strconv"

// ArrayDeque is Kotlin's ArrayDeque<E> (P-499, ADR-0060): a ring buffer with O(1) at both ends. A slot that holds no element is zero, so that a
// removed element does not stay reachable. toString, equals and hashCode are those of the list of its elements.
type ArrayDeque[E any] struct {
	buf     []E
	head, n int
}

// NewArrayDeque is `ArrayDeque<E>()`.
func NewArrayDeque[E any]() *ArrayDeque[E] { return &ArrayDeque[E]{} }

// NewArrayDequeWithCapacity is `ArrayDeque<E>(capacity)`.
func NewArrayDequeWithCapacity[E any](capacity int) *ArrayDeque[E] {
	if capacity < 0 {
		illegalArgument("Illegal Capacity: " + strconv.Itoa(capacity))
	}
	return &ArrayDeque[E]{buf: make([]E, capacity)}
}

// Len is the size.
func (d *ArrayDeque[E]) Len() int { return d.n }

// slot is the index in buf of the i-th element; 0 <= i < len(buf).
func (d *ArrayDeque[E]) slot(i int) int {
	i += d.head
	if i >= len(d.buf) {
		i -= len(d.buf)
	}
	return i
}

func (d *ArrayDeque[E]) check(i, size int) {
	if i < 0 || i >= size {
		message := "index: " + strconv.Itoa(i) + ", size: " + strconv.Itoa(d.n)
		panic(NewIndexOutOfBoundsException(&message, nil))
	}
}

func (d *ArrayDeque[E]) checkNotEmpty() {
	if d.n == 0 {
		message := "ArrayDeque is empty."
		panic(NewNoSuchElementException(&message, nil))
	}
}

// grow makes room for one more element.
func (d *ArrayDeque[E]) grow() {
	if d.n < len(d.buf) {
		return
	}
	buf := make([]E, max(8, 2*len(d.buf)))
	copied := copy(buf, d.buf[d.head:])
	copy(buf[copied:], d.buf[:d.head])
	d.buf, d.head = buf, 0
}

// AddLast is `addLast` and `add`.
func (d *ArrayDeque[E]) AddLast(x E) {
	d.grow()
	d.buf[d.slot(d.n)] = x
	d.n++
}

// Add is AddLast; true, as Kotlin's add.
func (d *ArrayDeque[E]) Add(x E) bool {
	d.AddLast(x)
	return true
}

// AddFirst is `addFirst`.
func (d *ArrayDeque[E]) AddFirst(x E) {
	d.grow()
	d.head--
	if d.head < 0 {
		d.head = len(d.buf) - 1
	}
	d.buf[d.head] = x
	d.n++
}

// First is `first()`.
func (d *ArrayDeque[E]) First() E {
	d.checkNotEmpty()
	return d.buf[d.head]
}

// Last is `last()`.
func (d *ArrayDeque[E]) Last() E {
	d.checkNotEmpty()
	return d.buf[d.slot(d.n-1)]
}

// RemoveFirst is `removeFirst()`.
func (d *ArrayDeque[E]) RemoveFirst() E {
	d.checkNotEmpty()
	var zero E
	x := d.buf[d.head]
	d.buf[d.head] = zero
	d.head = d.slot(1)
	d.n--
	return x
}

// RemoveLast is `removeLast()`.
func (d *ArrayDeque[E]) RemoveLast() E {
	d.checkNotEmpty()
	var zero E
	i := d.slot(d.n - 1)
	x := d.buf[i]
	d.buf[i] = zero
	d.n--
	return x
}

// Get is `d[i]`.
func (d *ArrayDeque[E]) Get(i int) E {
	d.check(i, d.n)
	return d.buf[d.slot(i)]
}

// Set replaces the element at i and returns the one that was there.
func (d *ArrayDeque[E]) Set(i int, x E) E {
	d.check(i, d.n)
	old := d.buf[d.slot(i)]
	d.buf[d.slot(i)] = x
	return old
}

// Insert is `add(i, x)`: the elements from i on move up by one.
func (d *ArrayDeque[E]) Insert(i int, x E) {
	d.check(i, d.n+1)
	d.AddLast(x)
	for j := d.n - 1; j > i; j-- {
		d.buf[d.slot(j)] = d.buf[d.slot(j-1)]
	}
	d.buf[d.slot(i)] = x
}

// RemoveAt is `removeAt(i)`.
func (d *ArrayDeque[E]) RemoveAt(i int) E {
	d.check(i, d.n)
	x := d.buf[d.slot(i)]
	for j := i; j < d.n-1; j++ {
		d.buf[d.slot(j)] = d.buf[d.slot(j+1)]
	}
	d.RemoveLast()
	return x
}

// Clear removes every element.
func (d *ArrayDeque[E]) Clear() {
	clear(d.buf)
	d.head, d.n = 0, 0
}

// IndexOf is the index of the first element equal to x by `==` of Kotlin (`x == e`), or -1.
func (d *ArrayDeque[E]) IndexOf(x E) int {
	for i := range d.n {
		if Equals(x, d.buf[d.slot(i)]) {
			return i
		}
	}
	return -1
}

// Iterator walks the elements in order, at most as many as there were when it was made: a loop that appends to what it walks ends (Kotlin throws
// ConcurrentModificationException there).
func (d *ArrayDeque[E]) Iterator() Iterator[E] { return &dequeIterator[E]{d: d, end: d.n} }

type dequeIterator[E any] struct {
	d      *ArrayDeque[E]
	i, end int
}

func (it *dequeIterator[E]) HasNext() bool { return it.i < it.end && it.i < it.d.n }

func (it *dequeIterator[E]) Next() E {
	if !it.HasNext() {
		panic(NewNoSuchElementException(nil, nil))
	}
	it.i++
	return it.d.buf[it.d.slot(it.i-1)]
}

// Slice is the elements in order as a new slice.
func (d *ArrayDeque[E]) Slice() []E {
	result := make([]E, d.n)
	for i := range result {
		result[i] = d.buf[d.slot(i)]
	}
	return result
}

// String is the toString of the list, also for fmt.
func (d *ArrayDeque[E]) String() string { return ToString(d.viewSource()) }

// ownObject says that Same compares the deque itself.
func (d *ArrayDeque[E]) ownObject() {}

// viewSource is the list of the elements, or nil for a null deque.
func (d *ArrayDeque[E]) viewSource() any {
	if d == nil {
		return nil
	}
	return d.Slice()
}
