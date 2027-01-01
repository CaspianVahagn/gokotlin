package rt

import (
	"fmt"
	"os"
	"reflect"
	"regexp"
	"runtime"
	"slices"
	"strings"
	"sync"
)

// The exception classes of the standard library (S4-01, ADR-0006). Each Kotlin class `X` is, as ADR-0002 prescribes for an open class, a Go
// interface `X` (the type of every Kotlin value of that class; `nil` is `null`), a struct `XBase` that a subclass embeds, and an unexported marker
// method `isX()` that only `XBase` defines (so `is X` is a Go type assertion, and `is RuntimeException` is false for an `Exception`). The structs
// embed their superclass' struct, so the markers of every ancestor are promoted. The constructors `NewX` return the interface and are called by
// the code generated for `X(...)`; a user subclass calls `InitThrowable` from the generated constructor of its own class.
//
// Every value of these types is also a Go `error`: `Error()` is Kotlin's `toString`, `Kind: message` unless overridden (for a GoError the Go text, see [ThrowableText]), `Unwrap()` is the cause.

// Throwable is `kotlin.Throwable`: a Go `error` with a message, a cause, the Kotlin class name and the stack of its construction.
type Throwable interface {
	error
	isThrowable()
	// Message is Kotlin's `message` (`nil` is null); a subclass may override it.
	Message() *string
	// Cause is Kotlin's `cause` (`nil` is null).
	Cause() Throwable
	// Kind is the name of the Kotlin class of the object (`IllegalStateException`), the prefix of its text. Every generated exception class defines it.
	Kind() string
	// Stack holds the program counters of the construction (`runtime.Callers`), innermost first.
	Stack() []uintptr
	// Unwrap is the cause for `errors.Unwrap` / `errors.Is`; it is a nil `error` (not a typed nil) when there is no cause.
	Unwrap() error
	// AddSuppressed is Kotlin's `addSuppressed` (S4-04): the exception is recorded after the earlier ones.
	AddSuppressed(exception Throwable)
	// Suppressed is Kotlin's `suppressed`: a copy of the recorded exceptions, in the order they were added.
	Suppressed() []Throwable
}

// ThrowableBase holds the state of every Throwable; the fields are set by InitThrowable.
type ThrowableBase struct {
	self    Throwable
	message *string
	cause   Throwable
	stack   []uintptr
	// suppressed are the exceptions added by AddSuppressed (the close failures of `use`, S4-04), in order.
	suppressed []Throwable
	// folded is set for an exception converted from a Go panic (P-299): its trace folds the closure frames of a function (see foldClosures).
	folded bool
}

func (*ThrowableBase) isThrowable() {}

// base is the state of the exception, for the code of this package that adjusts a converted panic.
func (b *ThrowableBase) base() *ThrowableBase { return b }

// Kind is the name of the Kotlin class.
func (*ThrowableBase) Kind() string { return "Throwable" }

// Message is the message, nil when there is none.
func (b *ThrowableBase) Message() *string { return b.message }

// Cause is the cause, nil when there is none.
func (b *ThrowableBase) Cause() Throwable { return b.cause }

// Stack is the stack captured when the exception was constructed.
func (b *ThrowableBase) Stack() []uintptr { return b.stack }

// Unwrap is the cause as an error, a nil error when there is none (a nil Throwable stored in an error would not be nil).
func (b *ThrowableBase) Unwrap() error {
	if b.cause == nil {
		return nil
	}
	return b.cause
}

// AddSuppressed records exception as suppressed by b (Kotlin's `addSuppressed`, the JVM rules): a null exception is a
// NullPointerException and a self-suppression an IllegalArgumentException, both panics that the Kotlin code sees as exceptions.
func (b *ThrowableBase) AddSuppressed(exception Throwable) {
	if exception == nil {
		m := "Cannot suppress a null exception."
		panic(NewNullPointerException(&m, nil))
	}
	self := Throwable(b)
	if b.self != nil {
		self = b.self
	}
	if exception == self {
		m := "Self-suppression not permitted"
		panic(NewIllegalArgumentException(&m, nil))
	}
	b.suppressed = append(b.suppressed, exception)
}

// Suppressed is a copy of the exceptions added by AddSuppressed (nil when there are none).
func (b *ThrowableBase) Suppressed() []Throwable { return slices.Clone(b.suppressed) }

// Error is Kotlin's `toString` of the most-derived object, so also an override of it (P-708). The one exception is [GoErrorBase], whose `Error()` is the Go text
// of the wrapped error (P-413); code that needs Kotlin's text of any Throwable calls [ThrowableText].
func (b *ThrowableBase) Error() string {
	if s, ok := b.self.(fmt.Stringer); ok {
		return s.String()
	}
	return b.kotlinText()
}

// kotlinText is the text of Throwable's own `toString`: `Kind: message`, or just `Kind` when the message is null. It asks the most-derived object, so an override of `message` and the `Kind` of a subclass are used.
func (b *ThrowableBase) kotlinText() string {
	var self Throwable = b
	if b.self != nil {
		self = b.self
	}
	if m := self.Message(); m != nil {
		return self.Kind() + ": " + *m
	}
	return self.Kind()
}

// String is Kotlin's `toString` of an exception (the method that `rt.ToString` and a string template call); for a GoError it is `GoError: EOF` where
// `Error()` is `EOF`.
func (b *ThrowableBase) String() string { return b.kotlinText() }

// ThrowableText is Kotlin's `toString` of t (`Kind: message`, or what the class of t overrides): what `println(e)`, an uncaught-exception report, a stack trace
// and `Failure(...)` print. It differs from `t.Error()` only for a GoError, whose `Error()` is the Go text (`EOF`, not `GoError: EOF`).
func ThrowableText(t Throwable) string {
	if s, ok := t.(fmt.Stringer); ok {
		return s.String()
	}
	return t.Error()
}

// InitThrowable runs the constructor of Throwable on b: self is the most-derived object (what `this` is in Kotlin), the stack is captured now,
// at construction, and not when the exception is thrown. The generated constructor of a user subclass calls it for its stdlib superclass.
// The frames of the constructors of the exception itself are not kept (the JVM does not show them either, S4-06).
func InitThrowable(b *ThrowableBase, self Throwable, message *string, cause Throwable) {
	b.self = self
	b.message = message
	b.cause = cause
	pcs := make([]uintptr, 32)
	pcs = pcs[:runtime.Callers(2, pcs)]
	b.stack = pcs[constructorFrames(pcs, constructorKinds(self)):]
}

// constructorFrames is the number of leading frames of pcs that are constructors of one of the classes in kinds: `NewBoom` and `initBoom` of
// the generated code, also those of the superclasses that a subclass' constructor calls (`initAppError` for a `DbError`; Q148).
func constructorFrames(pcs []uintptr, kinds []string) int {
	frames := runtime.CallersFrames(pcs)
	n := 0
	for {
		f, more := frames.Next()
		name, ok := kotlinFrame(f.Function, f.File)
		if !ok || !isConstructorOf(name, kinds) {
			return n
		}
		n++
		if !more {
			return n
		}
	}
}

func isConstructorOf(name string, kinds []string) bool {
	// the constructors of a class of a library package are `core.NewParseError` (the package of the class, P-39)
	local := name
	if i := strings.Index(name, "."); i >= 0 {
		local = name[i+1:]
	}
	for _, kind := range kinds {
		if local == "New"+kind || local == "init"+kind {
			return true
		}
	}
	return false
}

var kindsOfType sync.Map // reflect.Type -> []string

// constructorKinds are the names of the classes of the user's code whose constructors run while self is built: its own class and the ones it
// extends. The generated struct of a subclass embeds `<Super>Base`, of the same package as itself, so the chain is read off the embedded fields.
func constructorKinds(self Throwable) []string {
	t := reflect.TypeOf(self)
	if cached, ok := kindsOfType.Load(t); ok {
		return cached.([]string)
	}
	kinds := []string{self.Kind()}
	for t.Kind() == reflect.Pointer {
		t = t.Elem()
	}
	pkg := t.PkgPath()
	for t.Kind() == reflect.Struct {
		var next reflect.Type
		for i := 0; i < t.NumField(); i++ {
			f := t.Field(i)
			if f.Anonymous && f.Type.Kind() == reflect.Struct && f.Type.PkgPath() == pkg && strings.HasSuffix(f.Type.Name(), "Base") {
				next = f.Type
				kinds = append(kinds, strings.TrimSuffix(f.Type.Name(), "Base"))
				break
			}
		}
		if next == nil {
			break
		}
		t = next
	}
	kindsOfType.Store(reflect.TypeOf(self), kinds)
	return kinds
}

// InitThrowableCause is InitThrowable for the constructor `Exception(cause)`: the message is the text of the cause.
func InitThrowableCause(b *ThrowableBase, self Throwable, cause Throwable) {
	InitThrowable(b, self, CauseMessage(cause), cause)
}

// CauseMessage is the message of the constructor `Exception(cause)`: the text of the cause, nil for a null cause.
func CauseMessage(cause Throwable) *string {
	if cause == nil {
		return nil
	}
	s := ThrowableText(cause)
	return &s
}

// NewThrowable is `Throwable(message, cause)`.
func NewThrowable(message *string, cause Throwable) Throwable {
	b := &ThrowableBase{}
	InitThrowable(b, b, message, cause)
	return b
}

// NewThrowableCause is `Throwable(cause)`: the message is the text of the cause.
func NewThrowableCause(cause Throwable) Throwable { return NewThrowable(CauseMessage(cause), cause) }

// Exception is `kotlin.Exception`.
type Exception interface {
	Throwable
	isException()
}

// ExceptionBase is the struct of `Exception`; a subclass embeds it.
type ExceptionBase struct{ ThrowableBase }

func (*ExceptionBase) isException() {}

// Kind is the name of the Kotlin class.
func (*ExceptionBase) Kind() string { return "Exception" }

// NewException is `Exception(message, cause)`.
func NewException(message *string, cause Throwable) Exception {
	b := &ExceptionBase{}
	InitThrowable(&b.ThrowableBase, b, message, cause)
	return b
}

// NewExceptionCause is `Exception(cause)`: the message is the text of the cause.
func NewExceptionCause(cause Throwable) Exception { return NewException(CauseMessage(cause), cause) }

// Error is `kotlin.Error`.
type Error interface {
	Throwable
	isError()
}

// ErrorBase is the struct of `Error`; a subclass embeds it.
type ErrorBase struct{ ThrowableBase }

func (*ErrorBase) isError() {}

// Kind is the name of the Kotlin class.
func (*ErrorBase) Kind() string { return "Error" }

// NewError is `Error(message, cause)`.
func NewError(message *string, cause Throwable) Error {
	b := &ErrorBase{}
	InitThrowable(&b.ThrowableBase, b, message, cause)
	return b
}

// NewErrorCause is `Error(cause)`: the message is the text of the cause.
func NewErrorCause(cause Throwable) Error { return NewError(CauseMessage(cause), cause) }

// RuntimeException is `kotlin.RuntimeException`.
type RuntimeException interface {
	Exception
	isRuntimeException()
}

// RuntimeExceptionBase is the struct of `RuntimeException`; a subclass embeds it.
type RuntimeExceptionBase struct{ ExceptionBase }

func (*RuntimeExceptionBase) isRuntimeException() {}

// Kind is the name of the Kotlin class.
func (*RuntimeExceptionBase) Kind() string { return "RuntimeException" }

// NewRuntimeException is `RuntimeException(message, cause)`.
func NewRuntimeException(message *string, cause Throwable) RuntimeException {
	b := &RuntimeExceptionBase{}
	InitThrowable(&b.ThrowableBase, b, message, cause)
	return b
}

// NewRuntimeExceptionCause is `RuntimeException(cause)`: the message is the text of the cause.
func NewRuntimeExceptionCause(cause Throwable) RuntimeException {
	return NewRuntimeException(CauseMessage(cause), cause)
}

// IllegalArgumentException is `kotlin.IllegalArgumentException`.
type IllegalArgumentException interface {
	RuntimeException
	isIllegalArgumentException()
}

// IllegalArgumentExceptionBase is the struct of `IllegalArgumentException`; a subclass embeds it.
type IllegalArgumentExceptionBase struct{ RuntimeExceptionBase }

func (*IllegalArgumentExceptionBase) isIllegalArgumentException() {}

// Kind is the name of the Kotlin class.
func (*IllegalArgumentExceptionBase) Kind() string { return "IllegalArgumentException" }

// NewIllegalArgumentException is `IllegalArgumentException(message, cause)`.
func NewIllegalArgumentException(message *string, cause Throwable) IllegalArgumentException {
	b := &IllegalArgumentExceptionBase{}
	InitThrowable(&b.ThrowableBase, b, message, cause)
	return b
}

// NewIllegalArgumentExceptionCause is `IllegalArgumentException(cause)`: the message is the text of the cause.
func NewIllegalArgumentExceptionCause(cause Throwable) IllegalArgumentException {
	return NewIllegalArgumentException(CauseMessage(cause), cause)
}

// NumberFormatException is `kotlin.NumberFormatException` (S4-08): an IllegalArgumentException, raised by String.toInt and toDouble.
type NumberFormatException interface {
	IllegalArgumentException
	isNumberFormatException()
}

// NumberFormatExceptionBase is the struct of `NumberFormatException`; a subclass embeds it.
type NumberFormatExceptionBase struct{ IllegalArgumentExceptionBase }

func (*NumberFormatExceptionBase) isNumberFormatException() {}

// Kind is the name of the Kotlin class.
func (*NumberFormatExceptionBase) Kind() string { return "NumberFormatException" }

// NewNumberFormatException is `NumberFormatException(message, cause)`.
func NewNumberFormatException(message *string, cause Throwable) NumberFormatException {
	b := &NumberFormatExceptionBase{}
	InitThrowable(&b.ThrowableBase, b, message, cause)
	return b
}

// NewNumberFormatExceptionCause is `NumberFormatException(cause)`: the message is the text of the cause.
func NewNumberFormatExceptionCause(cause Throwable) NumberFormatException {
	return NewNumberFormatException(CauseMessage(cause), cause)
}

// IllegalStateException is `kotlin.IllegalStateException`.
type IllegalStateException interface {
	RuntimeException
	isIllegalStateException()
}

// IllegalStateExceptionBase is the struct of `IllegalStateException`; a subclass embeds it.
type IllegalStateExceptionBase struct{ RuntimeExceptionBase }

func (*IllegalStateExceptionBase) isIllegalStateException() {}

// Kind is the name of the Kotlin class.
func (*IllegalStateExceptionBase) Kind() string { return "IllegalStateException" }

// NewIllegalStateException is `IllegalStateException(message, cause)`.
func NewIllegalStateException(message *string, cause Throwable) IllegalStateException {
	b := &IllegalStateExceptionBase{}
	InitThrowable(&b.ThrowableBase, b, message, cause)
	return b
}

// NewIllegalStateExceptionCause is `IllegalStateException(cause)`: the message is the text of the cause.
func NewIllegalStateExceptionCause(cause Throwable) IllegalStateException {
	return NewIllegalStateException(CauseMessage(cause), cause)
}

// NotImplementedError is `kotlin.NotImplementedError` (S2-09, `TODO()`): an Error, not an Exception.
type NotImplementedError interface {
	Error
	isNotImplementedError()
}

// NotImplementedErrorBase is the struct of `NotImplementedError`; a subclass embeds it.
type NotImplementedErrorBase struct{ ErrorBase }

func (*NotImplementedErrorBase) isNotImplementedError() {}

// Kind is the name of the Kotlin class.
func (*NotImplementedErrorBase) Kind() string { return "NotImplementedError" }

// NewNotImplementedError is `NotImplementedError(message, cause)`.
func NewNotImplementedError(message *string, cause Throwable) NotImplementedError {
	b := &NotImplementedErrorBase{}
	InitThrowable(&b.ThrowableBase, b, message, cause)
	return b
}

// NewNotImplementedErrorCause is `NotImplementedError(cause)`: the message is the text of the cause.
func NewNotImplementedErrorCause(cause Throwable) NotImplementedError {
	return NewNotImplementedError(CauseMessage(cause), cause)
}

// NewNotImplementedErrorDefault is `NotImplementedError()`: the message of Kotlin's default argument.
func NewNotImplementedErrorDefault() NotImplementedError {
	return NewNotImplementedError(Ptr("An operation is not implemented."), nil)
}

// AssertionError is `kotlin.AssertionError`, the failure of a `kotlin.test` assertion (P-45, ADR-0031): an Error, not an Exception, so that
// `catch (e: Exception)` in the code under test does not swallow a failed assertion.
type AssertionError interface {
	Error
	isAssertionError()
}

// AssertionErrorBase is the struct of `AssertionError`; a subclass embeds it.
type AssertionErrorBase struct{ ErrorBase }

func (*AssertionErrorBase) isAssertionError() {}

// Kind is the name of the Kotlin class.
func (*AssertionErrorBase) Kind() string { return "AssertionError" }

// NewAssertionError is `AssertionError(message, cause)`.
func NewAssertionError(message *string, cause Throwable) AssertionError {
	b := &AssertionErrorBase{}
	InitThrowable(&b.ThrowableBase, b, message, cause)
	return b
}

// NewAssertionErrorCause is `AssertionError(cause)`: the message is the text of the cause.
func NewAssertionErrorCause(cause Throwable) AssertionError {
	return NewAssertionError(CauseMessage(cause), cause)
}

// LinkageError is `LinkageError`, the JVM's base of the errors about a class that cannot be used (P-21, Q192): an Error, not an Exception.
type LinkageError interface {
	Error
	isLinkageError()
}

// LinkageErrorBase is the struct of `LinkageError`; a subclass embeds it.
type LinkageErrorBase struct{ ErrorBase }

func (*LinkageErrorBase) isLinkageError() {}

// Kind is the name of the Kotlin class.
func (*LinkageErrorBase) Kind() string { return "LinkageError" }

// NewLinkageError is `LinkageError(message, cause)`.
func NewLinkageError(message *string, cause Throwable) LinkageError {
	b := &LinkageErrorBase{}
	InitThrowable(&b.ThrowableBase, b, message, cause)
	return b
}

// NewLinkageErrorCause is `LinkageError(cause)`: the message is the text of the cause.
func NewLinkageErrorCause(cause Throwable) LinkageError {
	return NewLinkageError(CauseMessage(cause), cause)
}

// ExceptionInInitializerError is what the first use of a class sees when its static initialiser (the initialisers and `init` blocks of a companion
// object, or an object) threw an exception (P-21, Q192): the exception is its cause, the message is null. An Error that the initialiser threw is not wrapped.
type ExceptionInInitializerError interface {
	LinkageError
	isExceptionInInitializerError()
}

// ExceptionInInitializerErrorBase is the struct of `ExceptionInInitializerError`; a subclass embeds it.
type ExceptionInInitializerErrorBase struct{ LinkageErrorBase }

func (*ExceptionInInitializerErrorBase) isExceptionInInitializerError() {}

// Kind is the name of the Kotlin class.
func (*ExceptionInInitializerErrorBase) Kind() string { return "ExceptionInInitializerError" }

// NewExceptionInInitializerError is `ExceptionInInitializerError(message, cause)`.
func NewExceptionInInitializerError(message *string, cause Throwable) ExceptionInInitializerError {
	b := &ExceptionInInitializerErrorBase{}
	InitThrowable(&b.ThrowableBase, b, message, cause)
	return b
}

// NewExceptionInInitializerErrorCause is `ExceptionInInitializerError(thrown)`: the exception is the cause and there is no message (unlike the other
// `(cause)` constructors, which take the text of the cause).
func NewExceptionInInitializerErrorCause(cause Throwable) ExceptionInInitializerError {
	return NewExceptionInInitializerError(nil, cause)
}

// NoClassDefFoundError is what every use of a class sees after the first one, when the initialiser of the class has failed (P-21, Q192): the class
// is not initialised again.
type NoClassDefFoundError interface {
	LinkageError
	isNoClassDefFoundError()
}

// NoClassDefFoundErrorBase is the struct of `NoClassDefFoundError`; a subclass embeds it.
type NoClassDefFoundErrorBase struct{ LinkageErrorBase }

func (*NoClassDefFoundErrorBase) isNoClassDefFoundError() {}

// Kind is the name of the Kotlin class.
func (*NoClassDefFoundErrorBase) Kind() string { return "NoClassDefFoundError" }

// NewNoClassDefFoundError is `NoClassDefFoundError(message, cause)`.
func NewNoClassDefFoundError(message *string, cause Throwable) NoClassDefFoundError {
	b := &NoClassDefFoundErrorBase{}
	InitThrowable(&b.ThrowableBase, b, message, cause)
	return b
}

// NewNoClassDefFoundErrorCause is `NoClassDefFoundError(cause)`: the message is the text of the cause.
func NewNoClassDefFoundErrorCause(cause Throwable) NoClassDefFoundError {
	return NewNoClassDefFoundError(CauseMessage(cause), cause)
}

// NullPointerException is `kotlin.NullPointerException`.
type NullPointerException interface {
	RuntimeException
	isNullPointerException()
}

// NullPointerExceptionBase is the struct of `NullPointerException`; a subclass embeds it.
type NullPointerExceptionBase struct{ RuntimeExceptionBase }

func (*NullPointerExceptionBase) isNullPointerException() {}

// Kind is the name of the Kotlin class.
func (*NullPointerExceptionBase) Kind() string { return "NullPointerException" }

// NewNullPointerException is `NullPointerException(message, cause)`.
func NewNullPointerException(message *string, cause Throwable) NullPointerException {
	b := &NullPointerExceptionBase{}
	InitThrowable(&b.ThrowableBase, b, message, cause)
	return b
}

// NewNullPointerExceptionCause is `NullPointerException(cause)`: the message is the text of the cause.
func NewNullPointerExceptionCause(cause Throwable) NullPointerException {
	return NewNullPointerException(CauseMessage(cause), cause)
}

// IndexOutOfBoundsException is `kotlin.IndexOutOfBoundsException`.
type IndexOutOfBoundsException interface {
	RuntimeException
	isIndexOutOfBoundsException()
}

// IndexOutOfBoundsExceptionBase is the struct of `IndexOutOfBoundsException`; a subclass embeds it.
type IndexOutOfBoundsExceptionBase struct{ RuntimeExceptionBase }

func (*IndexOutOfBoundsExceptionBase) isIndexOutOfBoundsException() {}

// Kind is the name of the Kotlin class.
func (*IndexOutOfBoundsExceptionBase) Kind() string { return "IndexOutOfBoundsException" }

// NewIndexOutOfBoundsException is `IndexOutOfBoundsException(message, cause)`.
func NewIndexOutOfBoundsException(message *string, cause Throwable) IndexOutOfBoundsException {
	b := &IndexOutOfBoundsExceptionBase{}
	InitThrowable(&b.ThrowableBase, b, message, cause)
	return b
}

// NewIndexOutOfBoundsExceptionCause is `IndexOutOfBoundsException(cause)`: the message is the text of the cause.
func NewIndexOutOfBoundsExceptionCause(cause Throwable) IndexOutOfBoundsException {
	return NewIndexOutOfBoundsException(CauseMessage(cause), cause)
}

// ArithmeticException is `kotlin.ArithmeticException`.
type ArithmeticException interface {
	RuntimeException
	isArithmeticException()
}

// ArithmeticExceptionBase is the struct of `ArithmeticException`; a subclass embeds it.
type ArithmeticExceptionBase struct{ RuntimeExceptionBase }

func (*ArithmeticExceptionBase) isArithmeticException() {}

// Kind is the name of the Kotlin class.
func (*ArithmeticExceptionBase) Kind() string { return "ArithmeticException" }

// NewArithmeticException is `ArithmeticException(message, cause)`.
func NewArithmeticException(message *string, cause Throwable) ArithmeticException {
	b := &ArithmeticExceptionBase{}
	InitThrowable(&b.ThrowableBase, b, message, cause)
	return b
}

// NewArithmeticExceptionCause is `ArithmeticException(cause)`: the message is the text of the cause.
func NewArithmeticExceptionCause(cause Throwable) ArithmeticException {
	return NewArithmeticException(CauseMessage(cause), cause)
}

// ClassCastException is `kotlin.ClassCastException`.
type ClassCastException interface {
	RuntimeException
	isClassCastException()
}

// ClassCastExceptionBase is the struct of `ClassCastException`; a subclass embeds it.
type ClassCastExceptionBase struct{ RuntimeExceptionBase }

func (*ClassCastExceptionBase) isClassCastException() {}

// Kind is the name of the Kotlin class.
func (*ClassCastExceptionBase) Kind() string { return "ClassCastException" }

// NewClassCastException is `ClassCastException(message, cause)`.
func NewClassCastException(message *string, cause Throwable) ClassCastException {
	b := &ClassCastExceptionBase{}
	InitThrowable(&b.ThrowableBase, b, message, cause)
	return b
}

// NewClassCastExceptionCause is `ClassCastException(cause)`: the message is the text of the cause.
func NewClassCastExceptionCause(cause Throwable) ClassCastException {
	return NewClassCastException(CauseMessage(cause), cause)
}

// UnsupportedOperationException is `kotlin.UnsupportedOperationException`.
type UnsupportedOperationException interface {
	RuntimeException
	isUnsupportedOperationException()
}

// UnsupportedOperationExceptionBase is the struct of `UnsupportedOperationException`; a subclass embeds it.
type UnsupportedOperationExceptionBase struct{ RuntimeExceptionBase }

func (*UnsupportedOperationExceptionBase) isUnsupportedOperationException() {}

// Kind is the name of the Kotlin class.
func (*UnsupportedOperationExceptionBase) Kind() string { return "UnsupportedOperationException" }

// NewUnsupportedOperationException is `UnsupportedOperationException(message, cause)`.
func NewUnsupportedOperationException(message *string, cause Throwable) UnsupportedOperationException {
	b := &UnsupportedOperationExceptionBase{}
	InitThrowable(&b.ThrowableBase, b, message, cause)
	return b
}

// NewUnsupportedOperationExceptionCause is `UnsupportedOperationException(cause)`: the message is the text of the cause.
func NewUnsupportedOperationExceptionCause(cause Throwable) UnsupportedOperationException {
	return NewUnsupportedOperationException(CauseMessage(cause), cause)
}

// NoSuchElementException is `kotlin.NoSuchElementException`.
type NoSuchElementException interface {
	RuntimeException
	isNoSuchElementException()
}

// NoSuchElementExceptionBase is the struct of `NoSuchElementException`; a subclass embeds it.
type NoSuchElementExceptionBase struct{ RuntimeExceptionBase }

func (*NoSuchElementExceptionBase) isNoSuchElementException() {}

// Kind is the name of the Kotlin class.
func (*NoSuchElementExceptionBase) Kind() string { return "NoSuchElementException" }

// NewNoSuchElementException is `NoSuchElementException(message, cause)`.
func NewNoSuchElementException(message *string, cause Throwable) NoSuchElementException {
	b := &NoSuchElementExceptionBase{}
	InitThrowable(&b.ThrowableBase, b, message, cause)
	return b
}

// NewNoSuchElementExceptionCause is `NoSuchElementException(cause)`: the message is the text of the cause.
func NewNoSuchElementExceptionCause(cause Throwable) NoSuchElementException {
	return NewNoSuchElementException(CauseMessage(cause), cause)
}

// ConcurrentModificationException is `kotlin.ConcurrentModificationException` (P-872): declared for programs that throw and catch it. Nothing in this package does.
type ConcurrentModificationException interface {
	RuntimeException
	isConcurrentModificationException()
}

// ConcurrentModificationExceptionBase is the struct of `ConcurrentModificationException`; a subclass embeds it.
type ConcurrentModificationExceptionBase struct{ RuntimeExceptionBase }

func (*ConcurrentModificationExceptionBase) isConcurrentModificationException() {}

// Kind is the name of the Kotlin class.
func (*ConcurrentModificationExceptionBase) Kind() string { return "ConcurrentModificationException" }

// NewConcurrentModificationException is `ConcurrentModificationException(message, cause)`.
func NewConcurrentModificationException(message *string, cause Throwable) ConcurrentModificationException {
	b := &ConcurrentModificationExceptionBase{}
	InitThrowable(&b.ThrowableBase, b, message, cause)
	return b
}

// NewConcurrentModificationExceptionCause is `ConcurrentModificationException(cause)`: the message is the text of the cause.
func NewConcurrentModificationExceptionCause(cause Throwable) ConcurrentModificationException {
	return NewConcurrentModificationException(CauseMessage(cause), cause)
}

// UninitializedPropertyAccessException is `kotlin.UninitializedPropertyAccessException`: a `lateinit` property that is read before it is set.
type UninitializedPropertyAccessException interface {
	RuntimeException
	isUninitializedPropertyAccessException()
}

// UninitializedPropertyAccessExceptionBase is the struct of `UninitializedPropertyAccessException`; a subclass embeds it.
type UninitializedPropertyAccessExceptionBase struct{ RuntimeExceptionBase }

func (*UninitializedPropertyAccessExceptionBase) isUninitializedPropertyAccessException() {}

// Kind is the name of the Kotlin class.
func (*UninitializedPropertyAccessExceptionBase) Kind() string {
	return "UninitializedPropertyAccessException"
}

// NewUninitializedPropertyAccessException is `UninitializedPropertyAccessException(message, cause)`.
func NewUninitializedPropertyAccessException(message *string, cause Throwable) UninitializedPropertyAccessException {
	b := &UninitializedPropertyAccessExceptionBase{}
	InitThrowable(&b.ThrowableBase, b, message, cause)
	return b
}

// NewUninitializedPropertyAccessExceptionCause is `UninitializedPropertyAccessException(cause)`: the message is the text of the cause.
func NewUninitializedPropertyAccessExceptionCause(cause Throwable) UninitializedPropertyAccessException {
	return NewUninitializedPropertyAccessException(CauseMessage(cause), cause)
}

// NoWhenBranchMatchedException is `kotlin.NoWhenBranchMatchedException`: the `else` that the frontend adds to a `when` that is exhaustive only through
// what an earlier `return` ruled out (an enum entry, a subtype, `null`) panics with it (P-261, GK-104).
type NoWhenBranchMatchedException interface {
	RuntimeException
	isNoWhenBranchMatchedException()
}

// NoWhenBranchMatchedExceptionBase is the struct of `NoWhenBranchMatchedException`; a subclass embeds it.
type NoWhenBranchMatchedExceptionBase struct{ RuntimeExceptionBase }

func (*NoWhenBranchMatchedExceptionBase) isNoWhenBranchMatchedException() {}

// Kind is the name of the Kotlin class.
func (*NoWhenBranchMatchedExceptionBase) Kind() string { return "NoWhenBranchMatchedException" }

// NewNoWhenBranchMatchedException is `NoWhenBranchMatchedException(message, cause)`.
func NewNoWhenBranchMatchedException(message *string, cause Throwable) NoWhenBranchMatchedException {
	b := &NoWhenBranchMatchedExceptionBase{}
	InitThrowable(&b.ThrowableBase, b, message, cause)
	return b
}

// NewNoWhenBranchMatchedExceptionCause is `NoWhenBranchMatchedException(cause)`: the message is the text of the cause.
func NewNoWhenBranchMatchedExceptionCause(cause Throwable) NoWhenBranchMatchedException {
	return NewNoWhenBranchMatchedException(CauseMessage(cause), cause)
}

// LateinitFailed throws what Kotlin throws for a read of the `lateinit` property name before its first write (P-09, Q85).
func LateinitFailed(name string) {
	panic(NewUninitializedPropertyAccessException(Ptr("lateinit property "+name+" has not been initialized"), nil))
}

// GoError is a Go `error` that was panicked or returned and is seen as a Kotlin exception (S4-03, S5): its text is the text of the error. Err is
// the error itself (`e.err` in Kotlin, a Go value of the type `error`), and `Unwrap` is the same, so `errors.Is` / `errors.As` reach it. A Go
// error is not a Throwable, so its `cause` is null.
type GoError interface {
	Exception
	isGoError()
	// Err is the Go error (`err` in Kotlin).
	Err() error
}

// GoErrorBase is the struct of GoError.
type GoErrorBase struct {
	ExceptionBase
	err error
}

func (*GoErrorBase) isGoError() {}

// Kind is the name of the Kotlin class.
func (*GoErrorBase) Kind() string { return "GoError" }

// Err is the wrapped error.
func (b *GoErrorBase) Err() error { return b.err }

// Unwrap is the wrapped error.
func (b *GoErrorBase) Unwrap() error { return b.err }

// Error is the Go text of the wrapped error (`EOF`), so a GoError that reaches Go as an `error` or an `any` formats as the error it wraps (`%v`, `%s`, a
// wrapping `%w`; P-413, Q1015). Kotlin's `toString` (`GoError: EOF`, `println(e)`, `"$e"`) is [GoErrorBase.String] and [ThrowableText].
func (b *GoErrorBase) Error() string { return b.err.Error() }

// Equals is Kotlin's `==` of two Go errors (P-19, Q162): the wrapper is made at every read of a Go `error` value, so two reads of `io.EOF` are two wrappers; they are equal
// when they wrap the same error (Go's `==` of the two errors, false for an error type that is not comparable). The other side may also be the Go error itself, the
// `e.err` of a caught GoError (an `Any` in Kotlin, P-388, Q776): `e.err == eof` is Go's `err == io.EOF`. A Kotlin exception is no Go error value: equal only to itself.
func (b *GoErrorBase) Equals(other any) bool {
	switch o := other.(type) {
	case GoError:
		if o == nil {
			return false
		}
		if g, ok := other.(*GoErrorBase); ok && g == b {
			return true
		}
		return sameError(b.err, o.Err())
	case Throwable:
		return false
	case error:
		return sameError(b.err, o)
	}
	return false
}

// HashCode is the hash of the text of the error: equal errors have equal texts, so it is consistent with Equals.
func (b *GoErrorBase) HashCode() int { return HashString(b.err.Error()) }

// sameError is `a == b` of two errors, false when they are not comparable (Go would panic).
func sameError(a, b error) bool {
	defer func() { _ = recover() }()
	return a == b
}

// NewGoError wraps err; its message is the text of err.
func NewGoError(err error) GoError {
	b := &GoErrorBase{err: err}
	m := err.Error()
	InitThrowable(&b.ThrowableBase, b, &m, nil)
	return b
}

// StackTraceToString is Kotlin's `stackTraceToString()`: the text of t, one `\tat function (file:line)` line per frame of its stack, then the same
// for every cause behind `Caused by: `.
func StackTraceToString(t Throwable) string {
	var sb strings.Builder
	sb.WriteString(ThrowableText(t))
	writeFrames(&sb, t.Stack(), isFolded(t))
	for c := t.Cause(); c != nil; c = c.Cause() {
		sb.WriteString("\nCaused by: " + ThrowableText(c))
		writeFrames(&sb, c.Stack(), isFolded(c))
	}
	return sb.String()
}

func isFolded(t Throwable) bool {
	b, ok := t.(interface{ base() *ThrowableBase })
	return ok && b.base().folded
}

// frame is one logical frame of a stack: the Go function, the file and the line.
type frame struct {
	fn, file string
	line     int
}

// traceFrame is a line of a trace: the Kotlin function, whether the Go function was a closure of it (`main.F.func1`), and the position.
type traceFrame struct {
	name, file string
	line       int
	closure    bool
}

func writeFrames(sb *strings.Builder, stack []uintptr, fold bool) {
	if len(stack) == 0 {
		return
	}
	var fs []frame
	frames := runtime.CallersFrames(stack)
	for {
		f, more := frames.Next()
		fs = append(fs, frame{f.Function, f.File, f.Line})
		if !more {
			break
		}
	}
	for _, f := range traceFrames(fs, fold) {
		fmt.Fprintf(sb, "\n\tat %s (%s:%d)", f.name, f.file, f.line)
	}
}

// traceFrames are the lines of a trace for the frames fs, innermost first: only the Kotlin frames (kotlinFrame). With fold (an exception converted from a
// Go panic, P-299) a closure frame swallows the frames of its own function that follow it: a try body is a Go closure (`main.main.func1`) that its
// function calls, and a lambda is one too; the JVM shows a function once per call, so the position of the innermost frame (the line that threw) is
// kept. A plain frame is never folded, so a recursion keeps all its frames.
func traceFrames(fs []frame, fold bool) []traceFrame {
	var out []traceFrame
	for _, f := range fs {
		name, ok := kotlinFrame(f.fn, f.file)
		if !ok {
			continue
		}
		if n := len(out); fold && n > 0 && out[n-1].closure && out[n-1].name == name {
			continue
		}
		out = append(out, traceFrame{name, f.file, f.line, closureSuffix.MatchString(f.fn)})
	}
	return out
}

// dropThroughGopanic is the number of leading frames of fs up to and including the first `runtime.gopanic`, 0 when there is none: the frames of the
// deferred function that recovered the panic. What follows is the panicking function.
func dropThroughGopanic(fs []frame) int {
	for i, f := range fs {
		if f.fn == "runtime.gopanic" {
			return i + 1
		}
	}
	return 0
}

// panicSite is the stack of a panic that is converted in a deferred recover: the program counters after `runtime.gopanic`, so the panicking frame is the
// first. The stack is returned as it is when it holds no gopanic (the exception was not made in a recover).
func panicSite(pcs []uintptr) []uintptr {
	var fs []frame
	var owner []int // the index in pcs of the program counter of each frame
	for i, pc := range pcs {
		frames := runtime.CallersFrames([]uintptr{pc})
		for {
			f, more := frames.Next()
			fs = append(fs, frame{f.Function, f.File, f.Line})
			owner = append(owner, i)
			if !more {
				break
			}
		}
	}
	n := dropThroughGopanic(fs)
	if n == 0 {
		return pcs
	}
	return pcs[owner[n-1]+1:]
}

// programPackage is the Go package of the generated code: its functions are the Kotlin frames of a trace (S4-06).
const programPackage = "main."

// closureSuffix is the suffix that the Go compiler gives a function literal of a function: `main.Guarded.func1` (the body of a try), `main.F.func1.2`.
var closureSuffix = regexp.MustCompile(`(\.func\d+(\.\d+)*)+$`)

// kotlinFunction is the name of the Kotlin function of the Go function fn of a frame (`main.Level3.func1` is `main.Level3`: a try body or a lambda
// is shown as its enclosing function). False for a frame that is not the program's: the runtime, rt and the Go library are dropped.
func kotlinFunction(fn string) (string, bool) {
	if !strings.HasPrefix(fn, programPackage) {
		return "", false
	}
	return closureSuffix.ReplaceAllString(fn, ""), true
}

// kotlinFrame is kotlinFunction for a frame of function fn in file: a Kotlin library is Go packages of its own (`example.com/app/gen/core.parseUser`), whose
// functions are Kotlin ones too; their `//line` directives put the frame in a `.kt` file, which neither rt nor the Go library has (P-39).
func kotlinFrame(fn, file string) (string, bool) {
	if name, ok := kotlinFunction(fn); ok {
		return name, true
	}
	if fn == "" || !strings.HasSuffix(file, ".kt") {
		return "", false
	}
	if i := strings.LastIndex(fn, "/"); i >= 0 {
		fn = fn[i+1:]
	}
	return closureSuffix.ReplaceAllString(fn, ""), true
}

// PrintStackTrace is Kotlin's `printStackTrace()`: StackTraceToString and a newline on the standard error.
func PrintStackTrace(t Throwable) {
	fmt.Fprintln(os.Stderr, StackTraceToString(t))
}
