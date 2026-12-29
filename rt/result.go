package rt

// Result is Kotlin's kotlin.Result<T> (S4-05): a success value or a failure exception, used through a pointer like a final class (a nullable
// Result is the nil pointer). It is a struct with both fields and no sum type: a failure has err set (the Throwable that `runCatching` caught)
// and the zero value, a success has err nil. The members of the stdlib (`map`, `fold`, `getOrThrow`, ...) are inline functions in
// stdlib/src/kotlin/Result.kt that read the fields through the methods below, so no generic method is needed (ADR-0003).
type Result[T any] struct {
	value T
	err   Throwable
}

// ResultSuccess is `Result.success(value)`.
func ResultSuccess[T any](value T) *Result[T] { return &Result[T]{value: value} }

// WidenResult is the Result r as a Result of W (P-744): Kotlin's `Result<out T>` is covariant, Go's generic types are not, so this is a new one (a
// Result has no identity in Kotlin). A failure keeps its exception. The value is read as equals reads it (component) and converted as a component of a
// tuple is (Widen): a box is its value in an interface and a value is boxed where W is the box. The same serves a smart cast to a narrower W. A nil r
// (the null of a `Result<T>?`) stays nil.
func WidenResult[W, T any](r *Result[T]) *Result[W] {
	if r == nil {
		return nil
	}
	if r.err != nil {
		return &Result[W]{err: r.err}
	}
	return &Result[W]{value: Widen[W](Widen[any](component(r.value)))}
}

// WidenResultList is the list rs of Results as a list of Results of W, each one converted by WidenResult (P-744). A nil list stays nil.
func WidenResultList[W, T any](rs []*Result[T]) []*Result[W] {
	if rs == nil {
		return nil
	}
	out := make([]*Result[W], len(rs))
	for i, r := range rs {
		out[i] = WidenResult[W](r)
	}
	return out
}

// ResultFailure is `Result.failure(exception)`: the exception is kept as it is (the same object, `getOrThrow` throws it again).
func ResultFailure[T any](exception Throwable) *Result[T] { return &Result[T]{err: exception} }

// IsFailure is `isFailure`.
func (r *Result[T]) IsFailure() bool { return r.err != nil }

// Value is the value of a success; a failure has the zero value (the inline functions test IsFailure first).
func (r *Result[T]) Value() T { return r.value }

// Exception is `exceptionOrNull()`: the failure, nil for a success. It is a Throwable, so a nil one is a nil interface.
func (r *Result[T]) Exception() Throwable { return r.err }

// anyResult is a Result of any type argument, as Equals reads the other side.
type anyResult interface {
	parts() (value any, err Throwable, ok bool)
}

// parts is not ok for the nil pointer, the null of a `Result<T>?`.
func (r *Result[T]) parts() (any, Throwable, bool) {
	if r == nil {
		return nil, nil, false
	}
	return component(r.value), r.err, true
}

// Equals is Kotlin's `equals` (P-715): two successes with equal values, or two failures with equal exceptions, whatever their type arguments are.
// The value of a success is read as a component of a tuple is (component, P-731): a nil slice or map of a `Result<List<Int>?>` is null and not the
// empty list, in equals, hashCode and toString.
func (r *Result[T]) Equals(other any) bool {
	o, ok := unOpt(other).(anyResult)
	if !ok {
		return false
	}
	value, err, ok := o.parts()
	switch {
	case !ok:
		return false
	case r.err != nil || err != nil:
		return r.err != nil && err != nil && Equals(r.err, err)
	}
	return Equals(component(r.value), value)
}

// HashCode is Kotlin's `hashCode`: that of the value of a success, or of the exception of a failure, in 32 bits (P-806).
func (r *Result[T]) HashCode() int {
	if r.err != nil {
		return HashInt(HashCode(r.err))
	}
	return HashInt(HashCode(component(r.value)))
}

// String is Kotlin's `toString`: `Success(5)` or `Failure(ArithmeticException: / by zero)`, the text of the value or the exception.
func (r *Result[T]) String() string {
	if r.err != nil {
		return "Failure(" + ThrowableText(r.err) + ")"
	}
	return "Success(" + ToString(component(r.value)) + ")"
}
