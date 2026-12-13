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

## Amendment (P-246, 2026-12-12): `try` without a closure where Go needs none

Owner decision of 2026-12-12 (readable Go output, part 3). Panics stay the mechanism of Kotlin exceptions; what changes is the Go of the `try` sites that
can do without the closure called at once of S4-02 (`func() { defer func() { if _t := recover(); ... }(); ... }()` plus the `_tN` flags and result
temporaries that carry a `return` / `break` out of it). Every program behaves as before: the catch order, the exception object a catch sees (same class,
message, cause, stack line), rethrow, `finally` ordering and jumps. The analysis is `TryShapes` (backend), the Go is written by `IrToGo`; anything it does
not recognise keeps the closure.

### Shape A: error checks

A `try` is an **error check** when

1. it has no `finally` and one catch clause, of `Throwable`, `Exception` or `GoError` (the classes a Go `error` can be caught as);
2. its body has exactly one top-level statement that calls a Go function whose `error` is thrown (`rt.Check(f())` / `rt.Must(f())` before): the call alone,
   `val x = f()` or `x = f()`, with at most one value result that has no `nonNull` check (`rt.NonNil` throws) and a result conversion that cannot fail
   (none, `bytes`, `error`); no promoted method (`via`), no conversion / operator / copy / func-value member;
3. the arguments (and the receiver) of that call are **safe** (below), take no parameter conversion that can fail (struct by value, fixed-size array,
   sequence, function wrapper) and give Go nothing to call back into Kotlin with: no value of a function type, no Kotlin object whose class implements a
   Go interface;
4. every other statement of the body is **safe**.

**Safe** (cannot throw): constants; reads of locals and parameters (not `lateinit`); assignments of safe values; `val` declarations with a safe initializer;
string templates and `+` whose parts are strings, numbers, booleans or chars; the operators of numbers except the integer `/`, `%`, `mod`, `floorDiv`;
`==` of numbers, strings, booleans, chars or with `null`; comparisons; `!`, `&&`, `||`; `is`, `!is`, `as?`, smart casts; `if` / `when`, blocks and loops of
safe parts; `return` of the function, `break`, `continue`; `array.size`; a top-level `val` / `var` read (not `lateinit`, not delegated); a field read
`r.name` of a class of the program (a plain Go field: no accessor method, not `lateinit`, not delegated, not a fake override) whose receiver is **trusted**:
`this`, an extension receiver, a parameter of a named function (Kotlin checks a parameter on entry, so a `null` there fails at the call, outside the
`try`), or a `val` that holds a new object of the program. Everything else is not safe: any call of a Kotlin or Go function (a Go call may panic, also
one without an error), `!!`, `as`, indexing, an `object`, a constructor, a lambda, a read through a local that holds a call's or a field's value (Go code
can put a `nil` into a non-null Kotlin value, `json.Unmarshal` of a JSON `null`, whose read panics with a NullPointerException that the catch saw before).

The Go is the check that Go code writes (golden `try_error_checks`):

```go
n, err := strconv.Atoi(s)                // val n = atoi(s); a `try` value: `_t1, err := ...` replaces `var _t1 int`
if err != nil {
	e := rt.Catch[rt.Exception](err)     // only when `e` is read; `rt.Catch[rt.GoError](err)` alone when it is not
	return "not a number: " + rt.Str(e.Message())
}
<the rest of the body>
```

- `rt.Catch[T](err)` is the exception `rt.Must` would have thrown (the `Throwable` that Kotlin code returned through Go, a `GoError` around any other
  error); one that is no `T` is thrown on, as the catch clause would have let it pass. Its statement has the line of the Go call, so the stack of the
  `GoError` (captured at construction) shows the same `.kt` line as before. `catch (e: Throwable)` with an unread `e` needs no call.
- The statements of the body before the call run first; the rest follows the `if` when the catch cannot complete and every declaration of the rest has a
  Go name that no other local of the function has (Kotlin's scope of the body ends at the `try`; Go's block does not); otherwise the `if` scopes the
  call's variables and the rest is its `else` (`if x, err := f(); err != nil { ... } else { ... }`). The error variable is `err` (`err_1` when the
  function has a local `err`).
- `return`, `break` and `continue` in the body and the catch are plain Go jumps: no flag, no result temporary.

**Deliberate limit:** a Go function that returns an `error` is taken at its word, as Go code takes it: a panic inside it (a bug of the Go code, or a nil
receiver that Go code produced) is not caught by an error check; it goes on as an uncaught exception or to an outer `try` that still recovers. The
closure caught it before. The rule 3 exclusions keep the one Kotlin path into such a panic (a Kotlin callback without an error result) out.

### Shape B: the `try` that ends a function

A `try` that is the last statement of a function, lambda or method (also `var _t; try { ...; _t = v } catch ...; return _t`, what a `try` expression in a
`return` becomes, when every store of `_t` in the body ends its path), that is no error check, whose `finally` has no `return` (Q134 keeps the closure),
of a function that is no constructor and not a P-113 multi-result member, is deferred by the function itself:

```go
func Parse(s string) (result int) {          // the result is named when a catch sets it: `result`, `result_1` when the function has a local `result`
	defer func() { fmt.Println("done") }()   // finally: registered first, runs last
	defer func() {                           // the catch handler, as in the closure
		if _t1 := recover(); _t1 != nil {
			switch rt.ToThrowable(_t1).(type) {
			case rt.Exception:
				result = -1                  // `return -1` / the store of the `try` value in a catch
			default:
				panic(_t1)
			}
		}
	}()
	return Risky(s)                          // the body: its `return` is the function's
}
```

Nothing runs after the `try` in the function, so the deferred handler runs exactly where the closure's did: after the body, before the `defer`s that the
function registered earlier (`rt.Uncaught`, `rt.TestRecover`, a `defer { }` of the dialect, the `rt.RunDeferred` list of Q151). A `return` in a catch is
`result = v` and leaves the handler. When Go cannot see that the body ends the function (Kotlin can), `panic(rt.Unreachable())` follows it. The body's
statements join the function's block unless one of its declarations has a Go name that another local of the function has too (Kotlin's scope ends at the
`try`, Go's would not): then the body keeps a block `{ ... }` of its own. Where the stores of the `try` value became `return`s, an `else` after them is
dropped as P-243 does for the IR's own `return`s.

### Shape C: `try` / `finally` that ends a function

Shape B without catches: `defer` in the function, no named result (`l.Lock(); defer l.Unlock(); return b.balance` for a `withLock` that ends a function).
An inlined `use { }` is shape B since P-248 (below).

### Extension (P-248, 2026-12-13): inlined `try`s and `try`s at the end of a `try`

Shapes B and C did not see the `try` of an inline function (`use`, the `withLock` of `kotlinx.coroutines`, `runCatching`) whose source writes
`try { return block(this) } catch ... finally ...`: the inliner's `return` left the `try` with a jump, which ReturnableBlocks made a `for { ...; break }`
around the `try`, so the `try` never ended a function. Four changes, each of which keeps what a program does:

1. **ReturnableBlocks**: a `return@block v` at the end of the body or of a catch of a `try` that is the last statement of the inlined body is the store
   `_t = v` without a jump. The `finally` runs after the store as it ran after the `return`, and the block ends right after the `try`; a `return` inside the
   body or in the `finally` stays a jump. The `for { ...; break }` is gone wherever such a function is inlined (`use` in the middle of a function is a
   `{ var primary ...; func() { ... }() }` block).
2. **Shape B through blocks and copies**: the tail `try` may be the last statement of plain blocks at the end of the function (the inlined body:
   `var primary rt.Throwable = nil` of `use` runs first, before the `defer`s), and `var _t; ...; val n = _t; return n` returns `_t` (a `val` copy that only
   the next statement reads, of the same type). The function's own `defer`s then hold the close of `use`:

   ```go
   func Copied() int {
   	_t1 := NewRes("copied", false)
   	var primary rt.Throwable = nil
   	defer func() { if _t1 != nil { if primary == nil { _t1.Close() } else { /* close, addSuppressed */ } } }()
   	defer func() { if _t2 := recover(); _t2 != nil { switch e := rt.ToThrowable(_t2).(type) { case rt.Throwable: primary = e; panic(e) } } }()
   	fmt.Println("in " + _t1.Name)
   	return len(_t1.Name) * 2
   }
   ```

   A declaration of those blocks whose Go name another local of the function has keeps a Go block `{ ... }` around the level (a `defer` in a block is
   still the function's).
3. **Nested tails**: a `try` at the end of the body of a tail `try` ends the function too (its paths end in the function's `return`, or in the store of
   the outer `try`'s value); it is deferred after the outer handlers, so its handlers run first, as its closure's did, and the outer handler sees what the
   inner one lets through or throws (a panic in a deferred function replaces the one in flight, which `recover` in an earlier `defer` then sees). The same
   holds in the closure of a `try` that does not end a function: a `try` at the end of the closure's body that nothing jumps out of (no `return`, `break`,
   `continue`) is deferred by that closure, not by a closure of its own (`try { f.use { ... } } catch (e: GoError) { ... }` is one closure).

4. **No copy of an error check's value**: `var _t; try { _t = f() } catch ... { _t = v }; val n = _t` of an error check (shape A) prints `_t` as `n`
   (`n, err := f()`, `n = v` in the catch) and nothing for `val n = _t`, when `n` is read, has the type of `_t`, is its only reader, and no other local of
   the function has `n`'s Go name (`n` is declared where `_t` was, before the `try`: it must not hide a name that the `try` reads).

P-248's other two shapes are P-272, below.

### Extension (P-272, 2026-12-13): several Go calls in one error check, `defer c.Unlock()` on a user receiver

1. **Several Go calls (shape A).** Rule 2 of shape A allows more than one statement with a Go call whose `error` is thrown; every other statement is still
   **safe** (the predicate above, unchanged). Each call is checked where it is, with a copy of the catch:

   ```go
   x, err := strconv.Atoi(a)            // catch cannot complete: the checks follow each other
   if err != nil { rt.Catch[rt.Exception](err); return -1 }
   steps = 1                            // safe statements between the calls run between the checks
   y, err := strconv.Atoi(b)
   if err != nil { rt.Catch[rt.Exception](err); return -1 }

   if x, err := strconv.Atoi(a); err != nil { <catch> } else if y, err := strconv.Atoi(b); err != nil { <catch> } else { <rest> }   // catch completes
   ```

   The catch sees what it saw: the exception of the call that failed (the calls before it succeeded, the ones after it do not run, as Kotlin's body
   stopped there). **Copy, not a local func.** The other candidate, `handle := func(err error) T { <catch> }` called by each check, was measured against
   the copy (completion note of P-272): it is shorter only for a long catch, it cannot make a `break` / `continue` of the caller, a catch that
   returns on some paths only has no form at all (`return handle(err)` needs a return on every path), and it reads unlike Go code, which repeats the
   handling at each `if err != nil`. The copy keeps every jump a plain jump.
   It is limited to a catch that Go may see twice: its copies add at most four statements (`(calls - 1) * size`, an `if` / `when` counting one plus its
   branches), and it has no loop (a Go label is one per function), no `try`, no lambda, local function or class (a declaration of the file). A
   declaration of the body before the last call whose Go name is the name of a local the catch uses keeps the closure (a later copy of the catch would
   be in its Go scope; Kotlin's catch does not see the body's locals). Anything else keeps the closure, or shape B where the `try` ends a function.
2. **`defer c.M()` (shapes B, C and the closure).** A `finally` block that is one call of a method without arguments is `defer c.M()` when the receiver
   `c` is a `val` (not `lateinit`) or a parameter (`this`, an extension receiver, the receiver variable of an inlined function, a `_t<n>` of the
   lowering), read without a smart cast and not stored into in the `try`; and the method is declared with a pointer receiver on the struct `c` points to:
   a final class of the program (its own method, not a fake override: an inherited method is promoted through the embedded base), a Go struct of a
   binding stub (`recv = "pointer"`, no `via`, no `error` result), or a stdlib class that is a pointer to a Go struct (`*sync.Mutex`, `*sync.WaitGroup`,
   `*strings.Builder`, `*rt.Scope`). Then the receiver and the method value that `defer` evaluates at registration are what the Kotlin call reads at the
   end, registering cannot panic (a `nil` pointer reaches the method when it runs, as the Kotlin call would), and the struct is read when the method
   runs. A `var` (a closure may change it), a field, an interface or open class (a `nil` interface panics at the `defer`), a value receiver (the `defer`
   copies the struct) keep the func literal. This replaces P-125's rule on the Go name (`_t...` or `this`), which also took a user `var` whose name
   starts with `_t` (`var _tag = ...; try { _tag = ... } finally { _tag.leave() }` closed the old value: silently wrong, fixed).

### Cost

`rt/catch_test.go`, `go test -bench Try -benchmem` (Go 1.26, x86-64), `try { n = must(parse()) } catch (e: Exception) { n = -1 }`:

| Form | success | failure |
|---|---|---|
| closure + `defer` / `recover` (S4-02) | 7.5 ns, 0 allocs | 3.3 µs, 4 allocs (624 B) |
| the function's own `defer` / `recover` (shape B) | 6.2 ns, 0 allocs | 3.2 µs, 4 allocs |
| error check (shape A) | 1.9 ns, 0 allocs | 1.8 µs, 4 allocs |

The failure path is dominated by the `GoError` (its stack is captured at construction, `runtime.Callers`), which every form builds; the error check
saves the panic and the unwinding. The success path of the error check is the bare call and a compare.

### Consequences

- Most `try` sites around one Go call read like Go and cost nothing on success; generated Go is shorter (counts in P-246's completion note).
- Exceptions inside Go functions that return an `error` are not caught by an error check (the limit above), documented in `docs/dialect.md`.
- A function's Go signature can name its result (`(result int)`); interface method sets, `@Throws` wrappers and function types keep the unnamed one.
