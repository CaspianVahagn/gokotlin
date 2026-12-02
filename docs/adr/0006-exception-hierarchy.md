# 0006 · The exception hierarchy: hand-written in `rt`, the ADR-0002 shape, declared in the stdlib as intrinsics

## Status

Accepted (addendum to ADR-0002 for library superclasses)

## Date

2026-12-01

## Context

S4-01 provides `Throwable` and the exception classes of the standard library. Two ways were open: (a) hand-write them in `rt` and declare them in the
stdlib as mapped declarations, (b) write them in Kotlin and compile them like user classes. The pipeline emits no stdlib class into Go: `GoNaming` names
the classes of the user's files only, and the stdlib is analysed as Kotlin source whose declarations are inline, `@GoIntrinsic` or bodyless
(`stdlib/README.md`). Spec 05 asks for `rt.Throwable{Message, Cause, Kind, Stack}` that is a Go `error` with `Unwrap`, user subclasses by the S3-06 scheme,
`catch (e: X)` as an `is X` check, and never a typed nil `*Throwable` in an `error`.

## Decision

**(a), in the shape ADR-0002 gives an open class.** Every exception class `X` is, in `rt/throwable.go`:

```go
type Throwable interface { error; isThrowable(); Message() *string; Cause() Throwable; Kind() string; Stack() []uintptr; Unwrap() error }
type ThrowableBase struct { self Throwable; message *string; cause Throwable; stack []uintptr }
type Exception interface { Throwable; isException() }
type ExceptionBase struct { ThrowableBase }                 // a user subclass embeds it
func NewException(message *string, cause Throwable) Exception
func InitThrowable(b *ThrowableBase, self Throwable, message *string, cause Throwable)
```

- The **interface carries the Kotlin class name**: a Kotlin value of type `Exception` / `Throwable?` is an `rt.Exception` / `rt.Throwable` (`nil` is null), so the typed-nil trap
  cannot arise: constructors return the interface, `Unwrap` returns a nil `error` when there is no cause.
- **`is X` is a type assertion on the marker method** `isX()`, promoted through the embedded `XBase` of every subclass (an `IllegalStateExceptionBase` has `isException`, `isRuntimeException`, `isIllegalStateException`, not `isIllegalArgumentException`).
  `catch (e: X)` of S4-02 is `rt.Is[rt.X](recovered)` and `*rt.Throwable` need not exist. `Kind` is only for printing: each `XBase` and each generated user exception class defines `Kind()`; the most-derived one wins by embedding depth.
- **Deviation from the spec struct** (fields `Message`, `Cause`, `Kind`, `Stack`): the data is in the unexported fields of `ThrowableBase` behind the methods of the same names, because `message` and `cause` are `open` in Kotlin
  (a subclass overrides them, the generated accessor is the method `Message()`), and a struct field cannot share a name with a method. The text is `Kind: message` (`Kind` alone for a null message); `Error()` asks `self`, so overrides count.
- **The stack is captured in `InitThrowable`** (`runtime.Callers`), i.e. at construction; `rt.StackTraceToString` / `PrintStackTrace` print `function (file:line)`, causes after `Caused by:`. `//line` makes them `.kt` lines.
- **The stdlib declares the classes** (`stdlib/src/kotlin/Throwable.kt`, `Exceptions.kt`) with `@GoIntrinsic` constructors (`rt.NewX(\$0, \$1)`, `rt.NewXCause(\$0)`) and `@get:GoIntrinsic` for `message` / `cause`. `TypeMapper.EXCEPTIONS` maps the
  fq name to the Go name `rt.X`; no Go is generated for them. The three lists (stdlib, `rt`, `TypeMapper`) are kept in step by hand.
- **User subclasses** (`class AppEx(m: String) : Exception(m)`): the struct embeds `rt.ExceptionBase` (`rt.<Super>Base`); its constructor delegation is `rt.InitThrowable(&a.ThrowableBase, <self>, message, cause)`
  (`rt.InitThrowableCause` for `Exception(cause)`), `<self>` being `a` for a final class and `b.self` for an open one (the most-derived object); the class gets `Kind() string`; `String()` comes from `ThrowableBase`
  so a string template and `rt.ToString` print the text. An open user class embeds the `rt` interface in its own interface (`BaseEx` embeds `rt.IllegalStateException`).
  An override of `message` / `cause` is the method `Message()` / `Cause()`.
- `GoError` (a Go `error` seen as an exception) is `rt.GoError` with `Err` and `Unwrap`; `rt.ToThrowable(any)` converts a recovered value (extended with the runtime errors by S4-03).

## Consequences

- Nothing about the stdlib compilation changes: no stdlib class is compiled, the usual intrinsic mechanism and one `TypeMapper` table are enough.
- An exception class costs the hand-written block in `rt` (boilerplate of 12 lines per class; the structure is regular) and the three-way sync. A new stdlib exception needs an entry in all three.
- A user subclass costs one `Kind()` method and, as an open class, the `self` field of ADR-0002.
- Go code outside the generated package can use and catch the exceptions (`errors.As(err, &rt.IllegalStateException)`), and an `error` that is a user exception works with `errors.Is` / `Unwrap`.
- A user member called `Kind`, `Message`, `Cause`, `Stack`, `Unwrap`, `Error` or `String` in an exception subclass collides with the Go method: gokotlin gives such a member the Go name with a `_` suffix (`Kind_`, P-09, Q116, ADR-0017).

## Alternatives rejected

- **(b) the classes compiled from Kotlin**: needs the stdlib classes emitted into every program or an `rt` that is generated; `Throwable` needs `runtime.Callers`, `error` and `Unwrap` that Kotlin cannot express; the stdlib compilation mode would need class emission (an S0 design change).
- **One struct `rt.Throwable` with a `Kind` string and `is X` by walking a parent chain**: the spec shape. `is X` would be a string/chain comparison unlike every other class test (ADR-0002/0005), user subclasses could not add fields without embedding, and `catch` could not be `rt.Is[T]`.
- **`Kind` from `reflect` on `self`**: needs a rule to strip the `Base` suffix of an open class and gives a wrong name for a class actually called `...Base`; a generated method is exact.
