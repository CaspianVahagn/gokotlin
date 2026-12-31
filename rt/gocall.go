package rt

import (
	"context"
	"errors"
	"io"
	"reflect"
	"runtime"
	"unicode/utf8"
)

// Helpers of the code generated for calls into Go (S5-07, docs/spec/06-go-interop.md). A Go function that returns a value and an `error` is called as
// `rt.Must(f(args))`: Go passes the results of a call on as the arguments of another, so the call stays one expression, in whatever expression the Kotlin
// call stood. The `error` becomes the exception of Kotlin: a Throwable that a Kotlin class returned through Go (S5-08) is thrown again as it is, any
// other error is a GoError whose `Err()` / `Unwrap()` is the original, so `errors.Is` / `errors.As` reach it.

// goThrowable is the exception for the error err that a Go function returned.
func goThrowable(err error) Throwable {
	if t, ok := err.(Throwable); ok {
		return t
	}
	return NewGoError(err)
}

// Rethrow throws the error err that the `(T, error)` wrapper of a `@Throws` function returned (P-39, ADR-0030 #5) as the exception it is: the same object, so its stack is the
// one of the place where it was created; an error that is not a Throwable becomes a GoError. A nil error is not thrown.
func Rethrow(err error) {
	if err != nil {
		throwGo(err)
	}
}

// throwGo throws the exception for the non-nil error err. It stays a call (not inlined), so that the success path of Must / Check / Rethrow costs a
// compare and those helpers are inlined at the call site (P-372).
//
//go:noinline
func throwGo(err error) {
	panic(goThrowable(err))
}

// Check is the call of a Go function whose only result is an `error`: a non-nil error is thrown.
func Check(err error) {
	if err != nil {
		throwGo(err)
	}
}

// Catch is the exception that `catch (e: T)` sees for the non-nil error err of a Go call whose `try` is compiled as an error check (P-246, ADR-0006
// amendment): the same exception that Must / Check would have thrown (err itself when it is a Throwable that Kotlin code returned through Go, a
// GoError around it otherwise). An exception that is no T is not caught: it is thrown on, as the catch clause would have let it pass.
func Catch[T Throwable](err error) T {
	t := goThrowable(err)
	if c, ok := t.(T); ok {
		return c
	}
	panic(t)
}

// Must is the value of a Go call `(T, error)`: a non-nil error is thrown.
func Must[T any](v T, err error) T {
	if err != nil {
		throwGo(err)
	}
	return v
}

// Must2 is the call `(A, B, error)` as a Kotlin Pair; a non-nil error is thrown.
func Must2[A, B any](a A, b B, err error) *Pair[A, B] {
	if err != nil {
		throwGo(err)
	}
	return &Pair[A, B]{First: a, Second: b}
}

// Must3 is the call `(A, B, C, error)` as a Kotlin Triple; a non-nil error is thrown.
func Must3[A, B, C any](a A, b B, c C, err error) *Triple[A, B, C] {
	if err != nil {
		throwGo(err)
	}
	return &Triple[A, B, C]{First: a, Second: b, Third: c}
}

// MustValues2 is the call `(A, B, error)` of the `@Throws` wrapper of a Kotlin function with the Go results of a Pair (P-363, ADR-0055 phase 3), from Kotlin code of
// another Go package: the values as they are (Must2 makes the Pair of a Go call), a non-nil error is thrown. MustValues3 / MustValues4 are the same for three and
// four values (a Triple, a nullable Pair with its `ok` flag, a nullable Triple with its flag); Go passes the results of the wrapper's call on as the arguments.
func MustValues2[A, B any](a A, b B, err error) (A, B) {
	if err != nil {
		panic(goThrowable(err))
	}
	return a, b
}

// MustValues3 is MustValues2 for three values.
func MustValues3[A, B, C any](a A, b B, c C, err error) (A, B, C) {
	if err != nil {
		panic(goThrowable(err))
	}
	return a, b, c
}

// MustValues4 is MustValues2 for four values.
func MustValues4[A, B, C, D any](a A, b B, c C, d D, err error) (A, B, C, D) {
	if err != nil {
		panic(goThrowable(err))
	}
	return a, b, c, d
}

// EOFLater is the result of a Go read that may hand over data together with io.EOF (P-341, ADR-0054): `Read` / `ReadAt` (`(n int, err error)`), and
// `ReadString` / `ReadBytes` / `ReadSlice` (the text up to the delimiter, or what was left when the stream ended). When the call returned data (n > 0, a
// non-empty string or slice) and the error is io.EOF itself, the error is dropped: Kotlin gets the data, and the next call, which returns nothing but io.EOF
// (the io.Reader contract: "The next Read should return 0, EOF"), throws it. Every other result passes as it is, so an error other than io.EOF is thrown
// even when data came with it. The code generator wraps exactly those calls, `rt.Must(rt.EOFLater(r.Read(buf)))`; Must itself stays "value or error".
func EOFLater[T int | string | []byte](v T, err error) (T, error) {
	if err != io.EOF {
		return v, err
	}
	switch x := any(v).(type) {
	case int:
		if x > 0 {
			return v, nil
		}
	case string:
		if x != "" {
			return v, nil
		}
	case []byte:
		if len(x) > 0 {
			return v, nil
		}
	}
	return v, err
}

// MakePair is the call `(A, B)` of a Go function as a Kotlin Pair (`val (a, b) = f()` does not need one: the codegen assigns the results directly).
func MakePair[A, B any](a A, b B) *Pair[A, B] { return &Pair[A, B]{First: a, Second: b} }

// MakeTriple is the call `(A, B, C)` of a Go function as a Kotlin Triple.
func MakeTriple[A, B, C any](a A, b B, c C) *Triple[A, B, C] {
	return &Triple[A, B, C]{First: a, Second: b, Third: c}
}

// The helpers below make the Kotlin value of a call of a Kotlin function whose nullable `Pair` / `Triple` result is Go results (P-349, ADR-0055 phase 3):
// with the niche, null is the niche component nil (`MakePairNil1`: the first, a class or interface of the program); without one, a trailing `ok bool`
// (`MakePairOk`). The pair is made only for a value; null is the nil pointer. A destructuring reads the results directly and needs none of them.

// MakePairOk is the results `(a, b, ok)` as a nullable Pair: nil when ok is false.
func MakePairOk[A, B any](a A, b B, ok bool) *Pair[A, B] {
	if !ok {
		return nil
	}
	return &Pair[A, B]{First: a, Second: b}
}

// MakeTripleOk is the results `(a, b, c, ok)` as a nullable Triple: nil when ok is false.
func MakeTripleOk[A, B, C any](a A, b B, c C, ok bool) *Triple[A, B, C] {
	if !ok {
		return nil
	}
	return &Triple[A, B, C]{First: a, Second: b, Third: c}
}

// MakePairNil1 is the results `(a, b)` as a nullable Pair whose niche is a: nil when a is nil.
func MakePairNil1[A comparable, B any](a A, b B) *Pair[A, B] {
	var null A
	if a == null {
		return nil
	}
	return &Pair[A, B]{First: a, Second: b}
}

// MakePairNil2 is the results `(a, b)` as a nullable Pair whose niche is b: nil when b is nil.
func MakePairNil2[A any, B comparable](a A, b B) *Pair[A, B] {
	var null B
	if b == null {
		return nil
	}
	return &Pair[A, B]{First: a, Second: b}
}

// MakeTripleNil1 is the results `(a, b, c)` as a nullable Triple whose niche is a: nil when a is nil.
func MakeTripleNil1[A comparable, B, C any](a A, b B, c C) *Triple[A, B, C] {
	var null A
	if a == null {
		return nil
	}
	return &Triple[A, B, C]{First: a, Second: b, Third: c}
}

// MakeTripleNil2 is the results `(a, b, c)` as a nullable Triple whose niche is b: nil when b is nil.
func MakeTripleNil2[A any, B comparable, C any](a A, b B, c C) *Triple[A, B, C] {
	var null B
	if b == null {
		return nil
	}
	return &Triple[A, B, C]{First: a, Second: b, Third: c}
}

// MakeTripleNil3 is the results `(a, b, c)` as a nullable Triple whose niche is c: nil when c is nil.
func MakeTripleNil3[A, B any, C comparable](a A, b B, c C) *Triple[A, B, C] {
	var null C
	if c == null {
		return nil
	}
	return &Triple[A, B, C]{First: a, Second: b, Third: c}
}

// ResultErr is the `fResult` form of a Go call `error`: a Result of Unit that holds the error as its failure.
func ResultErr(err error) *Result[struct{}] {
	if err != nil {
		return ResultFailure[struct{}](goThrowable(err))
	}
	return ResultSuccess(struct{}{})
}

// ResultOf is the `fResult` form of a Go call `(T, error)`.
func ResultOf[T any](v T, err error) *Result[T] {
	if err != nil {
		return ResultFailure[T](goThrowable(err))
	}
	return ResultSuccess(v)
}

// ResultOf2 is the `fResult` form of a Go call `(A, B, error)`.
func ResultOf2[A, B any](a A, b B, err error) *Result[*Pair[A, B]] {
	if err != nil {
		return ResultFailure[*Pair[A, B]](goThrowable(err))
	}
	return ResultSuccess(&Pair[A, B]{First: a, Second: b})
}

// ResultOf3 is the `fResult` form of a Go call `(A, B, C, error)`.
func ResultOf3[A, B, C any](a A, b B, c C, err error) *Result[*Triple[A, B, C]] {
	if err != nil {
		return ResultFailure[*Triple[A, B, C]](goThrowable(err))
	}
	return ResultSuccess(&Triple[A, B, C]{First: a, Second: b, Third: c})
}

// ResultFailureOf is the failed Result[T] of the Go error err: the `fResult` form of a call whose results are converted one by one (the success is built by the caller).
func ResultFailureOf[T any](err error) *Result[T] { return ResultFailure[T](goThrowable(err)) }

// ResultOfBytes is ResultOf for a `[]byte` result, which Kotlin holds as a `[]int8`: a non-null `ByteArray`, so a nil one is the empty array
// (`getOrNull()` reads it as not null, ADR-0019, P-346).
func ResultOfBytes(b []byte, err error) *Result[[]int8] {
	if err != nil {
		return ResultFailure[[]int8](goThrowable(err))
	}
	return ResultSuccess(OrEmpty(Int8s(b)))
}

// ResultOfSlice is ResultOf for a slice result that Kotlin types as a non-null `List<T>` (`Result<List<String>>`): a nil slice is the empty list,
// so `getOrNull()` of a success is never null (ADR-0019, P-346). No allocation.
func ResultOfSlice[S ~[]E, E any](v S, err error) *Result[S] {
	if err != nil {
		return ResultFailure[S](goThrowable(err))
	}
	return ResultSuccess(OrEmpty(v))
}

// ResultOfMap is ResultOfSlice for a map result (`Result<Map<K, V>>`): a nil map is a new empty map.
func ResultOfMap[M ~map[K]V, K comparable, V any](v M, err error) *Result[M] {
	if err != nil {
		return ResultFailure[M](goThrowable(err))
	}
	return ResultSuccess(OrEmptyMap(v))
}

// ResultOfPtr is ResultOf for a struct result, which Kotlin holds as a pointer to a copy.
func ResultOfPtr[T any](v T, err error) *Result[*T] {
	if err != nil {
		return ResultFailure[*T](goThrowable(err))
	}
	return ResultSuccess(&v)
}

// WrapError is a Go `error` value (not the failure of a call) as Kotlin sees it, a `GoError?`: nil stays nil; a GoError stays itself.
func WrapError(err error) GoError {
	if err == nil {
		return nil
	}
	if g, ok := err.(GoError); ok {
		return g
	}
	return NewGoError(err)
}

// ErrorOf is the Go `error` that a Kotlin `GoError?` stands for, where a Go function takes an `error` (`errors.Is(err, target)`): the error that the GoError wraps (so that
// `errors.Is` compares the identity of the original, not of the wrapper), nil for null; any other exception is itself an `error`.
func ErrorOf(e GoError) error {
	if e == nil {
		return nil
	}
	return e.Err()
}

// ErrorOfThrowable is ErrorOf for a value of the Kotlin type `Throwable` / `Exception` (P-404, Q797), where a Go function takes an `any`
// (`fmt.Println(e)` in a `catch (e: Exception)`): the error that a GoError wraps, as ErrorOf gives it for a statically typed GoError, so fmt prints
// Go's text and `%w` wraps the Go error itself; any other exception is itself (a Go `error` whose text is Kotlin's `toString`); null is nil. The
// result is an `error`, not an `any`, so that `go vet` accepts it as the operand of `%w`.
func ErrorOfThrowable(t Throwable) error {
	if g, ok := t.(GoError); ok {
		return g.Err()
	}
	if t == nil {
		return nil
	}
	return t
}

// ErrorOfValue is ErrorOf for a value of the Kotlin type `GoErrorValue` (P-868), a GoError or an error that Go made: the error that a GoError wraps, any other one itself.
func ErrorOfValue(err error) error {
	if g, ok := err.(GoError); ok {
		return g.Err()
	}
	return err
}

// BytesList is the Kotlin `List<List<Byte>>`, a `[][]int8`, as the Go `[][]byte` (the outer slice is a copy, the byte slices share their memory).
func BytesList(b [][]int8) [][]byte {
	if b == nil {
		return nil
	}
	out := make([][]byte, len(b))
	for i, x := range b {
		out[i] = Bytes(x)
	}
	return out
}

// Int8sList is the Go `[][]byte` b as the Kotlin `List<List<Byte>>`, a `[][]int8`.
func Int8sList(b [][]byte) [][]int8 {
	if b == nil {
		return nil
	}
	out := make([][]int8, len(b))
	for i, x := range b {
		out[i] = OrEmpty(Int8s(x)) // a `List<ByteArray>`: a nil element is the empty array, not null (P-346)
	}
	return out
}

// EncodeToByteArray is Kotlin's `String.encodeToByteArray()`: the UTF-8 bytes of s (a copy).
func EncodeToByteArray(s string) []int8 { return Int8s([]byte(s)) }

// DecodeToString is Kotlin's `ByteArray.decodeToString()`: the bytes of b as a string (UTF-8, a copy). Malformed UTF-8 is replaced by U+FFFD as on the JVM
// (P-403, see ValidUTF8); valid UTF-8 is the plain conversion.
func DecodeToString(b []int8) string { return string(ValidUTF8(Bytes(b))) }

// ValidUTF8 is b when it is valid UTF-8 (no copy, one scan), else a copy in which every malformed subsequence is one U+FFFD, as the JVM's decoder
// (`String(bytes, UTF_8)`, Kotlin's `decodeToString()`) replaces it: a "maximal subpart" of an ill-formed sequence (a valid prefix of a well-formed sequence
// that the next byte does not continue, or a byte that starts none) becomes one replacement, so `E2 82 41` is `\uFFFDA` and `FF FF` is two. Go's
// `strings.ToValidUTF8` would give one replacement for a whole run, and ranging over a string one per byte of a truncated sequence. The generated code
// writes `string(rt.ValidUTF8(b))`, which Go still compiles to an allocation-free `m[string(...)]` in a map read (P-312).
func ValidUTF8(b []byte) []byte {
	if utf8.Valid(b) {
		return b
	}
	out := make([]byte, 0, len(b)+8)
	for i := 0; i < len(b); {
		r, size := utf8.DecodeRune(b[i:])
		if r != utf8.RuneError || size != 1 {
			out = append(out, b[i:i+size]...)
			i += size
			continue
		}
		out = utf8.AppendRune(out, utf8.RuneError)
		i += malformedLen(b[i:])
	}
	return out
}

// malformedLen is the length of the maximal subpart of an ill-formed sequence at the start of b (b[0] is not the start of a valid sequence): the lead byte
// and the continuation bytes of its well-formed prefix, at least 1: the maximal subparts of the Unicode standard, as the JDK's UTF-8 decoder counts them
// (it differs from the standard only for an encoded surrogate, ED A0..BF xx, which is one replacement).
func malformedLen(b []byte) int {
	lo, hi := byte(0x80), byte(0xBF) // the range of the second byte
	var need int                     // continuation bytes of a well-formed sequence
	switch c := b[0]; {
	case c >= 0xC2 && c <= 0xDF:
		need = 1
	case c == 0xE0:
		need, lo = 2, 0xA0
	case c >= 0xE1 && c <= 0xEC, c == 0xEE, c == 0xEF:
		need = 2
	case c == 0xED: // the JVM takes ED A0..BF (an encoded surrogate) as a continuation: ED A0 80 is one U+FFFD (Unicode's table would say three)
		need = 2
	case c == 0xF0:
		need, lo = 3, 0x90
	case c >= 0xF1 && c <= 0xF3:
		need = 3
	case c == 0xF4:
		need, hi = 3, 0x8F
	default: // a stray continuation byte, C0, C1, F5..FF
		return 1
	}
	n := 1
	for n <= need && n < len(b) {
		if b[n] < lo || b[n] > hi {
			break
		}
		lo, hi = 0x80, 0xBF
		n++
	}
	return n
}

// The wrappers of a Kotlin body whose exception is a Go `error` (Try*, TryImpl*, the lambdas of Caught / CaughtValue): the body returns the values and may throw. A
// Throwable that the body throws is the `error` that Go gets (the values are then the zero values); a panic that is not a Throwable is not Kotlin's and goes on.
// `recover` works here because the function that calls it is itself the one deferred.

func caught(err *error) { catchValue(recover(), err) }

// CatchGo is deferred by the Go method that wraps a Kotlin member implementing a Go interface method (S5-08, P-373): `defer rt.CatchGo(&err)`, with `err` the
// named `error` result. An exception that the member throws is the error that Go gets (the other results stay the zero values); a thrown GoError is the Go
// error that it wraps, as in CaughtValue (see unwrapGoError); a panic that is not a Throwable goes on. It is the deferred function itself, so `recover` works
// in it, and the defer is open-coded: the call costs no closure and no generic frame (TryImpl* did).
func CatchGo(err *error) {
	if r := recover(); r != nil {
		catchValue(r, err)
		unwrapGoError(err)
	}
}

// unwrapGoError replaces the GoError *err by the Go error that it wraps (P-314, P-329): Kotlin code has no way to return a Go error from a member or lambda
// whose Kotlin form returns only the value (`override fun read(p: ByteArray): Int`), it throws one (`throw EOF!!`), and Go compares sentinels with ==
// (`err == io.EOF` in io.ReadAll, bufio.Scanner); a wrapped error (`fmt.Errorf("...: %w", io.EOF)`) stays itself, so errors.Is sees through it as before. Any
// other error stays as it is.
func unwrapGoError(err *error) {
	if g, ok := (*err).(GoError); ok && g.Err() != nil {
		*err = g.Err()
	}
}

// Caught is deferred by a Kotlin lambda that Go calls as a function whose result is an `error` (P-287: `fs.WalkDirFunc`, `exec.Cmd.Cancel`,
// `defer rt.Caught(&result)`): an exception that the lambda throws is the error that it returns. A thrown GoError is the Go error that it wraps (P-342,
// Q796: the rule of TryImpl and CaughtValue), so `throw skipDir!!` is fs.SkipDir itself and WalkDir's == sees it; any other Throwable is the error as it is,
// a Go runtime error is the Kotlin exception of its kind; any other panic goes on.
func Caught(err *error) {
	if r := recover(); r != nil {
		catchValue(r, err)
		unwrapGoError(err)
	}
}

// CaughtValue is deferred by a Kotlin lambda that Go calls as a function whose results are a value and an `error` (P-314: `jwt.Keyfunc`,
// `func(*Token) (any, error)`, `defer rt.CaughtValue(&err)`): the lambda returns the value, and an exception that it throws is the error. A GoError is
// the Go error that it stands for (throwing is the only way such a lambda has to return a Go error, so Go's sentinels stay comparable with ==),
// any other Throwable is the error as it is, a Go runtime error is the Kotlin exception of its kind; any other panic goes on.
func CaughtValue(err *error) {
	r := recover()
	if r == nil {
		return
	}
	catchValue(r, err)
	unwrapGoError(err)
}

func catchValue(r any, err *error) {
	if r == nil {
		return
	}
	t, ok := r.(Throwable)
	if !ok {
		// a Go runtime error (nil dereference, index out of range, ...) is the Kotlin exception of its kind, as in a `try` (ToThrowable, Q166); any other panic goes on
		re, isRuntime := r.(runtime.Error)
		if !isRuntime {
			panic(r)
		}
		t = ToThrowable(re)
	}
	*err = t
}

// TryErr runs body, a Kotlin function that has no result (the wrapper of a `@Throws` function, ADR-0030 #5, or a Go consumer's call of a Kotlin function): the
// error is the exception that it threw, a GoError too (so a Kotlin caller of another package throws the same object again), nil when it returned.
func TryErr(body func()) (err error) {
	defer caught(&err)
	body()
	return nil
}

// Try is TryErr for a function with one result: `(value, nil)`, or `(zero, exception)` when it threw.
func Try[T any](body func() T) (v T, err error) {
	defer caught(&err)
	return body(), nil
}

// TryImplErr (and TryImpl, TryImpl2, TryImpl3) are the wrappers that the generated Go methods of S5-08 used up to P-373, which emits the named results and
// `defer rt.CatchGo(&err)` instead; they stay for Go code generated before it.
//
// TryImplErr runs body, the Kotlin member without a result that implements a Go method whose only result is an `error` (S5-08: `Close() error`): the error is
// the exception that it threw, a thrown GoError the Go error that it wraps (P-329, as CaughtValue), nil when it returned. Try / TryErr (the `@Throws` wrappers
// and the helpers of a Go consumer, ADR-0030) keep the exception itself.
func TryImplErr(body func()) (err error) {
	defer CatchGo(&err)
	body()
	return nil
}

// TryImpl is TryImplErr for a member with one result (`Read(p) (int, error)`): `(value, nil)`, or `(zero, error)` when it threw. A Kotlin `io.Reader`
// ends its stream with `throw EOF!!`, which Go gets as io.EOF itself.
func TryImpl[T any](body func() T) (v T, err error) {
	defer CatchGo(&err)
	return body(), nil
}

// TryImpl2 is TryImpl for a member with two results.
func TryImpl2[A, B any](body func() (A, B)) (a A, b B, err error) {
	defer CatchGo(&err)
	a, b = body()
	return a, b, nil
}

// TryImpl3 is TryImpl for a member with three results.
func TryImpl3[A, B, C any](body func() (A, B, C)) (a A, b B, c C, err error) {
	defer CatchGo(&err)
	a, b, c = body()
	return a, b, c, nil
}

// TryCtxErr is TryErr for a `@Throws suspend` function (P-42, ADR-0030 #6): when the exception is a CancellationException and ctx is done, the error is `ctx.Err()`
// (`context.Canceled`, `context.DeadlineExceeded`), so `errors.Is(err, context.Canceled)` holds for the Go caller. A CancellationException of a ctx that is still live (a `withTimeout` inside the body)
// is a cancelledError (P-139); any other exception is the error as in TryErr.
func TryCtxErr(ctx context.Context, body func()) (err error) {
	defer func() {
		catchValue(recover(), &err)
		err = cancelError(ctx, err)
	}()
	body()
	return nil
}

// MustCtx is Must for the wrapper of a `@Throws suspend` function called from Kotlin code of another Go package (P-42), `rt.MustCtx(ctx, func() (int, error) { return core.Fetch(ctx, n) })`
// (Go cannot pass `ctx` and the two results of a call as the arguments of one call): an error that is the cancellation of ctx (`ctx.Err()`, which TryCtx made of the
// CancellationException) is thrown as the CancellationException of ctx again, so the calling coroutine ends as cancelled.
func MustCtx[T any](ctx context.Context, call func() (T, error)) T {
	v, err := call()
	rethrowCtx(ctx, err)
	return v
}

// CheckCtx is Check for a `@Throws suspend` function without a result (see MustCtx).
func CheckCtx(ctx context.Context, call func() error) { rethrowCtx(ctx, call()) }

func rethrowCtx(ctx context.Context, err error) {
	if err == nil {
		return
	}
	// the cancellation that the body raised itself, kept by TryCtx: the exception goes on (P-139)
	if ce, ok := err.(*cancelledError); ok {
		panic(ce.cause)
	}
	if ctx.Err() != nil && (errors.Is(err, context.Canceled) || errors.Is(err, context.DeadlineExceeded)) {
		if _, isThrowable := err.(Throwable); !isThrowable {
			panic(cancelledBy(ctx))
		}
	}
	panic(goThrowable(err))
}

// TryCtx is TryCtxErr for a function with one result.
func TryCtx[T any](ctx context.Context, body func() T) (v T, err error) {
	defer func() {
		catchValue(recover(), &err)
		err = cancelError(ctx, err)
	}()
	return body(), nil
}

// TryCtx2 is TryCtx for a function with two results (P-363: a `@Throws suspend` function with the Go results of a Pair).
func TryCtx2[A, B any](ctx context.Context, body func() (A, B)) (a A, b B, err error) {
	defer func() {
		catchValue(recover(), &err)
		err = cancelError(ctx, err)
	}()
	a, b = body()
	return a, b, nil
}

// TryCtx3 is TryCtx for a function with three results.
func TryCtx3[A, B, C any](ctx context.Context, body func() (A, B, C)) (a A, b B, c C, err error) {
	defer func() {
		catchValue(recover(), &err)
		err = cancelError(ctx, err)
	}()
	a, b, c = body()
	return a, b, c, nil
}

// TryCtx4 is TryCtx for a function with four results.
func TryCtx4[A, B, C, D any](ctx context.Context, body func() (A, B, C, D)) (a A, b B, c C, d D, err error) {
	defer func() {
		catchValue(recover(), &err)
		err = cancelError(ctx, err)
	}()
	a, b, c, d = body()
	return a, b, c, d, nil
}

// MustCtxValues2 is MustCtx for the wrapper of a `@Throws suspend` function with two values (P-363): the values, a non-nil error thrown as MustCtx does.
func MustCtxValues2[A, B any](ctx context.Context, call func() (A, B, error)) (A, B) {
	a, b, err := call()
	rethrowCtx(ctx, err)
	return a, b
}

// MustCtxValues3 is MustCtxValues2 for three values.
func MustCtxValues3[A, B, C any](ctx context.Context, call func() (A, B, C, error)) (A, B, C) {
	a, b, c, err := call()
	rethrowCtx(ctx, err)
	return a, b, c
}

// MustCtxValues4 is MustCtxValues2 for four values.
func MustCtxValues4[A, B, C, D any](ctx context.Context, call func() (A, B, C, D, error)) (A, B, C, D) {
	a, b, c, d, err := call()
	rethrowCtx(ctx, err)
	return a, b, c, d
}

// cancelError is ctx.Err() for the CancellationException err of a done ctx; the CancellationException of a ctx that is still live (a `withTimeout` or the cancelled job
// of the body itself) is a [cancelledError], which is the exception for `errors.As` and the context error for `errors.Is` (P-139, ADR-0030 #6); any other err as it is.
func cancelError(ctx context.Context, err error) error {
	t, ok := err.(Throwable)
	if !ok || !isCancellation(t) {
		return err
	}
	if ctx.Err() != nil {
		return ctx.Err()
	}
	return asContextError(t)
}

// cancelledError is the error of a `@Throws suspend` function whose body raised a CancellationException of its own (P-139, Q416): `errors.Is(err, context.DeadlineExceeded)`
// holds for a TimeoutCancellationException and `errors.Is(err, context.Canceled)` for any other, and the exception is the cause that `Unwrap` returns (so `errors.As`
// finds it, and a Kotlin caller of another Go package gets it thrown again, see rethrowCtx).
type cancelledError struct {
	cause  Throwable
	target error
}

func (e *cancelledError) Error() string { return e.cause.Error() }

func (e *cancelledError) Unwrap() error { return e.cause }

func (e *cancelledError) Is(target error) bool { return target == e.target }

// asContextError is the cancelledError of the CancellationException t.
func asContextError(t Throwable) error {
	if _, timeout := t.(TimeoutCancellationException); timeout {
		return &cancelledError{cause: t, target: context.DeadlineExceeded}
	}
	return &cancelledError{cause: t, target: context.Canceled}
}

// Try2 is Try for a function or member with two results (P-363: the `@Throws` wrapper of a function with the Go results of a Pair).
func Try2[A, B any](body func() (A, B)) (a A, b B, err error) {
	defer caught(&err)
	a, b = body()
	return a, b, nil
}

// Try3 is Try for a member with three results.
func Try3[A, B, C any](body func() (A, B, C)) (a A, b B, c C, err error) {
	defer caught(&err)
	a, b, c = body()
	return a, b, c, nil
}

// Try4 is Try for a function with four results (P-363: the `@Throws` wrapper of a nullable Triple with its `ok` flag).
func Try4[A, B, C, D any](body func() (A, B, C, D)) (a A, b B, c C, d D, err error) {
	defer caught(&err)
	a, b, c, d = body()
	return a, b, c, d, nil
}

// DerefAll is the Go `[]T` of the Kotlin list `[]*T` of Go structs held by pointer (P-115): each element is copied out of its pointer, a
// nil slice stays nil. It is what a spread `options(*list)` and a `List<Option<T>>` parameter become where Go takes `...Option[T]` / `[]Option[T]`.
func DerefAll[T any](p []*T) []T {
	if p == nil {
		return nil
	}
	out := make([]T, len(p))
	for i, x := range p {
		out[i] = Deref(x)
	}
	return out
}

// ConvertAll converts every element of xs to the type To, where Go has no conversion between the two slice types: a Kotlin `Array<Cmd>` is `[]func() uv.Event`
// and `tea.Batch(cmds ...tea.Cmd)` needs `[]tea.Cmd` (P-120, Q475). A nil slice stays nil.
func ConvertAll[To, From any](xs []From) []To {
	if xs == nil {
		return nil
	}
	to := reflect.TypeFor[To]()
	out := make([]To, len(xs))
	for i, x := range xs {
		if v := reflect.ValueOf(x); v.IsValid() {
			out[i] = v.Convert(to).Interface().(To)
		}
	}
	return out
}

// ConvertValues is [ConvertAll] for the values of a map: `Map<String, H>` (`map[string]map[string]any`) given to an `any` is `map[string]gin.H` (P-137, Q201). A nil map stays nil.
func ConvertValues[To any, K comparable, From any](m map[K]From) map[K]To {
	if m == nil {
		return nil
	}
	to := reflect.TypeFor[To]()
	out := make(map[K]To, len(m))
	for k, x := range m {
		if v := reflect.ValueOf(x); v.IsValid() {
			out[k] = v.Convert(to).Interface().(To)
		}
	}
	return out
}

// PtrAll is the Kotlin list `[]*T` of the Go `[]T` of structs by value (P-115): each element is boxed (a copy), a nil slice stays nil.
func PtrAll[T any](v []T) []*T {
	if v == nil {
		return nil
	}
	out := make([]*T, len(v))
	for i, x := range v {
		out[i] = &x
	}
	return out
}

// PtrValues is the Kotlin `Map<K, V>` (`map[K]*V`) of the Go `map[K]V` of structs by value (P-429): each value is boxed (a copy), a nil map stays nil.
func PtrValues[K comparable, V any](m map[K]V) map[K]*V {
	if m == nil {
		return nil
	}
	out := make(map[K]*V, len(m))
	for k, x := range m {
		out[k] = &x
	}
	return out
}

// DerefValues is the Go `map[K]V` of the Kotlin `Map<K, V>` (`map[K]*V`) of structs held by pointer (P-429): each value is copied out of its pointer, a nil map
// stays nil. A nil value is a NullPointerException.
func DerefValues[K comparable, V any](m map[K]*V) map[K]V {
	if m == nil {
		return nil
	}
	out := make(map[K]V, len(m))
	for k, x := range m {
		out[k] = Deref(x)
	}
	return out
}

// Integer is every Go integer type: the element types that [ConvertNums] converts.
type Integer interface {
	~int | ~int8 | ~int16 | ~int32 | ~int64 | ~uint | ~uint8 | ~uint16 | ~uint32 | ~uint64 | ~uintptr
}

// ConvertEach is the slice of convert(x) for the elements x of xs, a new slice, nil for nil (P-443): a list of functions or errors whose Kotlin and Go types differ.
func ConvertEach[From, To any](xs []From, convert func(From) To) []To {
	if xs == nil {
		return nil
	}
	out := make([]To, len(xs))
	for i, x := range xs {
		out[i] = convert(x)
	}
	return out
}

// Append is `b.add(x)` of a variable or field of a defined Go slice type (`net.Buffers`, P-799) where `*s = append(*s, x)` written in place could read the slice before
// the call in x that changes it: the element is evaluated before Append reads *s.
func Append[S ~[]E, E any](s *S, x E) { *s = append(*s, x) }

// ConvertPtr is a pointer to a new variable that holds *p converted to [To], nil for nil (P-442): a Go field or result `*uint32` is the Kotlin `UInt?`, a `*uint` (Q213), and
// back. A copy: neither side sees what the other writes through its pointer later.
func ConvertPtr[To, From Integer](p *From) *To {
	if p == nil {
		return nil
	}
	v := To(*p)
	return &v
}

// ConvertNums is the slice [From] of the integers v as a slice of [To], each element converted as Go converts `To(x)` (a copy, a nil slice stays nil) (P-429): the Go
// `[]uint32` is the Kotlin `List<UInt>` (`[]uint`, Q213), a Kotlin list that goes into a `[]uint32` parameter is converted back, a value above the range is truncated as
// for a `UInt` that goes into a `uint32` parameter.
func ConvertNums[To, From Integer](v []From) []To {
	if v == nil {
		return nil
	}
	out := make([]To, len(v))
	for i, x := range v {
		out[i] = To(x)
	}
	return out
}
