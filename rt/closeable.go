package rt

// AutoCloseable is Kotlin's kotlin.AutoCloseable (S4-04): the Go interface of the method Close() that a class of the user's code implements
// (its close()). A `use` block calls it; a Closeable is an AutoCloseable.
type AutoCloseable interface {
	Close()
}

// Closeable is Kotlin's kotlin.Closeable (S4-04): an AutoCloseable. A Go io.Closer is not one of them (its Close returns an error, S5-04).
type Closeable interface {
	AutoCloseable
}

// NewAutoCloseable is Kotlin's `AutoCloseable { }`: Close runs closeAction. The value is a pointer, so it is equal to itself only.
func NewAutoCloseable(closeAction func()) AutoCloseable { return &actionCloser{closeAction} }

type actionCloser struct{ action func() }

// Close implements AutoCloseable.
func (c *actionCloser) Close() { c.action() }
