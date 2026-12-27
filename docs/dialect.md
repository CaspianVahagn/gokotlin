# gokotlin dialect reference

gokotlin accepts Kotlin syntax and compiles it to Go source. Where Kotlin and Go semantics differ, the Go semantics win and the difference is listed here. Where Go has no rule (a function of the Kotlin standard library without a Go counterpart), Kotlin's documented contract holds, its exceptions included ([ADR-0059](adr/0059-kotlin-contract-where-go-has-no-rule.md)). The rules below are fixed; changing one requires an ADR (see [docs/adr/README.md](adr/README.md)).

Locked scope and decisions: [docs/spec/00-decisions.md](spec/00-decisions.md).

## Project requirements

- **Go 1.26 or newer** on `PATH` (tested: 1.26 and 1.27, [ADR-0034](adr/0034-go-version-range.md)). `gokt build` stops with `Go 1.26 or newer required (found ...)` on an older `go`, and `gokt doctor` reports it. The `go` line of a project is at least `go 1.26` (`gokt init` writes it); a module that requires `rt` needs a line at least as high as `rt`'s. Generated code and `rt` use no API newer than Go 1.26.
- JDK 25 for the compiler and for Gradle (the Gradle plugin runs on it). A JDK 25 that the machine has is used (`GOKT_JAVA_HOME`, `JAVA_HOME`, `java` on `PATH`). Without one, the native `gokt` (`install.sh`, or the release binary, [ADR-0033](adr/0033-native-gokt-launcher.md)) downloads Temurin 25 into `~/.gokt/jdk` and checks its SHA-256; `--no-download` or `GOKT_NO_DOWNLOAD=1` turns the download off. See [docs/dev-setup.md](dev-setup.md).

## Dialect rules (D1–D22)

| # | Kotlin | Go | Notes |
|---|---|---|---|
| D1 | `Int` | `int` | 64-bit on 64-bit targets. Deliberately differs from JVM; avoids conversions at every Go call. **Risk:** frontend constant folding assumes 32-bit (see §5). |
| D2 | `Long` / `Short` / `Byte` | `int64` / `int16` / `int8` | |
| D3 | `UByte` / `UShort` / `UInt` / `ULong` | `byte` / `uint16` / `uint` / `uint64` | `UShort` added in P-07; `UInt` is 64-bit like `Int` (D1) |
| D4 | `Float` / `Double` | `float32` / `float64` | |
| D5 | `Boolean` | `bool` | |
| D6 | `Char` | `rune` | |
| D7 | `String` | `string` (UTF-8) | `length` = byte length (`len`). Provide `.runeCount`, `.runes`, `.bytes`. Indexing `s[i]` returns the `Char` (code point) starting at byte `i` (ADR-0020). |
| D8 | `Any` / `Any?` | `any` | |
| D9 | `Unit` | no return value | `struct{}` only where a value is required (generics, lambdas returning Unit). |
| D10 | `Nothing` | function ends with `panic` | |
| D11 | `T?` (reference) | `*T` / interface value, `nil` | |
| D12 | `T?` (primitive) | `*T` | e.g. `Int?` → `*int`. A value class with several properties (a Go struct value) is `rt.Opt[T]` where `T?` is the whole type of a local, parameter or property, the Go results `(T, bool)` as the result of a function (P-374), the box `*T` inside another type ([below](#several-properties-a-go-struct-value-p-347-adr-0055-mk-04), P-348). |
| D13 | `List<T>` / `MutableList<T>` | `[]T` / `*[]T` (a bare `[]T` for a local nobody else can reach) | Mutability is enforced by the Kotlin type checker only. A `MutableList` is a pointer to a slice so that `add` is seen by every holder, see [Collections](#collections-s2-03) and [ADR-0004](adr/0004-mutablelist-representation.md). |
| D14 | `Map<K,V>` / `MutableMap<K,V>` | `map[K]V` | Iteration order is **not** insertion order (Go semantics). `LinkedHashMap` / `LinkedHashSet` keep it as types of their own ([ADR-0060](adr/0060-ordered-map-and-arraydeque-types.md), P-506). |
| D15 | `Set<T>` | `map[T]struct{}` | |
| D16 | class | `struct` + pointer receiver; reference = `*T` | |
| D17 | Exceptions | `panic` carrying `*rt.Throwable`; `try` = `defer`/`recover` | Go `error` returns convert at the boundary (S4, S5, S6). |
| D18 | `suspend` / coroutines | blocking functions on goroutines; cancellation via `context.Context` | No continuation-passing (CPS) transform. |
| D19 | Reflection | not supported beyond `::class.simpleName` and `is` checks | `simpleName` is a Go string constant, of type `String` (not `String?`): `C::class.simpleName`, reified `T::class.simpleName`, and `x::class.simpleName` where the static type of the variable `x` is final (a final class, a data class, an object, an enum without entry bodies, a Go struct, a primitive). An open, abstract or sealed class, an interface or `Any` is a diagnostic (P-302); `qualifiedName` does not exist |
| D20 | `==` | primitives/strings: `==`; classes: `Equals` method; data classes: generated | `===` → pointer equality |
| D21 | `hashCode` identity semantics | not guaranteed | |
| D22 | Visibility | `public` → Exported (capitalized); `internal`/`private` → unexported (`internal` and `protected` members are exported in a project of several Kotlin packages, P-328) | |

## Stage S1 · Core language

Implemented so far: primitives and operators (S1-01), `if`/`when`/blocks as expressions (S1-02), `when` strategies (S1-03), loops and ranges (S1-04), string templates (S1-05), default, named and `vararg` arguments (S1-06), local functions, lambdas and closures (S1-07, S1-08), top-level properties and `const val` (S1-09) and unused locals (S1-11). The rest of S1 (S1-10 ..) is still open, see [tickets/README.md](../tickets/README.md).

### Numbers and characters (S1-01)

| Kotlin | Go | Notes |
|---|---|---|
| `Byte` / `Short` / `Int` / `Long` | `int8` / `int16` / `int` / `int64` | `Int` is 64-bit (D1) |
| `Float` / `Double` | `float32` / `float64` | |
| `Char` | `rune` | `c.code` is `int(c)`, `'a' + 1` and `c - 'a'` are rune arithmetic, `n.toChar()` is `rune(n)` |
| `UByte` / `UShort` / `UInt` / `ULong` | `uint8` / `uint16` / `uint` / `uint64` | `UInt` is 64-bit like `Int` (D1, D3); see [Unsigned integers](#unsigned-integers-p-07) |

- **`Int` arithmetic is 64-bit and wraps at 2^63**, not 2^31: `val big = 2147483647; big + 1` is `2147483648`, and `Long.toInt()` is lossless (`int(x)`). Code that relies on 32-bit overflow behaves differently from the JVM.
- **`const val` is 64-bit too (S0-09a).** The Kotlin frontend folds `const val` initializers with 32-bit `Int`; the bridge re-evaluates them from the source expression with 64-bit semantics (`+ - * / % shl shr ushr and or xor inv`, unary minus, `toInt/toLong/toByte/toShort`, references to other consts, string templates, comparisons, `&&`/`||`/`!`): `const val K = 2147483647 + 1` is `2147483648`, `1 shl 40` is `1099511627776`, `"v=$K"` is `v=2147483648`. An expression the evaluator does not know (for example `1.5.toInt()`; `'a'.code` is not a `const` expression at all in the stdlib) and that contains an `Int`/`Short`/`Byte`-typed call is an **error** (`INT_CONST_64BIT`, S0-09b) instead of a silent 32-bit result: use a non-const `val`. Annotation arguments are still folded with 32 bits (annotations are not emitted, Q75). See `tests/golden/int64_semantics.kt`.
- **`Int` literals above 2^31-1 are `Long` (S0-09d):** `val x: Int = 3_000_000_000` stays a type error, write `3_000_000_000.toInt()` (lossless under D1); `val c = 3_000_000_000` is a `Long` (`var c int64 = 3000000000`).
- **`MIN_VALUE` / `MAX_VALUE` / `SIZE_BYTES` / `SIZE_BITS`** exist on `Byte`, `Short`, `Int`, `Long` (`Char` and `Float`/`Double` have `MIN_VALUE`/`MAX_VALUE`). Under D1 `Int.MAX_VALUE` is `9223372036854775807` and `Int.MIN_VALUE` `-9223372036854775808`, `Int.SIZE_BITS` is 64; they are `const val`s in the stdlib companions, so the generated Go has the literal, not `math.MaxInt`.
- Division and remainder truncate toward zero, identical to Kotlin (`7 / 2 == 3`, `-7 % 3 == -1`). `Double % Double` is `math.Mod`.
- Mixed-width operands keep Kotlin's promotion rules (`Byte + Byte` is `Int`, `Int + Long` is `Long`, `Int + Double` is `Double`); the narrower operand is converted explicitly, so `a.toLong() * 2` prints as `int64(a) * 2`.
- `shl`, `shr`, `and`, `or`, `xor`, `inv` are `<<`, `>>`, `&`, `|`, `^`, `^x`; `ushr` is `int(uint(x) >> n)` (`int64(uint64(x) >> n)` for `Long`), so it shifts in zeros across the full 64 bits. **Shift counts are masked like Kotlin does (Q38), to the 64 bit width of `Int` and `Long` (D1):** `1 shl 70` is `1 shl 6`, `x shl 40` keeps all bits of a 64 bit `Int` (Kotlin/JVM masks an `Int` count to 5 bits). A constant count in `0..63` is the plain `x << 3`, another constant is masked by the compiler (`x << 6`), a variable count is `x << (n & 63)`, so a negative count does not panic (`1 shl -1` is `1 shl 63`).
- `Double.toInt()` and `toLong()` saturate and map `NaN` to 0 as in Kotlin (`rt.DoubleToInt` / `rt.DoubleToLong`; `Int` is 64 bit, so both saturate at the `Long` range). A constant is folded by the compiler. `Double.toByte()` / `toShort()` (and the `Float` forms) are `toInt()` and then the low bits, as in Kotlin (`int8(rt.DoubleToInt(d))`: NaN is 0, `(1.0 / 0.0).toByte()` is -1, P-406, golden `double_to_byte_short`); `Float.toInt()` goes through `Double`, so it saturates too.
- `i++`, `i--`, `i += n`, ... print as `i++`, `i += n` when the result is unused; Boolean `and` / `or` become `&&` / `||` only when the right operand has no effect (otherwise compile error "unsupported"), `xor` is `!=`.
- `a() && b()` and `a() || b()` as statements (P-695) are `if a() { b() }` and `if !a() { b() }`: the operands in order, the second only when Kotlin evaluates it. An operand whose evaluation does nothing (a constant, a read, a comparison of those) leaves no code. Golden `logical_statements`.
- Constant conversions (`300.toByte()`, `3.9.toInt()`) are computed by the compiler with Kotlin semantics (`int8(44)`, `int(3)`).
- Constant arithmetic that leaves the 64-bit range (`Int.MAX_VALUE + 1`, `Long.MAX_VALUE * 2`) is folded by the compiler with wrap-around and printed as one literal, because Go constant expressions do not wrap (Q37); arithmetic on constants that stays in range is left to Go (`1 << 40`).
- **Division by a constant zero (Q37):** `n / 0` and `n % 0` of an integer throw `ArithmeticException` (`/ by zero`) at run time as in Kotlin (printed `n / rt.ZeroDivisor()`, Go rejects a literal zero divisor). A floating point division of a constant by zero is an `Infinity` / `NaN` (`1.0 / 0.0` is `math.Inf(1)`, a `Float` keeps `float32(...)`); `x / 0.0` of a variable is plain Go.
- **A constant expression that Go would reject or compute differently (P-479).** Go evaluates constant expressions at compile time and refuses one that overflows or does not fit its type (`cannot use 200 (untyped int constant) as int8 value`). The compiler evaluates such an expression itself with Kotlin's rules (64-bit `Int`) and writes the value: with `const val MAX = 9223372036854775807L`, `MAX + 1L` is `-9223372036854775808`, `200.toByte()` of a constant is `int8(-56)`, `1.0 / 0.0` is `math.Inf(1)` and a `const val` that is `-0.0`, infinite or NaN is a package `var`. A shift uses the low 6 bits of its count as on the JVM, in a `const val` too (`1L shl 64` is `1`). For a Go named number type (`time.Duration`), which has Go's arithmetic, a constant operation that overflows is computed at run time (`rt.Variable(x)` keeps it from being a Go constant). A constant index or slice bound that Go refuses at compile time (`s.substring(3, 1)`, `a.copyOfRange(2, 1)`, `xs.removeAt(-1)`) is bound to a local and fails at run time.
- **A division fails before what follows it (P-482).** Go evaluates an integer `/` or `%` after the calls of the same statement, so a division whose divisor is not a non-zero constant is taken into a local when something behind it in the statement runs code: `f(5 / p, e())` with `p == 0` throws before `e()` runs, as in Kotlin.
- **Floating point constants are IEEE (Q37):** Go evaluates a constant expression exactly (`0.1 + 0.2` is `0.3`), Kotlin in doubles (`0.30000000000000004`). Arithmetic on two literals where the two differ, or that overflows (`1e308 * 10`, a Go compile error), is folded by the compiler (`0.30000000000000004`, `math.Inf(1)`). A longer constant expression (`0.1 + 0.2 + 0.3`) is only folded step by step while its operands are literals; deeper nesting is left to Go.
- **An extension on `Number` boxes its receiver (P-542):** `fun Number.half() = ...` takes Go's `any`, and a type switch finds the number at run time. Where the call knows the type and the function is one small
  expression that only converts the receiver, the expression stands at the call: with `val Number.m get() = Meters(toDouble())`, `30.m` is `NewMeters(30.0)`. It holds for a public, non-inline top-level function
  or getter of the program without other parameters, of at most eight calls and constants, all of them public. Anything else keeps the box: write an extension per type, or `inline`, where it matters.
- **Constant `Float` expressions are `Float` (P-495).** Where one goes into an `Any`, `Any?` or `Number` (also `equals`) it is converted (`float32(1.0 / 3)`), Go's untyped constant would be a `float64`; a comparison of two constants converts the arithmetic too (`16777216f + 1f == 16777216f` is `true`). Goldens `constant_float_any`.
- **Differences from Kotlin:** `Float`/`Double` and `Char` are converted to a string first, see [String templates](#string-templates-s1-05).

- **`Double.NaN`, `Float.NaN` and the infinities (P-415, Q610).** `Double.NaN` is Go's `math.NaN()`, `POSITIVE_INFINITY` / `NEGATIVE_INFINITY` are `math.Inf(1)` / `math.Inf(-1)` (`float32(...)` for `Float`). They are properties, not constants: a Go constant cannot be NaN. `Double.MIN_VALUE` is the smallest positive value, `4.9E-324`, and prints as in Kotlin (golden `stdlib_gaps_q610`).

### Unsigned integers (P-07)

`UByte`, `UShort`, `UInt` and `ULong` are the Go `uint8`, `uint16`, `uint` and `uint64` (D3). Their members are Go operators like those of the signed types (`codegen/Operators.kt`); the tests are `tests/golden/unsigned_basics`, `unsigned_more` and `go_unsigned`.

```kotlin
val big = 1uL shl 63                    // big := uint64(1) << 63
println(big / 3uL)                      // 3074457345618258602, an unsigned division
println(ULong.MAX_VALUE + 1uL)          // 0: wraps like Kotlin
val b: UByte = 200u
println((b + b).toUByte())              // 144: UByte + UByte is a UInt, toUByte() wraps
for (i in 6u downTo 0u step 3) { }      // 6 3 0, the loop stops at 0 instead of wrapping around
```

- **`UInt` is 64-bit, like `Int` (D1).** It is Go's `uint`, so `UInt` arithmetic wraps at 2^64, not at 2^32: `UInt.MAX_VALUE` is `18446744073709551615` (a `val` that is not a `const`), `0u - 1u` is `UInt.MAX_VALUE`, `x.inv()` has 64 bits, `UInt.SIZE_BITS` is 64, and `Int.toUInt()` / `Long.toUInt()` keep all 64 bits (like `Long.toInt()` under D1). Code that relies on 32-bit wrap-around behaves differently from the JVM, exactly as it does for `Int`. This is the decided width (owner decision, 2026-12-08): `UInt` stays Go's 64-bit `uint`. `UByte`, `UShort` and `ULong` have their Kotlin width (8, 16, 64 bits).
- **Literals** `1u`, `1uL`, `0xFFu` and `255u` for a `UByte` / `UShort` work as in Kotlin (a `u` literal beyond `UInt` range in Kotlin, 2^32-1, is a `ULong`); an unsigned `val` without a declared type keeps its Go type (`var a uint = 7`).
- **Operators.** `+ - * / %`, `inc` / `dec`, `and` / `or` / `xor` / `inv`, `compareTo` and the comparison operators are the Go operators on the unsigned value (`/` and `%` are unsigned, `compareTo` is `cmp.Compare`, so `-1` / `0` / `1`). `shl` and `shr` exist on `UInt` and `ULong` (the shift count is masked to 64 bits like `Int`, `shr` is logical); there is no `ushr` and no unary minus, as in Kotlin. Operands of different unsigned widths promote like the signed ones (`UByte + UByte` and `UInt + UShort` are `UInt`, anything with a `ULong` is `ULong`); signed and unsigned operands never mix (a frontend error, as in Kotlin).
- **Conversions** `toByte` .. `toLong`, `toUByte` .. `toULong`, `toFloat`, `toDouble` exist on all of them (a plain Go conversion, a narrowing one wraps; from a `Double` / `Float` through the saturating `toInt()`). `Double.toUInt()` / `toULong()` saturate and map `NaN` and negative values to 0 (`rt.DoubleToULong`); constant conversions are computed by the compiler (`300.toUByte()` is `uint8(44)`).
- **Printing.** `toString()`, string templates and `println` print the unsigned number (`strconv.FormatUint`). `UInt.MAX_VALUE`, `ULong.MAX_VALUE`, `UByte.MIN_VALUE` .. exist (`SIZE_BITS`, `SIZE_BYTES` too).
- **Constants.** Arithmetic on unsigned constants that leaves the range (`ULong.MAX_VALUE + 1uL`, `0uL - 1uL`) is folded with wrap-around, like the signed case (Q37).
- **Ranges.** `a..b`, `a until b`, `a downTo b` and `step n` over `UInt` and `ULong` are counting loops, and `x in a..b` is two comparisons (the same restrictions as for `Int`). The collection functions work on them as on an `Int` range (`(1u..3u).map { it * 2u }`, P-497); an unsigned range has no `first` / `last` / `isEmpty()` properties, no text and no `==` (P-440). A `downTo` loop that could pass 0 is guarded (`for i, more := 2, true; more; i, more = i-1, i > 0`); `downTo` with a `step` and a bound that is not a constant, and `reversed()` of an unsigned `until` that can end at 0, are a diagnostic. `UByte` and `UShort` have no ranges.
- **Not provided:** the unsigned arrays (`UIntArray`, `UByteArray`, ... are experimental in Kotlin), `UInt.floorDiv` / `mod`, `toString(radix)`, `String.toUInt()` / `toULong()` and the `sum()` of an unsigned collection (Q213).
- **Go libraries.** A Go `uint`, `uint32` is `UInt`, `uint8` / `byte` is `UByte`, `uint16` is `UShort`, `uint64` / `uintptr` is `ULong`, see [Go binding stubs](#go-binding-stubs-s5-04); a `[]byte` is a `ByteArray` (P-166).

### `if`, `when` and blocks as expressions (S1-02)

Go has no expression `if`, so a value-producing `if`/`when`/block is lowered to statements. Where the value goes decides the shape (P-242): the value of a `return` (also an expression body) is returned in every branch, a local `val` / `var` is declared first and assigned in every branch, and an assignment `x = if ...` assigns `x` in every branch:

```kotlin
fun sign(x: Int) = if (x < 0) "neg" else if (x == 0) "zero" else "pos"
val g = when { score >= 90 -> 'A'; else -> 'C' }
```
```go
func Sign(x int) string {
	if x < 0 {
		return "neg"
	}
	if x == 0 {
		return "zero"
	}
	return "pos"
}

var g rune
if score >= 90 {
	g = 'A'
} else {
	g = 'C'
}
```

A `when` on constants is a `switch` with a `return` in each case; an exhaustive `when` over a sealed type that ends a function is a type switch that returns in each case (its `default` panics with `rt.Unreachable()`). Anywhere else (an argument of a call, an operand of an operator) the value goes through a temporary `_t<n>` (numbered per function, top to bottom): `var _t1 string; if x > 0 { _t1 = "pos" } else { _t1 = "neg" }; f(_t1)`.

- Evaluation order is Kotlin's: operands to the left of a hoisted `if` that could change are evaluated into temporaries first (`g(a(), if (c) b() else d())` calls `a` first); `else if` chains share one temporary; a condition that needs statements of its own is evaluated only when the earlier ones failed. A branch assigns or returns as the last thing it does, so a condition or a branch that reads the assigned variable sees its old value, as in Kotlin; a `try` whose `finally` or `catch` could read the variable keeps a temporary.
- No `else` after a branch that jumps (P-243): once every branch so far ends in `return`, `throw`, `break` or `continue`, the rest of the chain follows it as statements (`if x < 0 { return "neg" }; return "pos"`), and an `if` whose other branches all jump gives its value directly: `val w = s ?: return "empty"` is `if s == nil { return "empty" }; w := *s`. For a call whose `null` is Go's `nil` of the same type the result has its name at once (P-473): `val n = find(id) ?: return` is `n := Find(id); if n == nil { return }`; the temporary stays for a box (`Int?`) and when the right side reads another `n`. A branch that declares a local whose name another local of the function has keeps its `else` block (Go would see the two in one scope).
- A branch whose value has another Go type than the Kotlin type of the `if` / `when` (P-414, Q808: after `r = l` of a `List<Int>?` the frontend types `if (r == null) l else 3` as `Int?`, `l` being null there) is stored where a common Go type holds it: a `val w: Any? = ...` takes the branches' values directly, a temporary is an `any` (`var _t1 any`) read back as the `when`'s type, and a branch that goes into a variable or a `return` of the `when`'s own type is the checked cast that the JVM makes too (`rt.AsPtrOrNilCast[int](_t2, "kotlin.Int")`, which cannot fail; golden `when_temp_mixed_go_types`).
- **What a call may change (P-543).** An operand is held in a temporary only where something between could change its value, or where its own effect or failure would move. For a function of the
  program the compiler looks into the body: `dot(a, b)` of `fun dot(a: V, b: V) = a.x * b.x + a.y * b.y`, a getter that computes from `val`s and a constructor that only stores its parameters
  do nothing else, so nothing beside them needs holding (`acc.scaled(dt) + vel.dot(n)` stays one Go expression). Everything that the compiler cannot look into counts as code that may change
  anything: an `open`, `abstract` or interface member, a lambda, a recursion, a loop, a `try`, a write, a function of a Go package (but for a few of the standard library that only compute, `math.Sqrt`,
  `strings.ToUpper`), a function of a library compiled against its header. Goldens `no_temporary_pure_calls`, `temporary_kept_order`, `temporary_go_fields`.
- The value of `val b = s.builder ?: return` or of `when (val s = b.shape) { is Circle -> .. }` that is a plain field is tested in place where nothing can change it: `if b.Name == nil { .. } else { f(*b.Name) }`,
  `switch s := b.Shape.(type)` (P-543).
- `return` / `throw` branches assign nothing; an `if`/`when` used as a statement allocates no temporary; `while (cond)` with a condition that needs statements becomes `for { ...; if !cond { break }; body }`.
- `try` as an expression (S4-02) is not supported yet; `?:` and `?.` work since S3-09 (see [Nullability](#nullability-s3-09)).

### `when` (S1-03)

A `when` becomes the Go shape that reads best; branches are tried **in order, first match wins** (as in Kotlin), and no branch ever falls through.

| Kotlin | Go |
|---|---|
| `when (x) { 1, 2 -> a; 3 -> b; else -> c }` (every branch `x == constant`, `x` an integer type, `Char`, `String` or `Boolean`) | `switch x { case 1, 2: ...; case 3: ...; default: ... }`; a subject that is a call is the tag itself, `switch f(n) { ... }` (Q46) |
| `when { x < 0 -> a; x == 0 -> b; else -> c }` (no subject, also when every condition is `==`) | `if ... else if ... else` |
| `when (x) { 0 -> a; in 1..9 -> b; else -> c }` and any other mix, `Float`/`Double` subjects (NaN) | `if ... else if ... else` |
| `when (x) { is A -> ..; is B -> .. }` | `switch x.(type)` (skeleton only: classes and smart casts arrive with S3-08) |

- A subject that is a variable or parameter is used directly. Any other subject (`when (f())`) is evaluated exactly once into `_t<n>` first.
- Repeating a constant (`1 -> ..; 1, 2 -> ..`) is legal Kotlin; the compiler keeps the first occurrence and drops the later ones, because Go rejects duplicate cases.
- A discarded expression whose value has no effect and cannot panic (`x.size`, `h.name` as a statement) is dropped; one that can (`Holder().name.length`, `xs[0]`) is `_ = expr`, since `go vet` rejects an expression statement that is not a call (Q195).
- `break` / `continue` inside a `when` that became a `switch` still refer to the enclosing loop; the loop then gets a Go label (`break loop`), see labels below.
- `x in a..b` / `x !in a until b` are comparisons (`x >= a && x <= b`, `x < a || x >= b`), no range object is created. The range is one written there, a local `val` of one, or `xs.indices` (`i >= 0 && i < len(xs)`, P-497); `x in 9 downTo 1` and `x in 1..9 step 2` walk the elements as Kotlin does; a range that is a parameter, a property or a `var` is a diagnostic. `x in collection` / `x !in collection` is `slices.Contains(xs, x)` for a list of `Int` / `String` / enum elements, `rt.ListContains(xs, x)` (the equality of `==`, P-176) for a list of data classes, interfaces and other elements, and a set / map lookup for a set (see Collections).
- An exhaustive `when` without `else` over an enum, a sealed type or a `Boolean` (`true ->` and `false ->`) whose branches name every entry / subtype / value has no `default`
  (the frontend's synthetic `else` is dropped; a `when` that is a value makes its last case the `default`, so Go sees a terminating `switch`). A `when` that Kotlin sees as
  exhaustive only because an earlier `return` / `continue` ruled an entry, a subtype or `null` out (`if (s == Screen.C) return` before `when (s) { Screen.A -> ..; Screen.B -> .. }`)
  keeps that `else`: it is `default: panic(rt.NewNoWhenBranchMatchedException(nil, nil))` (an `else { panic(..) }` at the end of an `if` chain), Kotlin's `NoWhenBranchMatchedException`
  without a message, which a `catch` sees as that class (P-261, GK-104, golden `when_exhaustive_smartcast`). It is reached only by a value that an unchecked cast let in. Kotlin 2.4 does
  not count a `Boolean` value ruled out by an earlier `return` (`if (b) return; when (b) { false -> .. }` is a Kotlin error).

### Loops and ranges (S1-04)

| Kotlin | Go |
|---|---|
| `for (i in a..b)` | `for i := a; i <= b; i++` |
| `for (i in a until b)` / `a..<b` | `for i := a; i < b; i++` |
| `for (i in b downTo a)` | `for i := b; i >= a; i--` |
| `for (i in a..b step 2)` / `b downTo a step 2` | `i += 2` / `i -= 2` |
| `(a..b).reversed()`, `(a until b).reversed()` | `for i := b; i >= a; i--`, `for i := b - 1; i >= a; i--`; the second one inside `if b > a { }` when `b` may be the least value of its type (P-649); `a` is evaluated before `b` |
| `while (c) { }` | `for c { }` |
| `do { } while (c)` | `for { ...; if !c { break } }` (the condition sees the body's variables) |
| `outer@ for ...`, `break@outer`, `continue@outer` | label `outer:`, `break outer`, `continue outer` |

- `Int`, `Long` and `Char` ranges are supported. A range bound is evaluated **once**, in Kotlin's order (first element, then bound): a call or a read of a `var` goes through a temporary `_t<n>` first; constants, parameters, `val`s and arithmetic on them stay in the loop header.
- Empty ranges (`5..1`, `3 until 3`) simply do not run. `step` must be a positive constant (a non-constant step is reported at compile time; the run-time check that Kotlin makes for a step of 0 or less, which throws `IllegalArgumentException`, is not built), and `reversed()` of a stepped progression is not supported.
- **Overflow (Q44):** `Int` is 64 bit (D1), so `a..Int.MAX_VALUE` is far from the limit. A `Long` (or `Short`, `Byte`) range whose end is a constant within one `step` of the limit of its type (`Long.MAX_VALUE - 2..Long.MAX_VALUE`, `0L..Long.MAX_VALUE step 4`, `downTo Long.MIN_VALUE`) is printed in a guarded form that tests the *next* element before stepping and so terminates: `for i, _t1 := a, a <= b; _t1; i, _t1 = i+1, i < b {` (`continue` still steps). Every other loop stays `for i := a; i <= b; i++`; a loop whose end is a *variable* that happens to hold the limit of a 64 bit type is not guarded.
- **Range values (P-440).** A range is never a Go object, but a range **written at the call** or kept in a **local `val`** has `first`, `last`, `step`, `isEmpty()` and `count()` (a `val` also `for (i in r)`), its text, `==`, `x in r` and the collection functions (P-497, below), computed from its bounds as plain arithmetic: `val r = 0 until n` is gone from the Go, `r.last` is `n - 1`, `r.isEmpty()` is `0 >= n`, `(1..9 step 3).last` is the constant `7`, `s.indices.last` is `len(s) - 1`. The `val` must be initialised with `a..b`, `a until b` / `a..<b`, `a downTo b`, `... step <constant>`, `reversed()` or `xs.indices` / `s.indices` of `Int`, `Long` or `Char`, and every read of it must be one of those (also inside a lambda or local function); `val t = r`, `r step 2` and `r.reversed()` are such a `val` again. Its bounds are evaluated **once, where the `val` is**, in Kotlin's order: a constant, a `val` or parameter, `+ - *` of those, or `len(s)` / the size of an array stay an expression that each read repeats; anything else (a call, a `var`, a list's `size`) goes to a temporary `_t<n>` first, so `val r = 0..limit; limit = 10; r.last` is still the old `limit`, and `for (i in r)` loops over the same temporaries. A bound that no read needs is still evaluated (`val r = 0 until f(); r.first` calls `f()`). Values are Kotlin's: `last` with a step is the last element reached (`(1..10 step 3).last` is 10, `(10 downTo 1 step 4).last` is 2; bounds that are not constants: `rt.ProgressionLast(first, last, step)`), `step` is negative for `downTo`, an empty range keeps its bounds (`(5..1).last` is 1), `a until Int.MIN_VALUE` is Kotlin's empty range `1..0`, and `count()` is a constant or `rt.RangeLen(first, last, step)`. An `until` whose bound may be the least value of its type (a parameter, a result; not a constant, a `size`, a `length` or a `val` of one) is `1..0` for that value too (P-649): `r.first` is `rt.UntilFirst(a, n)`, `r.last` is `rt.UntilLast(n)`, `r.count()` is `rt.UntilLen(a, n, 1)`; a loop over it stays `for i := a; i < n; i++`. Goldens `range_first_last`, `range_value_scopes`, `range_until_least_value`.
- **A range that may be null (P-673).** `xs?.indices` of a list, array or string that may be null has no Go value either; it compiles where it is written at its use, and the null test in the Go is that of `xs`: a safe call on it (`xs?.indices?.forEach { }`, `xs?.indices?.last ?: -1`, `xs?.indices?.reversed()?.map { }`), a jump after `?:` (`for (i in xs?.indices ?: return)`, `val r = xs?.indices ?: continue`, `i in (xs?.indices ?: throw e)`), and its text (`println(xs?.indices)`, `"${xs?.indices}"`, `"" + xs?.indices`, `xs?.indices.toString()`: `null` without a receiver). The loop is `if xs == nil { return }` and the counting loop of `xs.indices`. The same holds for the range of a match or group (`m?.range?.first`, `for (i in m?.range ?: return)`; golden `nullable_range_regex`), but `val r = m?.range ?: return` is a diagnostic: name the match first. Anything else is a diagnostic (`unsupported: type kotlin.ranges.IntRange?`): a local `val r = xs?.indices`, `xs?.indices == null`, `xs?.indices ?: 0..3`, a parameter or result `IntRange?`, a list of them. Write `if (xs != null)` around the use, or `?: return`. Goldens `nullable_range`, `nullable_range_unsupported`.
- **Differences:** any other range used as a value is a diagnostic at `.kt:line:col`: `first` / `last` / `step` / `isEmpty()` / `count()` of a parameter, a property, a `var` or a function result (`unsupported: \`last\` of the parameter \`r\`: a range is no Go value (supported: ...)`), and a local range `val` that is also passed to a function that is not `inline`, returned, or stored (`listOf(r)`); such a `val` is not rewritten at all and its unsupported read is the one reported (goldens `range_value_unsupported`, `range_parameter_collection_unsupported`). Unsigned ranges have no range values. The one function that takes a range as an argument is `Array.slice(1..2)` (P-146, Q493): the backend reads the bounds of the range literal at the call. Limit: `count()` of more than `Int.MAX_VALUE` elements is not detected (Kotlin throws).
- **Collection functions on a range (P-123, Q435, P-497).** Every function that an `Iterable` has (`map`, `filter`, `fold`, `reduce`, `zip`, `chunked`, `toList`, `toSet`, `sortedBy`, ... see [One set of collection functions](#one-set-of-collection-functions-p-497)) works on `a..b`, `a until b`, `a downTo b`, `... step n`, `xs.indices` and `IntRange(a, b)` of `Int`, `Long`, `Char`, `UInt` and `ULong`, written at the call or kept in a local `val`. Each is inlined into a counting loop; no list of the numbers and no range object exists. A new list starts with room for the elements: a constant, or `rt.RangeCap(first, last, step)`, which is the number of elements and at most 65536 (`(1..Int.MAX_VALUE).take(3)` reserves nothing it does not use). `first()` / `last()` of an empty range throw with Kotlin's text (`Progression 5..1 is empty.`). `List(n) { i -> }` and `MutableList(n) { i -> }` are inline functions that build the list with room for `n` elements (goldens `list_factory_and_range_map`, `range_collection_functions`).
- **Text and equality of a range (P-497).** `println(1..5)`, `"$r"`, `"r = " + r` and `r.toString()` are the bounds in a string: `1..5`, `1..7 step 3` (with the last element reached), `5 downTo 1 step 1`. `a == b` of two ranges compares both bounds (and the step), two empty ranges are equal; an `IntRange` is not equal to an `IntProgression` with the same elements, as in Kotlin (golden `range_text_and_equality`).
- Go labels are only written for loops that a `break` / `continue` really has to name (an unused label is a Go error); Kotlin labels that repeat in one function are numbered (`a`, `a2`).
- `continue` inside `do { } while (c)` must still reach the test (Q42). When `c` reads no variable of the body and needs no statements the loop is `for _t1 := true; _t1; _t1 = c { ... continue ... }`; otherwise the body ends with a label before the test, `continue` is `goto cont`, and the statements from the first `continue` on are a Go block when they declare something (Go rejects a `goto` over a declaration). Without a `continue` the loop stays `for { ...; if !c { break } }`. `repeat(n) { }` arrives with the inliner (S2-01); `for (x in list)`, `withIndex()` and map iteration are in [Collections](#collections-s2-03).

### Local functions, lambdas, closures (S1-07, S1-08)

| Kotlin | Go |
|---|---|
| `fun sq(x: Int) = x * x` (local) | `sq := func(x int) int { return x * x }` |
| local `fun` that calls itself | `var fact func(k int) int` then `fact = func(k int) int { ... }` |
| `val f: (Int) -> Int = { it + 1 }` | `f := func(it int) int { return it + 1 }` (the Kotlin parameter name `it` is kept) |
| `() -> Unit` lambda | `func() { ... }`, no result, no `return struct{}{}`; where the declaration expects a function that returns a type parameter (`fun <T> run2(f: () -> T): T`, `run2 { println() }`), `func() struct{} { ...; return struct{}{} }` (P-662, see [`Unit` as a type argument](#generics-s3-13-adr-0003)) |
| `(A, B) -> R` as a parameter, result or value type | `func(A, B) R` |
| `(next: Renderer) -> Renderer`, `typealias D = (next: Int) -> Int` (named parameters) | `func(Renderer) Renderer`: the names only document the type (`kotlin.ParameterName`); a lambda for it, also as a map value `m[k] = { next -> ... }`, keeps its own parameter names (P-334, MK-13) |
| `f(x)`, `f.invoke(x)` | `f(x)` |
| `f(n)` of `f: (Long?) -> String` with `n: Long`, also `f.invoke(n)`, `f?.invoke(n)`, a property `h.cb(n)`, a parameter `block(n)`, `n.ext()` of an extension function type (P-233) | each argument is converted to the parameter type of the function type as the argument of any other call is: `f(rt.Ptr(n))`; a box given to `(Any?) -> R` is its value or nil (`rt.AnyOrNil(b)`), a nil `Circle?` given to `(Shape?) -> R` is the nil interface (`rt.IfaceOrNil[Shape](c)`), a `List<Int>` given to `(List<Any>) -> R` is `rt.WidenList[any](xs)`, a ByteArray given to `(Any) -> R` its `[]byte` view, a `() -> Circle` given to `(() -> Shape) -> R` an adapter closure. Not yet for a `suspend` function type |
| `{ _, b -> b }` | `func(_ int, b int) int` |
| `::top`, `::local` | the function value `top`, `local`; a reference that needs adapting (`::f` where `(Int) -> Unit` is expected) is a func literal that calls `f` |
| `::id` of a generic function (P-462) | `Id` where Go infers its type arguments (an argument, a result, an assignment, an element of a list literal), else instantiated: `val f: (Int) -> Int = ::id` is `f := Id[int]`, `fs.contains(::id)` is `rt.ListContains(fs, Id[int])`. A `T?`, a `Pair` or a nullable value class in its signature makes an adapter (`func(p0 *int) int { return Tk[int](rt.OptBox(p0)) }`). A result `T` that is `Unit` here makes an adapter too (P-662) |
| `this::f`, `::f` in a class, `obj::f`, `Type::f` (P-116) | the Go method value `obj.F` (the receiver is evaluated once, when the reference is made; inside an open class `self.F`, so an override runs) / the method expression `(*Type).F`, `Iface.F`. A value class is the same (P-644): `V::dot` is `V.Dot`, `v::dot` is `v.Dot`, a copy of the value as in Kotlin. A bound reference that needs an adapter (`val f: () -> String = v::show` with a default left out) is a func literal over the receiver. A member of a companion object is the Go function of the package: `V::of` is `VOf` (P-661). A reference to a member of an object or companion whose initialiser runs code initialises it where the reference is (`Registry()` on a line in front), as on the JVM. Goldens `go_member_references`, `value_class_member_references` |
| `v::scaled` of an extension, `::V`, `v::tag` with type parameters, `::println`, `String::uppercase`, `xs::add`, `::toUpper` of a Go package, `::limit` (P-661) | any other reference is the lambda that it stands for: `{ k -> v.scaled(k) }`, `{ x, y -> V(x, y) }`, `{ println(it) }`, `{ limit }`. The bound receiver is evaluated once, where the reference is; a property is read at each call; the parameters have the types that the place asks for (`listOf(1).forEach(::println)` prints an `Int`). In an inlined call nothing of the lambda is left: `xs.map(String::uppercase)` appends `strings.ToUpper(p0)`, `xs.map(::User)` of a class with defaults `NewUser(p0, 3)`. So is a `@Throws` function of another package or of Go (it throws the error of the Go function) and a member that is a Go method with several results. Reported: a reference to a suspend function (P-27), a generic function whose `T` is a `Unit` result, and a **comparison** with such a reference, which is a new Go func value at each use (P-461). Goldens `callable_reference_lambda`, `callable_reference_lambda_places`, `callable_reference_lambda_members`, `callable_reference_packages`, `callable_reference_defaults`, `go_function_reference`, `go_multi_override_reference`, `callable_reference_unsupported` |
| `::sqrt`, `Double::pow`, `Char::isLetter` (P-644) | a function of the standard library that is one Go function of the same type is that function: `math.Sqrt`, `math.Pow`, `unicode.IsLetter`. Any other one (`::println`, `String::uppercase`, `sqrt` of `Float`, which is `float32(math.Sqrt(float64(x)))`) is a lambda (P-661, the row above). Golden `stdlib_function_reference` |
| `String::length`, `Person::name`, `List<Int>::size` (P-422, Q1047) | an unbound reference to a property with a getter, used as a function value, is the lambda `{ it.length }` (`KProperty1<T, V>` is `(T) -> V`, as in Kotlin); a bound one, `p::name`, is `func() string { return p.Name }` and reads the property at each call; its receiver is evaluated once, where the reference is (P-644, golden `bound_property_reference`). Also held in a `val` without a type. `get()` / `set()` / `name` of a reference are not supported |
| `val s: () -> Shape = makeCircle()` with `makeCircle: () -> Circle` (a widened function type) | an adapter closure at the boundary: `func() Shape { return f() }` (a parameter is converted the other way); Go `func` types are invariant (Q47, ADR-0021). The function is evaluated once, at the conversion: a `var`, a property or an element that gets another function later does not change the converted one (P-508); where Go reads a value that nothing can change (a `val`, a parameter that is not captured, a named function) the closure names it |
| `(() -> Unit)?`, `f?.invoke()`, `f == null`, `f ?: g`, `f!!()` | a nilable `func()`; `nil` is null. `f == null` of a function that is not nullable (`val a = ::top`) is the constant `false` (P-667) |
| `return@label v`, `return@label`, `return` in an anonymous `fun` | `return v`, `return` of the func literal the label belongs to |

- Reflection on functions (`KFunction.name`, `::f.parameters`) is not a goal: a function value is a plain Go `func` without a name; the frontend reports it with its position (ADR-0021).
- **Closures capture by reference**, exactly like Kotlin: `var c = 0; val inc = { c++ }; inc(); inc()` leaves `c == 2`, two lambdas see the same variable, nothing is boxed (no `Ref` objects).
- A `for (i in 1..n)` loop variable is new in every iteration in Kotlin and in Go 1.22+, so lambdas created in a loop capture that iteration's `i`.
- **Evaluation order:** Kotlin reads `c` in `g(c, bump())` before the call; Go would read it after. When a `var` is assigned by some lambda, local function or object expression (`object : P { override fun next(): Int { n++; return n } }`, golden `object_writes_captured_var`), its read is copied to a temporary (`_t1 := c`) before a later argument that calls something. The elements of a `vararg` call and of a collection literal follow the same rule (P-274): `listOf(c, bump())` is `_t1 := c` then `[]int{_t1, Bump()}`, and the key and the value of a `mapOf` entry `a to b` count as two elements. So does a read of a `var` field (a `var` property of a final class, `listOf(box.v, box.inc())`; a field of a Go struct, `cmd.Dir`), of a `var` top-level property or of an array element before a later argument or element that calls something. A property of an open class or an interface is read through a method (`d.W()`), which Go already calls in order, so it needs no temporary; an element that only reads (`listOf(c, box.v, xs[1])`) needs none either. The element of a `List` / `MutableList` (`ml[0]`, Go's slice index) and the entry of a map that Go reads as an index (`m[k]` of a nullable class, an interface or a nullable box) count as such reads too (P-275): `listOf(ml[0], setMl())` is `_t1 := ml[0]` then `[]int{_t1, setMl()}`, also in plain arguments, `a to b` entries and string templates. "Calls something" means anything that runs code of the program that may change what was read (P-543: not a function that only computes, see [What a call may change](#if-when-and-blocks-as-expressions-s1-02)): a function or method call, a constructor (`counter + Bump(2).n` reads `counter` first when `Bump`'s `init` changes it), the first use of an `object` or of a companion that initialises lazily, `a == b` of values that are no `String` or primitive (their `equals`), and a value that is no `String` or primitive in a template or after `String.plus` (its `toString`). What runs no code is not a call: an operator, a field, an index, `len(xs)` (`xs.size`), a collection literal. A read that is itself an argument of a Go call that comes first needs no temporary, because Go evaluates a call's arguments before the call and the calls in source order: `listOf(id(ml[0]), setMl())` stays `[]int{Id(ml[0]), setMl()}`, as does `srv.handler!!.serveHTTP(...)` (`rt.NotNil(srv.Handler)` is that call).
- **Texts in order (P-692):** in a template and in `"" + a + b` each part is text before the next part runs, as on the JVM: `"$xs ${xs.add(2)}"` is `[1] true`, in Go `_t1 := rt.ToString(xs)`, then `xs = append(xs, 2)`, then `_t1 + " true"`. The temporary is there only where a later part needs a statement in front of the expression and that statement may change what the text is made of: a write of a list, map, array, `StringBuilder` or property, or a call of a function that is not known not to write (an interface, a lambda, a Go function), unless the list is a local that nothing else holds. `"$xs ${ys.map { it + 1 }}"`, `"$xs ${if (long) 1 else 2}"` and `"$p ${xs.add(1)}"` of a `data class P(val x: Int)` need none. `format` makes its texts after all arguments ran, as in Kotlin. A `toString` that itself writes something is kept in order when the compiler sees the class; behind an interface, `Any` or a type parameter it is taken to be a pure function (P-693). Goldens `template_text_order`, `template_text_order_shared`.
- **A copied read brings the operands before it along (P-476).** `f(e(a), a.x, g(a))` reads `a.x` between the two calls, as Kotlin does: `_t1 := E(a)`, `_t2 := a.X`, `F(_t1, _t2, G(a))`. The same holds for named arguments, constructors, the receiver of a method, a `vararg`, collection literals, templates, operators, assignments and `return`. With omitted default arguments the passed arguments run first, then the defaults, wherever the parameters stand: `settings.copy(layout = p.id())` calls `p.id()` before it reads the other fields. An operand that comes after the last call is read in place (`F(E(a), a.X)`), and so is one that no call can change (`val`, constant).
- **A pointer to a local makes it changeable by any call (P-476).** After `ptr(n)` or a pointer-receiver method of a Go value (`level.unmarshalText(b)`) somewhere in the function, `n` is treated like a `var` that a lambda assigns, a `val` or a parameter too: `f(n, sscan("42", ptr(n)))` passes the old `n` (`_t1 := n`), and an inline function's parameter is the value at the call (`late(n) { sscan("42", ptr(n)) }`). A parameter whose own address the inline function takes stays the caller's variable (P-309). The receiver of a pointer-receiver method is an address and is never copied: `c.level.unmarshalText(if (loud) a else b)` changes `c.level`.
- **`xs.add(g())` where a lambda or local function changes `xs` (P-476):** `g()` is a statement of its own (`_t1 := g()`, `xs = append(xs, _t1)`), because Go does not define whether `xs` is read before the call.
- **Arguments before one that needs statements (P-232, P-450).** In `Message(p.topic, p.qos, p.extra?.let { stamp() + it })` the last argument becomes statements before the call. Kotlin evaluates the first two before it, so an argument that could change or fail goes into a temporary first. One that cannot is read in place, `NewMessage(p.Topic, p.Qos, _t2)`: a constant, a parameter, a local `val`, a top-level `val`, and a `val` property that is a plain field of a class of the program, read through one of these. A `var` (the property or the receiver), a property with a getter, of an interface or an open class, a delegated one, a field of a Go struct and `p!!.qos` keep the temporary.
- A local function that is never used is followed by `_ = name` (Go refuses unused locals, S1-11). Temporaries `_t<n>` restart at 1 in every func literal.
- Not supported yet (reported with a position): generic lambdas and local functions (a Go function literal cannot have type parameters; declare a top-level function, [Generics](#generics-s3-13-adr-0003)), lambdas with receiver (S3-15), bound and member references (S3), and `return` out of an enclosing function from a lambda passed to an `inline` function (S2-01).

### String templates (S1-05)

`"x=$x"` is Go string concatenation, with each non-`String` part converted by its Kotlin type; adjacent literals (also constants such as `'c'`, `1.5` or `7` inside a template) are merged at compile time and `strconv` / `rt` are imported only when used.

A string constant that has a `"`, or three non-empty lines, and nothing but printable ASCII and line breaks (no backquote, tab, `\r` or non-ASCII character) is a Go raw string (P-291): `"{\"id\": $id}"` is `` `{"id": ` + strconv.Itoa(id) + `}` ``, a `"""` text block of JSON or SQL keeps its lines. Every other constant is an interpreted string with escapes (`"done\n"`, `"caf\u00e9"`), so the Go file stays ASCII.

| Kotlin type | Go |
|---|---|
| `String` | the value itself (`"${a}${b}"` is `a + b`) |
| `Int` / `Short` / `Byte` | `strconv.Itoa(x)` (`int(x)` for the narrow types) |
| `Long` | `strconv.FormatInt(x, 10)` |
| `Boolean` | `strconv.FormatBool(x)` |
| `Char` | `string(c)` (the character, not its code) |
| `Double` / `Float` | `rt.FormatDouble(x)` / `rt.FormatFloat(x)` |
| `Any` | `rt.ToString(x)` (its `toString()`) |

- **Floating point prints like Kotlin, not like Go:** `1.0` is `1.0` (Go's `fmt` prints `1`), `1e10` is `1.0E10`, `0.00001` is `1.0E-5`, plain notation from `0.001` up to (excluding) `10^7`, always one digit after the point, `NaN`, `Infinity`, `-Infinity`. The helper lives in the `rt` module (`rt.FormatDouble`, shortest digits as the JVM prints them). `println(x)` of a `Double`, `Float` or `Char` passes the same string (`println(5.0)` prints `5.0`, `println('c')` prints `c`). Generated code that formats a floating point value therefore imports `github.com/CaspianVahagn/gokotlin/rt`.
- `String + x` (`String.plus(Any?)`) is converted the same way. The parts are evaluated left to right; a read of a `var` that a later part changes (`"$c ${bump()}"`) is copied to a temporary first (as for call arguments).
- `x.toString()` of a nullable value (`Any?`, `Int?`, a class, a collection, a `T`) is the template `"$x"`: `null` for null, no safe call needed (P-462, Q1180, golden `nullable_to_string`). `x.hashCode()` of a nullable value is 0 for null and the hash of the value otherwise (P-481, golden `nullable_hash_code`): `rt.HashPtr(n, rt.HashInt)`, `rt.HashRef(p)`, `rt.HashCode(x)`.
- A nullable value type in a template prints its value or `null` (`rt.Str(s)`, S3-09). Not supported yet: `toString()` of user classes and a nullable class reference in a template (S3-12). A Go value with a `String() string` method prints its `String()` in a template, as `x.toString()` does (P-433, Q598, golden `go_stringer_template`): a pointer receiver (`"$buf"` of a `*bytes.Buffer`), a named number with a value receiver (`"$d"` of a `time.Duration`), a struct with one (`time.Time`); a nullable Go value stays reported. A `Float`, `Double` or `Char` boxed into `Any` (a variable of type `Any`, a `List<Any>`, a template of it) prints through `rt.ToString` like the direct value: `2.5`, `5.0`, `1.0E10`, the character (Q39, `tests/golden/numeric_edges`). Every value whose Go type is `any`, nullable or not, prints the same way (`rt.ToString`, nil is `null`): `Any?`, and `Comparable<*>` / `Comparable<*>?`, the type Kotlin infers for a mixed literal (`"${mixed["n"]}"` of `mapOf("n" to 1, "s" to "x")`, `for (x in listOf(1, "a")) println("<$x>")`; P-211, golden `template_var_switch_edges`). An `Iterable` value, nullable or not, prints in a template, with `println` and `print` as Kotlin prints it (`rt.ToString`): a list given to it `[a, b]`, a class of the program its `toString()`, a widened view the `toString()` of its source, and null `null` (`"$shapes"` was reported, `println` of a null `Iterable?` printed Go's `<nil>`; P-214, golden `iterable_print_templates`). The same holds for `print` / `println` of the other values that Go holds in an `any` (P-489: `println(if (n == 1) intOrNull else stringOrNull)` printed `<nil>`; golden `println_null_mixed`) and for the stdlib types that are a Go channel or a type of `rt` (`Chan`, `SendChan`, `RecvChan`, `Iterator`, `Sequence`, `Result`, `Comparator`, `AutoCloseable`, `ByteBuilder`, `Job`, `Deferred`, `Flow`): a null one is `null` in `println` and in a template, a value prints what `rt.ToString` gives, for a channel its address (P-489, P-494).

### Default, named and `vararg` arguments (S1-06)

```kotlin
fun greet(n: String, g: String = "Hi")        // greet("A")            -> greet("A", "Hi")
fun scaled(a: Int, b: Int = a * 2)            // scaled(x())           -> _t1 := x(); scaled(_t1, _t1*2)
fun sum(vararg xs: Int)                       // sum(1, 2) / sum(*arr)  -> sum(1, 2) / sum(arr...)
```

- **Defaults are filled in at the call site**: the default expression is copied into the call, with the parameters it reads replaced by the call's argument values. No `$default` function exists in the output, and a Go function value of a function with defaults is a func literal that fills them in.
- **A default of a generic declaration (P-551)** gets the type arguments of the call: `class Y<B>(val xs: List<B>, val z: P<B> = Z(xs))` called as `Y(listOf(1))` is `NewY(_t1, NewZ(_t1))` with the types of `Y<Int>`, for functions, constructors, members (the arguments come from the receiver) and extensions. Where an argument is not known at the call (`val b: Box<*>`) and the default needs it, the call is reported: pass the argument.
- **A default is inherited (P-551).** An override and an inherited member take the default of the declaration that has it, as in Kotlin: `interface P { fun f(n: Int = 1) }`, `class C : P { override fun f(n: Int) }`, `C().f()` is `NewC().F(1)`.
- **A default that names what another package cannot see (P-230).** Kotlin evaluates a default in the scope of its function, so it may use a `private` top-level declaration of the function's file, a `private` or `protected` member of its class, or an anonymous object, all of which are unexported names in Go. A call from **another Kotlin package** (another Go package, also a call in a library of `dependencies:`) whose omitted default uses any of them calls an exported helper of the function's package instead of copying the expression: `package lib; private val defaultGreeting = "hello"; fun greet(name: String, greeting: String = defaultGreeting)` called as `greet("world")` from `package app` is `lib.Greet("world", lib.GreetDefaultGreeting())`, and lib gets `func GreetDefaultGreeting() string { return defaultGreeting }` right after `Greet`. The helper takes the parameters the default reads (an earlier parameter, the receiver: `fun next(by: Int = step() * start)` in `class Counter` is `c.Next(lib.Counter_nextDefaultBy(c))`; the receiver of an `object` or companion member is read, not passed) and the type parameters of the function and its class when the default needs them (`Box_takeDefaultN[T any](b *Box[T])`, `EmptyOrDefaultXs[int]()`). Names: `<Fun>Default<Param>`, `<Receiver>_<fun>Default<Param>` for an extension, `<Class>_<fun>Default<Param>` for a member, `New<Class>Default<Param>` for a constructor; a declaration of the source with the same Go name keeps it, and the helper gets `_2`. The evaluation order is the copy's: the helper runs where the copy would (after the passed arguments). A default may call a `private inline fun` of the file (also one that calls another, or takes a lambda): the helper holds its inlined body, `fun tagged(s: String, tag: String = wrap(s))` is `lib.Tagged("a", lib.TaggedDefaultTag("a"))` (P-390). A call from the same package, and a default that uses only public and `internal` declarations (`internal` is exported in a project of several packages), keep the copied expression. `gokt api-dump` marks the helpers `// internal`. A helper exists for the calls that need it, so with `@GoBuild` files a call that only a file of a later selection makes is not seen by the Go of an unconstrained file written before (Q584). A receiver whose class type argument is unknown (`val b: Box<*>`, `b.take()`) is reported: make the declaration the default names `internal` or public.
- **Evaluation order is Kotlin's:** passed arguments first (in source order, also for named arguments, which are passed positionally through temporaries), then the defaults in declaration order. When a default calls something or reads a global, the passed arguments that are not trivially pure move into `_t<n>` first, so `f(1, c = z())` with `b = y()` still runs `z()` before `y()`. An argument that a default reads is evaluated once.
- `vararg x: T` is the Go variadic `x ...T` (inside the function `x` is `[]T`; `Array<T>` / `IntArray` are Go slices). Elements are separate arguments, `*arr` alone is `arr...`, a mix is `append(append([]T{a}, arr...), b)...`. Each element is converted to the element type as a single argument is (P-221): an `Int` given to `vararg xs: Int?` is its box `rt.Ptr(1)`, a box `Int?` given to `vararg xs: Any?` or to a Go `...any` is its value or nil (see the casts section). **An empty vararg is an empty array, never `null` (P-325, MK-17).** Go passes a nil slice for a call without vararg arguments (`f()`, also a call from Go code or through an interface), and a nullable array reads nil as `null` (see *Nullable collections* below); so a function whose body may let its vararg reach a nullable place (stored in a property or a variable, returned, passed to a function of the program, captured by a lambda, `listOf(xs)`) starts with `if opts == nil { opts = []int{} }` (no allocation). A body that only reads it (`xs.size`, `xs[i]`, a `for` over it, `joinToString`, `map { }`, `filter { }`, `toList()`, `copyOf()`, a spread `*xs` into another vararg function or a Go variadic) gets no such check. A leading spread is copied into a non-nil slice (`append([]T{}, xs...)`), so `intArrayOf(*empty)` is an empty array, not `null`. Golden `vararg_empty_nullable_array`.
- `f(*arr)` never changes `arr`, whichever body runs (Kotlin copies the array, Q51, P-507). It is `f(arr...)` when every function that the call can reach only reads its `vararg`, else `f(slices.Clone(arr)...)`. Reading is not enough when the array may be written by another way while the call runs (P-521): `f` also gets a clone when the spread array is one that something else holds and a body of `f` calls something that could write it (a function value, an open member, the `iterator()` / `next()` of an `Iterable` or `Iterator` that the program may implement, a Go function, a write of an array of that element type), while `f` reads it. An array that only this function has (a `val` it made and only reads or spreads, its own forwarded `vararg`) is never cloned for this. Only read means: `xs[i]`, `xs.size`, a `for`, a stdlib call that gives a number, a text or a new collection (`joinToString`, `sum`, `map`), a `val` that is only read so too, a spread into another such function. A store, `sort`, returning or keeping the array, and a use in a lambda or a local class is more than that. For a member, all overrides count, also those that a class inherits or gets by `I by b`, lambdas converted to a `fun interface`, and a call through a generic supertype. A `super.f(*arr)` is the one body it names. Where another module can override the member (an open member of a library, a header, an exported package), the call copies. A function without a body in the program (a Go function, a stdlib stub) is not cloned for. A spread mixed with other elements always copies. An array that the spread expression makes itself (`*xs.toTypedArray()`, `*arr.copyOf()`, `*arrayOf(a, b)`) is no other holder's, so it gets no second copy (P-308): `zeroFirst(*nums.toIntArray())` is `ZeroFirst(append([]int{}, nums...)...)`.
- A spread of an array whose Go element type differs from the vararg's (Kotlin's `Array<out T>` takes an `Array<Int?>` for `vararg xs: Any?`, a Go slice does not) is a copy in a slice of the vararg's element type (P-224): `vaN(*arr)` of an `Array<Int?>` is `VaN(rt.WidenList[any](arr)...)`, so a box is its value or nil there, as for an element; `fmt.Sprint(*arr)` the same; an `Array<Circle?>` given to `vararg xs: Shape?` is `rt.WidenList[Shape](arr)` (a null element is the nil interface), an `Array<Int>` given to `vararg xs: Int?` is `rt.PtrList(arr)`. The copy is the one Kotlin makes, so no `slices.Clone` is added. The same holds for the spread part of a mix (`vaN(1, *arr)`) and of `arrayOf(*arr, x)`. The box of a value class whose value is no Go scalar (`value class Ids(val xs: List<Int>)`, an `Array<Ids?>` given to `vararg xs: Named?` or `Any?`) is its value there too (P-228). Elements that cannot become the interface (an `Array<List<Int>>` given to `vararg xs: Iterable<Int>`) are reported: copy them with `map { }`. Into a Go variadic, the widening of a new copy is one copy (P-320, RW-15): `sprintln(*ids.toTypedArray())` of a `List<Long>` is `fmt.Sprintln(rt.WidenList[any](ids)...)`, not `rt.WidenList[any](append([]int64{}, ids...))`, also through the `vararg` of an inline function (`db.queryAll(ctx, sql, *ids.toTypedArray())`). A `List<Any?>` keeps the one copy of `toTypedArray` (`append([]any{}, args...)...`, Q765). Golden `go_spread_vararg_any`.
- **A `vararg` parameter that is not the last one (P-428)** is the plain Go slice parameter in its place, since a Go variadic can only be last: `fun row(vararg tokens: String, onClick: (() -> Unit)? = null, block: () -> Unit)` is `func Row(tokens []string, onClick func(), block func())`, the shape of a builder DSL with options and a trailing lambda. The call passes the slice: `row("a", "b") { }` is `Row([]string{"a", "b"}, nil, func() {...})`, a call without elements `Row([]string{}, ...)` (never nil, an empty slice literal allocates nothing), `row(*arr) { }` is `Row(arr, ...)` or `Row(slices.Clone(arr), ...)` by the rule of the last vararg below (Q51), a mix `Row(append(append([]string{"w"}, arr...), "z"), ...)`. Named arguments after it, defaults after it (also one that reads it, `fun sized(vararg xs: Int, n: Int = xs.size)`: `_t1 := []int{}; Sized(_t1, len(_t1))`), a trailing lambda, overloads (`pick(vararg xs: Int)` and `pick(vararg xs: Int, flag: Boolean)` are `Pick_IntArray(xs ...int)` and `Pick_IntArray_Boolean(xs []int, flag bool)`), generics (`FirstOr[T any](xs []T, fallback T)`, Go infers `T` from the slice), members, extensions, constructors (`class Box(vararg val sizes: Int, val onOpen: () -> String)`), overrides, `inline` and `suspend` functions, local functions and fun interfaces work; inside the function the parameter is the array it is for a last vararg, and the empty-vararg rule above holds for it too (a spread of a nil vararg or a Go caller can pass nil). Kotlin itself refuses a function reference that adapts such a function to a function type with the elements (`::row` as `(String, () -> Unit) -> Int`); `::row` as `(Array<out String>, () -> Unit) -> Int` is the Go function. Goldens `vararg_not_last`, `vararg_not_last_shapes`, `export_vararg_not_last`.
- Arrays are Go slices: `arrayOf` / `intArrayOf` ... literals, `IntArray(n)` (and the other primitive arrays) is `make([]int, n)`, `size`, `a[i]`, `a[i] = v`, `a.indices`, `for (x in a)`, `a.withIndex()`. `Array(n) { i -> ... }` and `IntArray(n) { }` (a `make` and a loop), `arrayOfNulls<T>(n)`, `copyOf()`, `copyOf(n)` (primitive arrays), `copyOfRange(from, to)`, `fill(v, from, to)`, `contentEquals` (a `ByteArray`: `rt.EqualBytes`, Go's `bytes.Equal`), `ByteArray.indexOf(b)` / `lastIndexOf(b)` (`rt.IndexByte` / `rt.LastIndexByte`, `bytes.IndexByte` over the same memory; P-382), `contentToString()` and `toList()` (a copy; P-10, Q69). `Array<T>.copyOf(n)` is an `Array<T?>` (an `arrayOfNulls` and a copy loop; P-22, Q199), `a.sort()` sorts in place (`slices.Sort`; an `Array<T>` of a class with `compareTo`, and `DoubleArray` / `FloatArray` use `rt.SortInPlace`, stable, NaN last as Kotlin), `a.sorted()` is a sorted `List` copy, `a.sum()` (`IntArray`, `LongArray`, `DoubleArray`, `FloatArray`, `ShortArray` / `ByteArray` as `Int`, `Array<Int>` / `Array<Long>` / `Array<Double>`), `list.toTypedArray()` / `toIntArray()` ... (a copy; every copy of this paragraph, and the list that `sortedBy` / `sortedWith` sort, is `append([]T{}, xs...)`: the copy of a nil Go slice is an empty array or list, never `null`, P-204), `a.copyInto(dest, destOffset, from, to)` (`rt.CopyInto`: a range outside either array is a Go slice-bounds panic), `a.asList()` (the same memory: a change of the array shows in the list). `a.first()`, `a.last()`, `a.firstOrNull()`, `a.lastOrNull()` and the slices `a.drop(n)`, `a.take(n)`, `a.dropLast(n)`, `a.takeLast(n)` (P-146, Q53) run the `List` code over `asList()` for `Array<T>` and every primitive array: the slices are a new `List` (a copy, as `List.drop` / `take`), and a negative count drops or takes nothing (Kotlin throws). `a.slice(1..2)`, `a.slice(0 until n)`, `a.slice(1..<n)` (P-146, Q493) read the two bounds of a range written at the call and are `rt.SliceRange(a, 1, 2)` / `rt.SliceRangeUntil(a, 0, n)`: a new `List` (a copy), an empty range (`2..1`) gives an empty list, a bound outside the array is a Go slice-bounds panic (Kotlin throws); a range in a variable (`a.slice(r)`) is a diagnostic. `List.slice` is not there. `a.reverse()` (`slices.Reverse`), `a.sortDescending()` (`rt.SortDescendingOrdered`; Double / Float / classes `rt.SortDescendingFunc`, NaN first), `a.min()` / `a.max()` (inline loops, `rt.MinFloats(a)` / `rt.MaxFloats(a)` for `Double` / `Float` elements; fail on an empty array; a NaN element gives NaN, -0.0 is less than 0.0 (P-664); `Array<T>`, `IntArray`, `LongArray`, `DoubleArray`, `FloatArray`; P-24, Q207). `contentEquals` on a `Double` / `Float` array equals NaN to NaN, as Kotlin does (`rt.Equals`); `copyOfRange` with a `to` beyond the size is a Go slice-bounds panic. `joinToString` (both overloads, `transform` included) on `Array<T>` and the primitive arrays is the `List` form over `asList()` (P-161, GK-020): `arr.joinToString(", ")`, the text of the same elements as the list. `a + b` of two `ByteArray`s and `a + byte` (P-231, GK-076) are a new array of the joint size, `append(append(make([]int8, 0, len(a)+len(b)), a...), b...)`: one allocation, never the memory of `a` or `b` (also when one side is empty); `+` of an element, an array or a collection works for every array. The `List` operations work on an `Array<out T>` and so on a `vararg` parameter (P-263, GK-103): `map`, `mapIndexed`, `mapNotNull`, `filter`, `filterNot`, `forEach`, `forEachIndexed`, `any`, `none`, `all`, `count`, `find`, `firstOrNull { }`, `lastOrNull { }`, `sumOf`, `associate`, `associateBy`, `associateWith`, `groupBy`, `flatMap`, `sortedBy`, `toSet`, `toMutableList`, `reversed` (plus `filterNotNull`, `indexOf`, `lastIndexOf` and `in`, whose receiver is `Array<out T>` too). Each runs the `List` code over `asList()`, so the Go is a `for range` over the slice with no copy first, and the result is a new `List` (`toMutableList` a copy). A chain (`xs.filter { }.map { }`) is two loops, the fusion of ADR-0044 starts at a `List`. `Array<T>` has all of them; the primitive arrays (`IntArray`, `ByteArray`, ... all eight) have `any`, `none`, `all`, `count` (with and without a predicate), `forEach`, `forEachIndexed`, `indexOfFirst`, `contains` (`x in a`; `slices.Contains`, for a `ByteArray` `rt.IndexByte(a, x) >= 0`, P-382) and `lastIndex` (`len(a) - 1`, also on `Array<T>`) (P-335, MK-25, MK-15): the predicate forms are `for _, x := range a` loops with no closure; the other `List` operations stay out (Q664). `a === b` of two arrays (also `!==`, nullable ones too) is `rt.SameArray(a, b)`: the same backing memory (`unsafe.SliceData`) and the same length, so `a === a.view(0, a.size)` holds, a copy or a shorter view is not `===`, and two empty arrays made apart may compare `===` (P-335, MK-09, Q803). `emptyArray<T>()` is `[]T{}` (P-335, MK-14). `list.addAll(array)` and `set.addAll(array)` return `Unit` (P-335, MK-25); the list's is one Go `append` of the array's elements when the array has the list's element type and that Go type (an `Array<E>`; an `Array<out E>` that is a parameter, such as a `vararg` of `E`, a field or a final property, of a function that is not `inline`: `*l = append(*l, opts...)`), else a loop of adds that converts each element (an `Array<Circle>` into a `MutableList<Shape>`, a local `val a: Array<out Shape> = circles`, an array inside an `inline` function); the set's is a loop of adds (P-337, MK-35). As in Kotlin there is one `addAll(Array<out E>)`, so `buildList { addAll(outArray) }` infers its element type as Kotlin does (Q852). `a.iterator()` and `a.withIndex()` as values are the views of a list over the slice (`rt.SliceIterable[int](a).Iterator()`, `rt.IndexedIterable(...)`); the iterator of a primitive array is an `Iterator<Int>`, not an `IntIterator` (P-672). On an array that may be null: `isNullOrEmpty`, `orEmpty`, `contentEquals`, `contentToString`, `contentHashCode` and their `contentDeep*` forms.
- **A null test that Kotlin only warns about (P-691).** `o?.size`, `o ?: return` and `o == null` of an `Array<T>?` or `IntArray?` that is smart-cast (after `o!!` or `if (o != null)`) test the variable (`o == nil`), as of a list. Of an array whose type is not nullable the answer is known, so the test is dropped: `o?.size` is `len(o)`. A nil slice that Go code gives for such a type is an empty array. Golden `array_null_test_known`.
- **Fixed-size tables are Go arrays (P-380, [ADR-0056](adr/0056-fixed-size-arrays.md)).** A `private` or `internal` `val` whose value is `XArray(N)` (`BooleanArray`, `ByteArray`, `CharArray`, `ShortArray`, `IntArray`, `LongArray`, `FloatArray`, `DoubleArray`), `arrayOfNulls<T>(N)`, `Array(N) { }` or `XArray(N) { }`, optionally followed by `.also { }` / `.apply { }`, with a constant `N` (a literal, a `const val`, arithmetic of those) of at most **4096** elements, is a Go array instead of a slice: `private val spaceTable = BooleanArray(256).also { for (c in " \t") it[c.code] = true }` is `var spaceTable = func() [256]bool { var _t1 [256]bool; for _, c := range " \t" { _t1[int(c)] = true }; return _t1 }()`, `private val triggerable = BooleanArray(256)` in a class is the field `triggerable [256]bool` (the struct is allocated zeroed, no `make`), `arrayOfNulls<MutableList<P>>(256)` is `[256]*[]P`. It applies automatically, top level, in an `object` or a companion (not one that initialises on first use), and to a member of a class; not to a public declaration (library API stays a slice), a `var`, a property with a custom getter, an `open` / `override` property or one with accessor methods (an `internal` property of an open class, a member of an interface, enum or value class), an element type that is a type parameter (`arrayOfNulls<T>(n)`), a size that is not a constant, or a local array. `t[i]`, `t[i] = v`, `t[i] += v` are the array's index (with a masked byte, `t[b.toInt() and 0xff]`, Go proves the index in range: no bounds check), `t.size` and `t.indices` read `len(t)`, a Go constant. **Every other use is the slice over the array, `t[:]`**: an argument (`mark(t, 1)` of a `fun mark(t: BooleanArray, ...)`), a receiver of a function that is not inlined (`t.copyOf()`, `t.contentToString()`), `val a = t`, `t === u`, `for (x in t)` (`range t[:]`, no copy of the array). The slice shares the array's memory, so a write through it is seen in the table, as in Kotlin, and the Go from there on is the Go of a slice as before. A compiler temporary that only indexes the table points to it (`trig[i] += 1` is `_t1 := &p.trig; _t1[i] = _t1[i] + 1`). The initialiser fills a local array that is copied into the declaration once; when the `.also { }` / `.apply { }` lambda lets its array go anywhere else (stores it, passes it to a function, captures it in a lambda that is not inlined) the declaration stays a slice, so that no copy can be told apart from the table. The tests of a module see the same Go type as its main sources (golden `fixed_size_array_test_module`). **A constant index outside the table is a compile error** (`table[300]` of a 256-element table, `table[-1]`, `slots[slots.size]`): `index 300 is outside the fixed-size array 'table' (256 elements, a Go array: ADR-0056); ...`; Kotlin would throw at run time and Go rejects a constant index outside an array. Because `t.size` is a Go constant, an expression made only of constants and `t.size` is evaluated by Go when it compiles: one that overflows Go's `int` or divides by zero is a Go compile error where Kotlin would compute (or throw) at run time. Goldens `fixed_size_array_table`, `fixed_size_array_index_error`.
- Defaults of constructors work like those of functions (filled in at the call, S3-01); defaults of interface or override methods (S3-05, S3-06) and `@GoOverloads` exports are in [Export to Go](#export-to-go-p-37-adr-0030).

### Names (S1-10)

Every Go name comes from one place (`GoNaming`), so a declaration and each reference to it always agree.

| Kotlin | Go |
|---|---|
| `fun fib()` (public, the default) | `func Fib()`: exported |
| `internal fun`, `private fun`, `private val` | unexported (`foo`, first letter lower case) |
| a SCREAMING_CASE name (`MAX_CHILD_RUNE_SCAN`: upper case letters, digits and at least one `_`) that is `private`, or `internal` in a single package | unexported lower camel case: `maxChildRuneScan` (P-367; it was `mAX_CHILD_RUNE_SCAN`). A public one (or an `internal` one of a multi-package project, which is exported) keeps its spelling, `MAX_CHILD_RUNE_SCAN`, since it is the Go API. A clash gets the usual suffix (`maxChildRuneScan_2`). |
| a single all-caps word of two or more letters (`URL`, `HTTP2`) that is unexported | lower case, as Go writes an initialism: `url`, `http2` (P-410, Q867; it was `uRL`). When the lower case name meets another name of its scope (a declaration that wants it, a Go keyword or predeclared name such as `int`, at package level a Go builtin such as `max` or an imported package such as `json`) it keeps the first letter lowered: `iD` next to `fun id()`, `iNT`, `jSON`. Exported names keep their spelling (`API`) |
| `fun main()` | `func main()`: never capitalised |
| `fun main(args: Array<String>)`, `suspend fun main(args: Array<String>)` (P-61) | `func main()` with `args := os.Args[1:]` as its first statement (the arguments of the program, `gokt run -- a b`); the line is left out when `args` is not read. any other parameter list of `main` is reported |
| a Go keyword (`type`, `range`, `func`, `map`, ...) | suffix `_`: `type_`; if `type_` exists the suffix repeats (`type__`) |
| a predeclared name the generated code uses (`len`, `append`, `make`, `max`, `min`, `clear`, `close`, `delete`, `print`, `string`, `int`, `error`, ... every builtin function and type of Go, P-424) as a top-level name | suffix `_`: `len_`, `max_`, `string_` (the generated code keeps calling the real `len` and `max`; `private fun max` is `max_`, `fun max` stays `Max`) |
| a predeclared name as a local (parameter, `val`, `var`, lambda parameter) | kept (`copy`, `bytes`, `make`, `init`) unless the Go declaration the local is in also uses the predeclared name: then `len_` (P-245; `max`, `min`, `clear`, `close`, `delete` and the other builtins too, P-424: a local `val max = 10` next to `maxOf(3, 4)` is `max_`). `nil`, `true` and `false` are always `nil_`, `true_`, `false_` |
| a name of the shape `_t<digits>` | `_t1_` (the compiler temporaries are `_t<n>`) |
| a local that shadows a parameter of its function (`fun f(n: Int) { var n = n }`, also in a lambda, a constructor's `init` block, `main(args)`), or a catch parameter in the catch block (`val e = e.message`) | Go declares the parameters in the scope of the function's outermost block, so `n := n` would declare nothing new (P-328). When the parameter is read nowhere after the local (by no lambda, no `ptr`) and both have one Go type, the local **is** the parameter's variable: `var n = n` is no statement, `val n = n * 2` is `n = n * 2`. Otherwise it gets a name of its own, `n_1` (`val s = s ?: return` of a `String?` is `s_1 := *s`). A local that shadows a local of an enclosing block (`if (c) { val n = n + 1 }`) keeps its name, Go allows it there |
| `init` as a top-level name | `init_` / exported `Init` |
| backticked names (`` `my name` ``) | invalid characters become `_` (`my_name`); a clash with an existing name adds `_`; a name without any letter, digit or `_` is its code points (`` `×` `` is `U00D7`, unexported `u00D7`; P-645) |
| overloads: several functions with one name | every one mangled by its parameter types: `parse_String`, `parse_Int`, `parse_Int_Int`, `parse_None` (no parameters) |
| a type, a property and a function of one Go name (`class Pipeline` and `fun pipeline`, `val config` and `fun config`) | the type keeps the name, then the property, then the function; the others get `_2`, `_3` (P-163, [ADR-0047](adr/0047-name-clash-type-keeps-name.md)): `type Pipeline struct`, `func Pipeline_2(...)` whatever the order of the declarations |
| `foo` and `Foo` both public (two of one kind), equal names in two files | the first in declaration order keeps the name, the others get `_2`, `_3` |
| two classes (or type aliases) of one name in two files of one package, one of them `private` | an error at each declaration after the first (P-240, GK-062): ``p2.kt:1:1: error: Go packages share one namespace: private class Dup in p1.kt and private class Dup in p2.kt are one name in the package; rename one of them``, instead of the frontend's `Cannot access 'class Dup': it is private in file` or a type mismatch against the other file's class. Kotlin knows a class by package and name only, so the second class cannot be renamed `_2` as a file-private function is |
| a local named like a package-level Go name, an imported package (`fmt`, `strings`, ...), the Go package of its own file or the receiver of its method | kept (`bytes` without a use of package `bytes`, `greeting` in package `greeting`), unless the Go declaration the local is in also refers to that name: then suffix `_`, so `val sum = sum(xs)` still calls the function (`sum_ := Sum(xs)`) and `val strings = ...` next to a `strings.ToUpper` is `strings_` (P-245) |

- Overloads are mangled the same way, public or private, in a normal `gokt build` (an application: nobody outside Kotlin sees the names). A library that Go code imports builds in export mode, where an exported overload or an exported name that only got free by a number is an error and `@GoName` is the fix: see [Export to Go](#export-to-go-p-37-adr-0030) (Q55, Q86).
- `@GoName("ParseUser")` (stdlib `gokotlin.GoName`, the same annotation the binding stubs use) gives a function, property, class, constructor or member the Go name you write; every reference, in the same Kotlin package and in another one, uses it. The name must be an exported Go identifier (an upper case first letter, then letters, digits, `_`; not a Go keyword) and unique in its scope; the parameters `pkg`, `recv`, `error`, `asResult`, `results`, `via`, `params`, `returns` belong to generated stubs and are an error in your code. An override takes the Go name of the member it overrides (`@GoName` on it is an error); on a private declaration it is a warning (no effect).
- A declaration that the rules cannot keep apart (`foo` and `Foo` both public, a property and a function `name`) gets a numeric suffix: a type keeps the name before a property, a property before a function, and declaration order decides between two of one kind (P-163, ADR-0047). The compiler reports the rename as a warning at the declaration that yields, naming who kept the name: ``c.kt:1:1: warning: function `pipeline` is `Pipeline_2` in Go: `Pipeline` is taken by class `Pipeline` (on a clash a type keeps its name, then a property, then a function); choose its Go name with @GoName("...") or make it private`` (Q56); `@GoName("NewPipeline")` on the function is the fix, or `private fun pipeline` when only its file calls it: a private function has an unexported Go name (`pipeline`), which no exported name takes (P-240, GK-060). The `or make it private` is offered for a top-level function and a final member that is not private and wanted an exported name (not for an accessor, an override or an open member). **Builders** (P-544, [ADR-0065](adr/0065-names-of-builder-functions.md); a function whose last parameter is a function) need no annotation and get no warning: a top-level one beside a class, interface or enum class of its name is `BuildScene` (`fun scene(block: Scene.() -> Unit)`), a member beside a property of its name is `WithCannon` (`fun cannon(power: Int, block: () -> Unit)` beside `val cannon`), unexported `buildScene` / `withCannon`; `@GoName` wins, overloads keep their parameter suffixes, all members of a hierarchy have one name, and where `BuildScene` is taken too it is `Scene_2` with the warning. An `inline` function that takes a function and yields to a top-level **property** (`inline fun limits(block)` next to a top-level `val limits`) is silent in a program that is not export-checked (P-446). A local keeps its Kotlin name unless it really clashes (P-245): a Go keyword, `_t<n>`, `nil` / `true` / `false`, or a name (a predeclared identifier, an imported package, the file's own package, a package-level name, the method's receiver) that the same Go declaration (the function, method or package variable the local is in) also uses; the check is made on the generated Go, so `copy`, `bytes`, `make` or `time` stay as written wherever nothing next to them refers to the real one (Q58). The field name that keys a struct literal (`&ByPriority{tasks: tasks}`) is no use of a name, so a parameter `tasks` in package `tasks` keeps its name (P-410, Q607). A property's struct field behind accessor methods is the property's name (`label`, the method is `Label()`; Go keeps a field and a method of different case apart) unless a method or field of the struct, of a struct it embeds or of a subclass in the same Go package has that Go name: then it is `label_` (P-410, Q599). The receiver of a class's methods avoids the parameter names of its methods and accessors, so a parameter keeps its Kotlin name: the class's first letter (`t`), else its initials when they are two letters or more (`TreeNode` with `fun plus(t: Int)` is `func (tn *TreeNode) Plus(t int)`), else its first two letters where no local of a member is called so, `it` excepted (`func (po *Point) Plus(p *Point)`, P-645), else the first letter with `_` (P-410, Q705; P-284 did this for the `t: T` of a test). All user files are one Go package `main` (Q57) when compiled without `gokt build`; `gokt build` maps Kotlin packages to Go packages (S8-02).

- **Common patterns keep readable names (P-336, ADR-0047 amendment).** Each rule below touches only a pair that clashed before; a name that compiled without a clash is unchanged.
  - *A function `newNode()` and the constructor of `Node`* (both `NewNode`): the function keeps `NewNode`, the constructor is mangled by its parameter count (`NewNode_1(value int)`), with the library warning for the exported overload as before. Two or more functions of the name are overloads of each other as before. A class and a function of one name (`class Markdown`, `fun markdown()`) is still the type that keeps the name (the function is `Markdown_2`, with the warning above); `@GoName("New")` on the function is the fix.
  - *A property and a function of one name in a private class* (`private class Ref(var index: Int) { fun index(): Int = index }`): the field is the unexported `index`, the method `Index()`. Only when no other Go package can name the class (the class, or a class around it, is `private`); in a public class the property keeps `Index` and the function yields (`Index_2`), as the warning says.
  - *A method that `go vet` (stdmethods) would report* is mangled by its parameters, so `go vet` stays clean: `writeByte(c: Byte)` is `WriteByte_Byte(c int8)`, `readByte()` is `ReadByte_None()`. Vet checks every method named `WriteByte`, `ReadByte`, `ReadRune`, `MarshalJSON`, `UnmarshalJSON`, `GobEncode`, `GobDecode`, `MarshalXML`, `UnmarshalXML` (their Go signature has a `byte` or results Kotlin cannot have: a Kotlin `UByte` is `uint8`, which vet does not accept as `byte`), `UnreadByte` and `UnreadRune` (only `@Throws fun unreadByte()`, `UnreadByte() error`, fits and keeps its name), and `Seek`, `Format`, `Scan`, `ReadFrom`, `WriteTo` when the first parameter is the one that makes it that method (`Long`, `go.fmt.State`, `go.fmt.ScanState`, `go.io.Reader`, `go.io.Writer`); any other `peek()` or `seek(n: Int)` keeps its name. `@GoName` and a member that implements a Go interface keep the name they have.
  - *A member that Go would call by itself* gets the suffix `_`: see "Method names that Go looks for" below (P-445).
  - *A local function and a value of one name* (`fun w()` next to a parameter or `val w`): Kotlin keeps them apart, so does Go now: the function is `w_1` (Q795).
  - *Test sources never change the Go of a main file (`gokt test` and `gokt build` write the same `gen/` files for main code):* a top-level function or property of a test source named like a Go package that main code may import (`private fun bytes()`) is `bytes_` in the test file; main files keep `bytes "bytes"` and their local names, they do not see names that only tests declare. That holds for receivers and type parameters too (P-681): `class Convex` of the main code keeps `func (c *Convex)` when a test file declares `private val c`.
  - `@Suppress` is accepted on a value parameter, a local variable, a property, its accessors, a field and a constructor, as in Kotlin (not on an expression or a type: Q838).

- **Method names that Go looks for (P-445, MQ-002).** `fmt`, `errors`, the encoders and `rt` ask a value at run time for a method of a certain name and signature. In Kotlin only `toString`, `hashCode`, `equals` and an implemented interface have such a meaning, so a member that would become one of these methods by its name alone gets the suffix `_`: with `fun string(): String` in class `Cursor`, `println(cursor)` prints `Cursor@...` as on the JVM and `cursor.string()` is `cursor.String_()`.

  | Go method | asked by | a Kotlin member with this Go name and signature is |
  |---|---|---|
  | `String() string` | `fmt`, `rt.ToString` | `String_` |
  | `Error() string`, `GoString() string` | `fmt` | `Error_`, `GoString_` |
  | `HashCode() int`, `Equals(any) bool` | `rt` (only a member written `HashCode` / `Equals`, or an overload of `equals`) | `HashCode_`, `Equals_` |
  | `As(any) bool` | `errors.As` | `As_` |
  | `MarshalText`, `MarshalBinary` `() ([]byte, error)`, `UnmarshalText`, `UnmarshalBinary` `([]byte) error`, `AppendText`, `AppendBinary` `([]byte) ([]byte, error)` | `encoding/json`, `encoding/xml`, ... (a `@Throws` member with `List<UByte>`) | `MarshalText_`, ... |
  | `Format`, `MarshalJSON`, `UnmarshalJSON`, `Scan`, `WriteTo`, ... | the names that `go vet` checks | mangled by their parameters (`MarshalJSON_None`), see above |

  - Go looks for the exact signature, so another one keeps its name: `fun string(key: String): String` is `String(key string)`, `fun error(message: String)` is `Error(message string)`. A result of the type parameter of a generic class (`fun string(): T`) counts as `String`. Overloads (`string()` and `string(n: Int)`) are `String_None` and `String_Int` as before.
  - The `String()`, `HashCode()` and `Equals(any)` of an own or generated `toString`, `hashCode`, `equals` always keep their Go names: next to one of them any other member of that Go name yields, a property too: `data class Tag(val string: String)` has the field `String_`. In an open class or an interface the three names are taken whatever the signature is, since a subclass may override `toString`; every enum has `String()`.
  - In an exception class, and in a class that implements Go's `error`, `Unwrap`, `Is` and `As` are taken whatever the signature is (`go vet` checks them there).
  - `Len`, `Less` and `Swap` keep their names: Go never looks for a `sort.Interface` in a value, the program passes one.
  - To be the Go method on purpose, implement the Go interface (`class Name(val n: String) : Stringer { override fun string() = n }`) or write `@GoName("String")`. A member that implements the Go interface and a Kotlin interface with the same member (`class Tag : Show, Stringer`) is `String_`, the name it has in `Show`, and `String()` is a wrapper that calls it.
  - **The method that the runtime looks for keeps its name (P-454).** `rt` finds an override of `Comparable.compareTo` as `CompareTo`, `Iterator.next` / `hasNext` as `Next` / `HasNext`, `Iterable.iterator` as `Iterator`, `AutoCloseable.close` as `Close`, `Comparator.compare` as `Compare`. An overload of the class, of a base class or of a subclass does not rename it: beside `override fun compareTo(other: P)`, `fun compareTo(s: String)` is `CompareTo_String` and the override `CompareTo` (before, the two were `CompareTo_String` and `CompareTo_P`, and `sorted()` threw a `ClassCastException`). Golden `overload_beside_compare_to`. This name holds for the whole override group (P-697): in `class R : AutoCloseable, G` the `close` of `G` is `Close` too, as it is in every class that implements `G`, and so is `close` of a base class of `class D : Base(), AutoCloseable`. Diagnostics: `@GoName` with another name on such a member, a Go interface whose method of the same name has another signature (`io.Closer` beside `AutoCloseable`), and two such members of different parameters in one method set. Goldens `stdlib_member_name_group*`.

### Top-level properties and `const val` (S1-09)

| Kotlin | Go |
|---|---|
| `const val MAX = 10` | `const MAX = 10` (`const BIG int64 = 1 << 40` when the Go default type would differ) |
| `const val KIB = 1L shl 10`, `const val MIB = KIB shl 10`, `0x7F`, `0b1010`, `1_000_000`, `-0x10`, `(MASK and 0x0F) or 0x30`, `5.inv()` | as written (P-247): `const KIB int64 = 1 << 10`, `const MIB int64 = KIB << 10`, `0x7F`, `0b1010`, `1_000_000`, `-0x10`, `MASK&0x0F \| 0x30`, `^5` |
| `val greeting = "hi " + name()` | `var Greeting = "hi " + Name()` (`public`; `private val` gives `greeting`) |
| `var counter = 0`, `counter++`, `counter = 1` | `var Counter = 0`, `Counter++`, `Counter = 1` (the default accessors are the variable itself) |
| `private var cached: String? = null`, `cached = id`, `count = 41` of an `Int?` | `var cached *string = nil`, `cached = rt.Ptr(id)`, `Count = rt.Ptr(41)`: a write converts the value to the property's type as for a property of a class (P-259; also a companion's or an object's property) |
| `val twice: Int get() = n * 2` | `func GetTwice() int { return N * 2 }`, a read is `GetTwice()` |
| `var t = 0; set(v) { field = v * 2 }` | `var T = 0` and `func SetT(v int) { T = v * 2 }`, a write is `SetT(4)` |
| an initializer that needs statements | `var Label = func() string { ...; return _t1 }()` |
| `var kept: Iterable<Int> = listOf()`, `var current: Shape = Circle(1)`, `var any: Any = Circle(1)` | `var Kept rt.Iterable[int] = rt.SliceIterable[int]([]int{})`, `var Current Shape = NewCircle(1)`, `var Any any = NewCircle(1)` (declared at the property's type, see below) |

- **Initialisation order differs from Kotlin.** Kotlin runs top-level initializers in textual order; Go initialises package variables in *dependency order*. With `val derived = next()` above `val base = 5` and `fun next() = base + 1`, Kotlin on the JVM reads `base` as `0` and `derived` is `1`; gokotlin initialises `base` first and `derived` is `6`. (A direct forward reference `val b = a + 1` before `val a = 5` is a Kotlin compile error, it only happens through a function.) Initializers with side effects run in Go's order; a dependency cycle through functions (`val x = f()` where `f` reads `x`) is a Go compile error ("initialization cycle"), not a `0` as on the JVM. Across several files of one package Go's dependency analysis applies too, and otherwise the order in which the files are given to the compiler.
- A `const val` read of a `String`, `Int`, `Long`, `Boolean`, `Double` or `Float` constant (P-542) of the program is the Go constant's name again (`db.Exec(SCHEMA)`, P-125, Q482): the frontend folds the read, a pass in the bridge puts the name back where the source text of the read is the plain name. A constant in an annotation or in another constant's initializer, a qualified `Obj.NAME`, a `Char` constant and a constant of another module stay the value (the same value, so only the readability differs). `const` is only emitted when the initializer is a literal constant, otherwise the property is a `var`.
- **`Double` constants keep Kotlin's bits (P-542).** Go computes an untyped constant exactly, so `const TENTH = 0.1` would make `TENTH * TENTH` another number than Kotlin's. A `Double` constant that no
  binary number equals therefore carries its type, `const TENTH float64 = 0.1`; Go then rounds after each step as Kotlin does, and `v < SPEED * SPEED` keeps the names. `const LIMIT = 3.0` needs no
  type. NaN, the infinities and `-0.0` are a `var` (Go has no such constants), and an expression of literals that Go would round differently is still written as its value (P-479). `LIMIT.toInt()`
  is `int(LIMIT)`, or the number when the constant is not whole. Golden `readable_constants`.
- **Integer literals as written (P-542).** `color = 0xD8A25E`, `0b1010`, `1_000_000` and `-0x10` in a function body, an argument or an initializer keep their digits too; a value that the compiler
  computed is decimal.
- **Integer constants as written (P-247).** The initializer of an `Int`, `Long`, `Short` or `Byte` `const val` keeps its source form: the literal with its radix and `_` separators (`0x7F`, `0b1010`, `1_000_000`; an `L` suffix is dropped), `+ - * / % and or xor shl shr inv` and unary minus as Go operators, and references to other integer constants of the program (top-level or companion: `MIB = KIB shl 10`; a `Long` constant may refer to `Int` and `Long` ones, an `Int` constant to `Int` ones). The compiler evaluates that form as Go does (exactly, each step within 64 bits) and keeps it only when the result is the value Kotlin gives the constant; otherwise the value is written: `1 shl 64` is `0` (a shift by 64 or more is `0` in the dialect, as a Go shift at run time, but not in Go's exact constant arithmetic), `Long.MAX_VALUE + 1` (64-bit wrap) is `-9223372036854775808`, `ushr`, `toLong()` and other calls are the value. `Int` is 64-bit in the dialect, so `const val SH31 = 1 shl 31` stays `1 << 31`. Golden `const_source_form`.
- **Evaluation order:** Kotlin reads `counter` in `counter + bump()` before the call; Go reads it after. A read of a `var` property (or of an array element) next to a later call is copied to a temporary first (`_t1 := counter`), as for closure variables (Q41, Q48), also among the elements of a `vararg` call or a collection literal (`listOf(counter, bump())`, P-274). A constructor call, the first use of an `object` and the program's `equals` / `toString` count as calls here too (P-275): `counter + Bump(2).n` is `_t1 := Counter` then `_t1 + NewBump(2).N`, since `Bump`'s `init` may change `counter`.
- **Declared type (P-217, Q564).** A property is `var X = init` where Go gives the initializer the property's type; it is declared at its own type, by the rule of a local, where Go would give it the type of the first value: a `var` of an `Iterable` or `Iterator` type (`var Kept rt.Iterable[int] = ...`, so `kept = xs` of another `Iterable` compiles), a `val` or `var` of an interface (of the program, an open class, a Go interface such as `io.Reader`) whose initializer is a class that implements it (`var Current Shape = NewCircle(1)`, so `current = Square(3)` compiles and `current is Square` tests the interface), an `Any` holding a class or an exception, and an `Any`, `Any?` or `Comparable<*>` (Go's `any`) whose initializer has another Go type (a local too since P-227) (`val anyInt: Any = count` is `var AnyInt any = Count`, so `if (anyInt is Int) anyInt + 1` is a type assertion on the interface). A `val` of an `Iterable` type keeps the Go type of its value (`var Fixed = rt.SliceIterable[int](...)`, it is never reassigned). Golden `top_level_iface_var`.
- Names follow the naming rules above (`Greeting`, `GetTwice` for public ones, `greeting` for `private` / `internal`); a property and a function of one name get distinct Go names (the property `Name`, the function `Name_2`, P-163). Delegated properties other than `by lazy` (S3-16) are reported. A top-level `lateinit var` is supported (P-21): see Classes.

### Unused locals (S1-11)

Kotlin only warns about a local that is never read, Go refuses to compile it. The declaration is kept (so its initializer still runs exactly once) and followed by `_ = x`:

```go
c := sideEffect()
_ = c
```

Locals that are read, assigned and then read, or incremented get no extra line (`x++` and `x += 1` count as a use in Go). Parameters and the compiler's `_t<n>` temporaries are never touched.

## Stage S2 · Standard library

### `inline` functions, lambdas, scope functions (S2-01, S2-02)

`inline fun` is inlined at every call by the Kotlin IR inliner, together with the lambdas passed to it. The Go output has **no function
for the inline function** (unless something still refers to it, e.g. `::f`), **no closure** for an inlined lambda and no call of the stdlib
function. Guarantees and limits:

- **Straight-line results (P-130).** An inlined call whose value is used and that has no other exit than its final `return` leaves its statements in the enclosing statement list, no `var _t T; { ...; _t = v }; _t` block: `books.map { it.title }` is `result := make([]string, 0, len(books)); for ...` and the value is `result` (a chain of them whose lambdas pass the effect gate is one loop, see Fused chains, P-142; golden `readable_collection_chain`). The locals of such a call are renamed (`result`, `result_1`, ...) so two calls in one function do not meet. A call used as a statement still keeps its own braces. A discarded constructor call (`Broken()` for its `init`) is the Go call `NewBroken()`.

- Arguments are evaluated once, in order, before the body. A constant or a read of a `val` is used directly; any other argument becomes a
  local (`_t<n>`, or the lambda parameter name). P-291: a Go constant is used directly too (`ifEnabled(LevelDebug)` reads `slog.LevelDebug`
  where the body uses it, `FileMode("644".toInt(8))` is `fs.FileMode(0o644)` there), and so is an argument read once that is an operator of a
  named Go integer type over such values (`3.seconds` is `time.Second*3` inside `slog.Duration("d", time.Second*3)`): these run no code and
  cannot fail, so where they are evaluated does not matter, and the arguments before them need no temporaries either.
- **An argument that the body never reads** (P-328: a constant argument folded away every use, `indentPosition(bytes("a"), 0, 0)` with
  `if (width == 0) return ...` first) is evaluated for its effect only (`Bytes("a")` as a statement) or left out when it has none (a constant,
  a read, a lambda literal, `::f`). A local whose only reads went that way (`h` of `twoUses(h.data, 0)`) gets `_ = h`, as an unused local does.
- A `return` from the lambda is a return of the enclosing function (non-local `return`); `return@label` leaves the inlined body only.
- **An early return inside an inlined body (P-450)** is written like the guard it is. `private inline fun guarded(block: () -> Unit) { if (!enabled) return; block() }`:
  - the call ends the function (`fun run() { guarded { count++ } }`, `fun f(n: Int): Int = pos(n)`, a `return pos(n)`, the end of a `lock.withLock { }` there): the function's own `return`, `if !b.Enabled { return }; b.Count++`;
  - code follows, or the value is used: what comes after the guard moves to its other branch, `if b.Enabled { b.Count++ }`, `if n < 0 { _t1 = -1 } else { ...; _t1 = d + 1 }`; `val x = y ?: return` is `if y != nil { x := y; ... }`;
  - a return out of a loop or a `try` of the body, or from a guard with more than one branch that goes on, where code follows the call: `_t = v; break` out of a `for { ... break }` wrapper, as Go has no block to break out of.
  Returns in tail position of an `if`/`when` are plain assignments.
- Variables declared by an inlined callee never capture user variables: on a clash they are renamed (`x_1`).
- The parameters and locals of a lambda may have any name that the inline function uses itself: in `group(ctx) { g -> go { g.err() } }` the context keeps the name `g` and the group is `g_1` (P-447, NG-015).
- **A nullable parameter given a value without null (P-448, NG-010).** `inline fun f(s: String? = DEFAULT, block: () -> Unit) { if (s != null) println(s); block() }` with `val DEFAULT = "a"` (or `f(name)`, `f(text())` with a `String`, a number, an enum, a value class): the null checks are decided, `f { }` is `fmt.Println(DEFAULT)` and the block; `when (n)` over such a parameter is a plain `switch n`. A class or a collection keeps its `!= nil`.
- **A parameter given a value of a subtype (P-448, MQ-018).** `inline fun withStore(store: Store?, block: (Broker?) -> Unit)` called with `val g = Gated()`: the body works on `g` itself (`if g != nil { _t1 = NewBroker(g) }`). When the body smart-casts the parameter to a class the argument is not, or tests it with `is` in a `when (x)`, the parameter is a variable of its declared type (`var x Shape = c`), and the tests are those of a function that is not inline.
- **An inline `Unit` function as an expression body (P-448, MQ-013).** `fun show(id: String) = withBox(id) { ... }` is a `Unit` function, whatever the value of the last statement of `withBox` is (`boxes[id]?.let(block)` is a `Unit?`): the value is dropped, there is no temporary. `Unit?` as a type of the program's own declarations stays unsupported.
- **Generic inline members (P-448, MQ-007).** A generic `inline` member of a final class also has a Go function, for Go callers (`Checker_isKind[T]`); the calls in Kotlin are inlined and do not use it. There is none where Go cannot have it: the body needs the type argument itself (`T::class.simpleName`), or the class is an object, an enum, an interface or an open class. So these members work in every class; a call through a subclass (`Sub().kind<T>()` of a member that the open class `Base` declares) is still reported.
- **`Unit` locals (P-294).** A local of type `Unit` is no Go variable: its initializer runs as a statement where the declaration was, a read is the value
  `Unit` (`struct{}{}` where Go needs a value, the text `kotlin.Unit` when printed), and `x = f()` is the call `f()`. This is what makes an inline helper
  that keeps its block's value (`val result = block(); commit(); result`, the shape of `db.transaction { }`) work with a `Unit` block, also one with a
  non-local `return` (golden `inline_unit_nonlocal_return`); a user's `val x = println()` is the same. A `Unit?` local is not covered; `x?.let { f(it) } ?: g()` used as a statement is an `if` / `else` (P-545).
- `noinline` and `crossinline` lambda parameters and `::f` arguments stay function values (a Go func literal / function name).
- `//line` of every statement that comes from an inlined body is the line of the call (see [debugging.md](debugging.md)).
- Supported scope functions: `let`, `run` (both forms), `with`, `apply`, `also`, `takeIf`, `takeUnless` (their result is `T?`: `Int?` is `*int`, S3-09), plus `repeat(n) { }`, which becomes `for it := 0; it < n; it++`. Lambdas with a receiver work on primitive and `String`
  receivers (`this` is the receiver local); on a class instance they read the fields through plain selectors (`with(p) { x + y }` is `p.X + p.Y`, S3-01).
  A receiver or argument that is a parameter or a `val` is read in place (`w.apply { write("x") }` is `w.Write("x")`); when the lambda declares something of that name (`w.apply { val w = Out("inner"); write("x") }`: a local, a loop variable, a `catch` parameter, a parameter of a nested lambda), the receiver is copied first (`_t1 := w`, then `_t1.Write("x")`), so the lambda's `w` does not hide it in Go (P-339).
  Any other argument that the body reads once is written at that read when nothing evaluated in between could change its value, its effect or its failure (P-473): `tx.first(ctx, "SELECT ...", id) { }` is `q.tx.Query(q.Ctx, "SELECT ...", id)`, `b[i].u == 0xef && b[i + 1].u == 0xbf` stays one condition. The temporary stays for a `var` or a field that is written or a call that is made in between, for an argument with an effect or a failure that is read in a branch, a loop or a lambda or not at all, for a name that the body declares again, and for the value of an `Int?` (`*x`) when a call follows: a Go `*int` is an `Int?` too, and Go may write it (`flag.parse()`).
- **`vararg` parameters (P-271).** An `inline fun f(vararg xs: T)` can be called like any vararg function; the inlined body reads `xs` as a Go slice, the argument's local: `twice("a", "b")` is `_t1 := []string{"a", "b"}`, or the literal at the read when the body reads `xs` once (P-473), an empty call `_t1 := []string{}`, a mix `append(append([]string{"x"}, arr...), "y")`. The elements are converted to the element type as for any vararg call (a box given to `vararg xs: Any?` is its value or nil). A spread `f(*arr)` is a copy, `slices.Clone(arr)`, because Kotlin's vararg array is always a new one (a body that writes `xs[0] = 0` never changes `arr`); a spread of another Go element type is the widened copy (`rt.WidenList[any](arr)`). Inside the body, `*xs` forwarded to a Go variadic or to a Kotlin vararg function that only reads it is `xs...`, no copy. When the body's one read of `xs` is that spread and every element of the call is a constant, a Go constant or a read of a `val` or a parameter (P-291), there is no slice: the elements are the arguments of the inner call, `db.query(q, *args)` called with `repoId` is `db.Query(q, repoId)`, an empty call `db.Query(q)`; an element with an effect (`f(next())`) or a `var` keeps the slice, so the arguments are evaluated where and in the order they were given. The same holds for a spread of a new copy of a `val` or a parameter (P-308, GK-116): `command(ctx, "git", *args.toTypedArray())` is `exec.CommandContext(ctx, "git", append([]string{}, args...)...)`, the one copy of `toTypedArray` (Go may keep the slice it is given), no `slices.Clone` of it and no slice local. The copy reads the list when it runs, so it moves into the inner call only when nothing runs before that call in the body (a body that first changes the list, or reads the vararg in a loop, keeps the local made where the argument was given); a Go variadic takes such a spread only alone (`command(ctx, "git", "-C", repo, *args.toTypedArray())` keeps `_t1 := append([]string{"-C", repo}, args...)`). An argument that is never read keeps only the effects of its elements, in order. A `vararg` that is not the last parameter works here (the rest is named at the call), a lambda parameter after it too (golden `inline_vararg`).
- **Size: an inline body is copied to every call (RW-13).** That includes a `try` / `catch` in it: each call site gets its own deferred `recover` closure and the type switch over the caught exception. gokt-realword's `inline fun guarded(w: ResponseWriter, block: () -> Unit) { try { block() } catch (e: ...) { ... } }` around 19 handlers was 2292 lines of Go for six files, 1791 with a plain `fun`. Make a large guarded body a plain `fun` (its lambda parameter is a Go func value, called once) and keep `inline` for what needs it: a lambda that returns from the caller (`return` inside the block), a `reified` type parameter, a small body (no compiler warning: the size is the user's call; P-320).
- A user `inline fun <T>` with a local of type `T` keeps the Go type of the call's type argument, a type parameter of the caller included (`mutableListOf<T>()` is `[]T{}`, S3-23).
- **Inline member of a generic class (P-156).** The class's type parameters are substituted by the receiver's type arguments: `inline fun <reified T> on(noinline f: (S, T) -> Pair<S, Int>)` of `class B<S>` called on a `B<Tally>` types the body with `Tally`, not `any` (golden `inline_member_generic_class`). A star-projected receiver (`B<*>`) keeps the erased type.
- `inline` property accessors (`val Order.big: Boolean inline get() = total > 500`) are inlined at each read like an inline function (the getter is still
  emitted as a Go function, `Order_getBig`). An inline class is a [value class](#value-classes-s3-14).

### Collections (S2-03)

| Kotlin | Go |
|---|---|
| `List<T>`, `Collection<T>` | `[]T` |
| `Iterable<T>` | the interface `rt.Iterable[T]`; a list given to it is `rt.SliceIterable[T](xs)`, a `MutableList` the view `rt.PtrIterable[T](ml)`, a set the view `rt.SetIterable(s)` (P-497) (Q124, P-215, [ADR-0021](adr/0021-generics-representation-p17.md)) |
| `MutableList<T>` | `*[]T`; a bare `[]T` for a local that is not shared (below) |
| `Map<K, V>`, `MutableMap<K, V>` | `map[K]V` |
| `Set<T>`, `MutableSet<T>` | `map[T]struct{}` |
| `listOf(1, 2)`, `emptyList<Int>()` | `[]int{1, 2}`, `[]int{}` |
| `val xs = mutableListOf(1, 2); xs.add(3)` | `xs := []int{1, 2}; xs = append(xs, 3)` |
| `mapOf("a" to 1)`, `mutableMapOf<K, V>()` | `map[string]int{"a": 1}`, `map[K]V{}` (never nil, writes are safe). Every element written `a to b` is the entry `a: b`, in any position: when a later entry needs statements (an inline call with a local, `"env" to r.query("env")`), the keys and values before it that are not constants or plain reads move into temporaries in Kotlin's order, key before value, never into a `Pair` (P-262, GK-101). A `Pair` value as an element (`mapOf(p)`, `mapOf(pair())`) is reported: only `a to b` literals are read as entries |
| `setOf(1)`, `mutableSetOf<Int>()` | `map[int]struct{}{1: {}}`, `map[int]struct{}{}` |
| `xs.size`, `xs.isEmpty()`, `xs[i]`, `xs[i] = v`, `xs.lastIndex` | `len(xs)`, `len(xs) == 0`, `xs[i]`, `xs[i] = v`, `len(xs) - 1` |
| `xs.add(v)`, `xs.addAll(ys)`, `xs.removeAt(i)`, `xs.remove(v)`, `xs.clear()` | `xs = append(xs, v)`, `append(xs, ys...)`, `slices.Delete(xs, i, i+1)`, `slices.Index` (or `rt.ListIndexOf`, below) + `slices.Delete`, `xs = slices.Delete(xs, 0, len(xs))` (`xs = xs[:0]` for elements without pointers: numbers, `Boolean`, `Char`, enums). The capacity is kept, the elements are zeroed, so that the list keeps nothing alive (P-477) |
| `x in xs`, `x !in xs`, `xs.indexOf(x)`, `xs.lastIndexOf(x)` of `Int`, `Long`, `Char`, `Boolean`, `String`, unsigned, enum elements, or of a final class without `equals` (identity) | `slices.Contains(xs, x)`, `!slices.Contains(xs, x)`, `slices.Index(xs, x)`, `rt.LastIndex(xs, x)` |
| the same of any other element: a data class or a class with `equals`, an interface (a sealed interface too), an open class, `Any`, a type parameter, a nullable element, `Double` / `Float`, a list (P-176) | `rt.ListContains(xs, x)`, `!rt.ListContains(xs, x)`, `rt.ListIndexOf(xs, x)`, `rt.ListLastIndexOf(xs, x)`: the equality of `==` (`rt.Equals(x, e)`, `x` the receiver of `equals` as on the JVM); a `Double` compares by its bits as Kotlin's `equals` does (`NaN` is found, `-0.0` is not `0.0`). `xs.remove(x)`, `xs -= x`, `xs - x` and `xs - ys` use the same equality |
| `xs.containsAll(ys)` (`ys` a list or a set, P-176) | a loop that asks `contains` of every element of `ys` (`false` at the first one missing) |
| `m[k] = v`, `m.put(k, v)`, `m.remove(k)`, `m.clear()`, `m.size` | `m[k] = v`, `m[k] = v`, `delete(m, k)`, `clear(m)`, `len(m)` |
| the same lookups with a **nullable or wider** element or key (P-513): `x in xs`, `indexOf`, `lastIndexOf`, `remove`, `containsKey`, `containsValue`, `m[k]` with `x: Int?` or `a: Animal` on a list of `Dog` | Kotlin's `@OnlyInputTypes` extensions, a test and the typed member: `x != nil && slices.Contains(xs, *x)`, `if a is Dog`; a null in a collection without nulls is `false`, `-1` or `null`, receiver and element are evaluated once. `"a" in listOf(1)` stays a type error. Arrays and sequences too; `IntArray` and the other primitive arrays take their element type only, as in Kotlin |
| `m.containsKey(k)` (also `k in m`, P-335, MK-25), `m.getOrDefault(k, d)`, `s.contains(x)` | `rt.HasKey(m, k)`, `rt.GetOrDefault(m, k, d)`, `rt.HasKey(s, x)`; as the condition of an `if`, or the value of a `val`, no `rt`: `if _, ok := m[k]; ok {`, `_, has := m[k]`, `v, ok := m[k]` + `if !ok { v = d }` (P-18, Q67) |
| `m[k] ?: d`, `m[k] ?: return`, `m[k]?.let { }`, `val n = m[k]; if (n != null) ...`, `if (m[k] != null)` (a `Map` of values, P-244) | Go's comma-ok, no box: `v, ok := m[k]; if !ok { return d }; return v`; `if _, ok := m[k]; ok {`. A stored `0` is still not null (`ok` is true). Where the `Int?` itself goes on (printed, passed, returned, stored, compared with a value), the lookup is `rt.Lookup(m, k)`, the box |
| `m.putIfAbsent(k, v)` (P-395), `m.containsValue(v)` (P-395) | `current := rt.Lookup(m, k)`, then `if current == nil { m[k] = v }`, the value of `current` (null for a missing key or a null value); a `for _, v := range m` loop comparing with `==` (rt.Equals for a class value) |
| `m.getOrPut(k) { v }`, `m.getValue(k)` | `if _, ok := m[k]; !ok { m[k] = v }` then `m[k]` for values that are never null; for a nullable value type (also a type parameter without the bound `Any`) the test is `if m[k] == nil`, so a stored null is replaced as in Kotlin (P-467); `rt.GetValue(m, k)` (a missing key throws `NoSuchElementException`: `Key k is missing in the map.`) |
| `xs.removeFirst()`, `removeLast()` and the `OrNull` forms, `addAll(i, ys)`, `addAll` of a sequence or `Iterable`, `removeAll(ys)` / `retainAll(ys)`, `reverse()`, `fill(v)` (P-499) | `xs[0]` + `slices.Delete`; `slices.Insert(xs, i, ys...)`; a loop of `append`; `slices.DeleteFunc`; `slices.Reverse(xs)`; a loop. `removeFirst` moves every other element, so a queue is an `ArrayDeque`. The slots behind a shortened list are cleared |
| `s.removeAll { }`, `s.retainAll { }`, `s.addAll(sequence)`, `buildSet { }`, `hashMapOf()`, `m -= k`, `m.putAll(pairs)` (P-499) | loops over the Go map with `delete`; `map[K]V{}`; `delete(m, k)` |
| `ms.iterator()`, `listIterator(i)` with `remove()`, `set(x)`, `add(x)`, `hasPrevious()`, `previous()` (P-499) | a cursor `rt.MutableListIteratorOf(p, i)` on the box of the list; `xs.listIterator()` of a `List` is `rt.ListIteratorOf(xs, 0)`; `m.iterator()` walks a copy of the entries |
| `val x = xs.removeAt(i)`, `xs.set(i, v)`, `if (s.add(x))`, `s.remove(x)`, `m.put(k, v)`, `m.remove(k)`, `xs.add(v)`, `xs.addAll(ys)` as values | the value is read before the statement: `x := xs[i]; xs = slices.Delete(xs, i, i+1)`, `_t1 := !rt.HasKey(s, x); s[x] = struct{}{}; if _t1 {`, `old := rt.Lookup(m, k); m[k] = v`; `add` is `true`, `addAll` is `len(ys) != 0` |
| printing, `"$xs"`, `xs.toString()`, `xs == ys`, `xs.hashCode()` | `rt.ToString(xs)` (`[a, b]`; a map `{k=v}`), `rt.Equals(xs, ys)` (by elements, `Set` and `Map` by entries), `rt.HashCode(xs)` (Kotlin's hash of a list / set / map); a data class with `List` / `Set` / `Map` fields has the structural `toString`, `equals`, `hashCode` (P-10, Q169) |
| `s.add(x)`, `s.remove(x)`, `s.clear()` | `s[x] = struct{}{}`, `delete(s, x)`, `clear(s)` |
| `s.addAll(xs)`, `s.removeAll(xs)`, `s.retainAll(xs)` with a collection or an array (P-318) | a `for` loop over `xs` with `s[x] = struct{}{}` / `delete(s, x)`; `retainAll` loops over `s` and checks `xs` through a temporary set. The result is whether the set changed (P-496, Q780): `_t1 := len(s)` before the loop, `len(s) > _t1` after it (`<` for the removing ones); where nobody uses it, neither is generated |
| `xs.removeAll { }`, `xs.retainAll { }` of a `MutableList` (P-449) | `slices.DeleteFunc`, in place; the predicate runs once per element, in order; returns whether an element was removed. On a Go slice field whose elements Kotlin holds in another form (structs by value) it is a diagnostic: assign a filtered copy |
| `orEmpty()` of a `List<T>?`, `Collection<T>?`, `Set<T>?`, `Map<K, V>?` (P-449) | the value, or a new empty one for null |
| `buildList { add(1) }`, `buildMap { put(1, 2) }` | the body on a local `[]int` / `map[int]int`, no builder object |
| `for (x in xs)` (list, set, array, string) | `for _, x := range xs` (a set: `for x := range s`) |
| `for ((i, x) in xs.withIndex())`, `for (i in xs.indices)` | `for i, x := range xs`, `for i := 0; i < len(xs); i++` (the length is read once) |
| `for ((k, v) in m)`, `for (k in m.keys)`, `for (v in m.values)` | `for k, v := range m`, `for k := range m`, `for _, v := range m` |
| `for (e in m)`, `for (e in m.entries)` (P-621; `Map`, `LinkedHashMap`, a Go map type) | `for key, value := range m`: `e.key` and `e.value` are the two variables; where `e` is used as a whole (stored, returned, printed) it is `rt.Entry[K, V]{Key: key, Value: value}`. Kotlin's entry is live: after a write of a map (or a call of the program that may write: a function, a constructor, an accessor, a delegated property) in the body, `e.value` is `m[key]`; a removed entry keeps its value (where the body also removes keys: `rt.GetOrDefault(m, key, value)`). After `m.remove(k)` followed by a new `m[k] = v` in the body, `e.value` is `v` (Kotlin's `HashMap`: the old value). **An entry that is kept is a copy** (ADR-0004): a later write of its key does not change it, and `e.setValue` is a diagnostic |
| the entry of a lambda (`m.filter { e -> }`, `map`, `forEach`, `any`, `mapValues`, `m.entries.map { }` ...; P-630) | live as in Kotlin: where the lambda may write the map (a write of a map, a call of the program that may write), `e.value` and the value that `filter` / `filterValues` / `mapKeys` use afterwards are `m[key]`, and a removed entry keeps its value, as for `for (e in m)`; `m.entries.toList()`, `withIndex()` and other lists of entries that the program holds are copies; `(k, v)` reads at the start of the lambda. A lambda that is a value (`m.forEach(action)`) receives a copy of the step (ADR-0004). `e.toPair()` is the pair of key and value |
| `m.count()`, `m.any()`, `m.none()` (P-621) | `len(m)`, `len(m) != 0`, `len(m) == 0` (not of a Go map type such as `url.Values`: use `size` / `isEmpty()`) |
| `m.maxBy { it.value }`, `minBy`, `maxOf { }`, `minOf { }` (and the `OrNull` forms), `m.getOrElse(k) { v }`, `m - listOf(a, b)`, `m.onEach { }`, `m.firstNotNullOfOrNull { }`, `ms.putAll(other)`, `ms += k to v`, `ms += other` (P-497) | loops over `for k, v := range m`; `getOrElse` is `if v, ok := m[k]; ok { v } else { ... }` |
| `m.map { (k, v) -> }`, `m.mapNotNull`, `m.flatMap`, `m.any { }`, `m.all { }`, `m.none { }`, `m.count { }`, `m.filterNot { }`, `m.filterValues { }` (P-305) | one `for k, v := range m` loop; a lambda that only reads the key and the value has them as the loop's variables, with its own names for them (P-543); one that uses the entry itself has `rt.Entry[K, V]{Key: k, Value: v}`, a struct value (no allocation); `any` / `all` / `none` leave the loop at the first decisive entry; the order of the result is that of the Go map (D14), so `sorted()` it |

- **`+=` / `-=`** of a `MutableList`, `MutableSet` and `MutableMap` (and `ArrayDeque`) take every argument Kotlin has: an element (or pair, key), a collection, `Iterable`, `Set`, `Array` or `Sequence`, also the receiver itself (`l -= l`); `-=` of a collection removes every occurrence. A `Sequence` argument is added element by element, live, as in Kotlin (`-=` reads it into a list first, as Kotlin does). A walk over a view of a `MutableList` or `ArrayDeque` (the list given as an `Iterable`, its `asSequence()`, also a `set.asSequence()`) gives at most the elements there were when it began, so `l.addAll(l.asSequence())` or `view.mapTo(l) { }` ends (JVM: `ConcurrentModificationException`; `d -= d` of an `ArrayDeque` empties it, the JVM leaves elements behind).
- **What does not exist (P-499)** is a compile error that names the way out: `removeIf`, `replaceAll`, `merge`, `compute`, `computeIfAbsent`, `computeIfPresent` (members of `java.util`), `subList(a, b).clear()`, `removeAll { }` of `m.keys` / `values` / `entries` (copies), `entry.setValue`, `asReversed()` of a `MutableList`, `remove()` of the iterator of a set or a map.
- **`ArrayDeque<E>` (P-499, [ADR-0060](adr/0060-ordered-map-and-arraydeque-types.md))** is `*rt.ArrayDeque[E]`, a ring buffer with constant time at both ends, and an `Iterable` with members of its own: `addFirst`, `addLast` / `add`, `add(i, x)`, `removeFirst`(`OrNull`), `removeLast`(`OrNull`), `removeAt`, `remove`, `first`(`OrNull`), `last`(`OrNull`), `[i]`, `indexOf`, `contains`, `addAll`, `+=`, `clear`, `size`, `isEmpty`. The functions of `Iterable` work on it, through its iterator; `==`, `toString` and `hashCode` are those of its elements in order. It is no `MutableList`: a function that wants a `List` gets `toList()`. It has no `removeAll { }` or `sort()`, and changing it while a loop walks it throws nothing (Kotlin: `ConcurrentModificationException`). Goldens `array_deque`, `collection_changing`.
- **Aliasing ([ADR-0004](adr/0004-mutablelist-representation.md)).** A `MutableList` is a reference, as in Kotlin: what a callee, a closure, a property or another variable adds is seen by the owner. A list that is passed to a function taking `MutableList`, assigned to another variable, stored in a property or in another collection is a pointer (`xs := &[]int{}`, `fill(xs)`, `*l = append(*l, 1)`); a local list that only the function itself uses stays a bare slice. Which one a variable is, is the compiler's choice and changes nothing observable. The variable of a `for` loop over a `List<MutableList<T>>` (an array, the values of a `Map<K, MutableList<T>>`, an inlined `forEach { b -> }`) is the element itself, the pointer: `b.size`, `x in b`, `listOf(x) + b`, `b[0]` read it (`len(*b)`), `b.add(x)` changes the list in the outer collection (`*b = append(*b, x)`, P-259).
- A `List` parameter given a `MutableList` receives the slice as it is at the call; a `List` that is *kept* does not follow later `add`s of the list it came from. Keep the `MutableList` for that.
- **Order of maps and sets: no insertion order, decided (Q197, owner decision 2026-12-02: plain Go maps, D14).** A `Map` / `Set` does not remember the order its entries were added in, as it does in Kotlin; declare a `LinkedHashMap` / `LinkedHashSet` where the order matters (P-506, below). Of a `Map` / `Set` two things are ordered, and nothing else is:
  - **Printing** (`println(m)`, `"$m"`, `m.toString()`, a data class holding one) lists the entries by key (numbers by value, strings alphabetically, other keys by their text), so a map always prints the same text.
  - **`keys.sorted()` / `set.sorted()`** give the elements in order as a list (`rt.SortedKeys`; an enum or value class key is ordered by `compareTo`).
  Everything that walks a map or a set is **unspecified and differs between runs** (Go's `range` over a map starts at a random entry): `for ((k, v) in m)`, `for (x in s)`, `for (k in m.keys)`, `m.values`, `m.toList()`, `m.filter { }`, `m.mapValues { }`, `groupBy { }`, `associateBy { }`, `toList()` of a map. A program that needs an order writes `for (k in m.keys.sorted()) { ... m.getValue(k) ... }` or uses a `LinkedHashMap`. `m.keys`, `m.values` and `m.entries` kept in a variable or passed on are **copies** (a new set / list), not views: removing from `m.keys` does not change `m`. A collection function or a loop on them (`m.values.max()`, `m.entries.filter { }`) walks the map itself, without the copy (P-497). `entries`, `Map.forEach` and the entry walks `map`, `mapNotNull`, `flatMap`, `filterNot`, `filterValues`, `any`, `all`, `none`, `count` exist (the lambda takes the `Map.Entry`, `{ (k, v) -> }` destructures it, one `for k, v := range m` loop each, P-305); `toSortedMap()` does not exist. Strings are iterated by code point (`for (c in s)` is `for _, c := range s`, a Go `rune` is a Kotlin `Char`).
- **`LinkedHashMap<K, V>` and `LinkedHashSet<T>` keep insertion order (P-506, [ADR-0060](adr/0060-ordered-map-and-arraydeque-types.md)).** `linkedMapOf(..)`, `LinkedHashMap()` (also with a capacity or a map), `linkedSetOf(..)`, `LinkedHashSet()` (also with a capacity or a collection) are `*rt.LinkedMap[K, V]` / `*rt.LinkedSet[T]`: walks, `keys`, `values`, `entries`, `first()`, `toList()` and the text are in insertion order. A write to an existing key keeps its place; `remove` and a new `put` move it to the end. A nullable key and a key that Kotlin compares by `equals` (a data class, `Pair`, `Double`, list) work too; the Go type is then `*rt.HashMap[K, V]` / `*rt.HashSet[T]` (ADR-0043), which has the same order.
  - **They are no `Map`, `MutableMap`, `Set` or `Collection`** (in Kotlin they are). An implicit conversion, `val m: MutableMap<String, Int> = LinkedHashMap()`, an argument or a result, is a compile error that names the copy: `toMap()`, `toMutableMap()`, `toSet()`, `toMutableSet()`, `toList()`; back with `LinkedHashMap(m)`, `LinkedHashSet(xs)`. The copy to a `Map` or `Set` has no order. A Go function that takes a map gets `toMap()`.
  - **`keys`, `values` and `entries` are live views** (`LinkedKeys<K>`, `LinkedValues<V>`), as in Kotlin and other than for a `Map`: they show later changes, and `m.keys.remove(k)`, `m.values.removeAll { }` and `iterator().remove()` change the map.
  - **The functions of `Map`, `Set` and `Iterable`** work on them (`map`, `forEach`, `getOrPut`, `+=`, `-=`, `joinToString`, ...). `filter`, `filterKeys`, `mapValues`, `mapKeys`, `+` and `-` of a linked map give a plain `Map`, so the order is lost (Kotlin keeps it); to keep it use a destination: `m.filterTo(linkedMapOf()) { }`, `mapValuesTo`, `mapKeysTo`, `associateTo`, `groupByTo`, `toMap(linkedMapOf())`.
  - **`==`** ignores the order, as in Kotlin, also between a linked map and a `Map` or a linked set and a `Set`. Where Kotlin infers the common type of the two (`assertEquals(mapOf(..), linked)`, `listOf(mapOf(..), linked)`, `if (c) mapOf(..) else linked`) there is no Go type for it: a diagnostic says to copy one of them.
  - **A walk that changes its own map** throws nothing and ends (Kotlin: `ConcurrentModificationException`).
  - **JSON:** `encoding/json` writes a linked map as an object in insertion order and a linked set as an array, and reads both back; a key needs a name in JSON (a string, an integer), else `Marshal` returns an error.
  - **Not provided:** `is LinkedHashMap<*, *>` (as for `Map`), a class that extends or delegates one, `removeEldestEntry`, the access-order constructor.
  - A lookup costs about what a Go map costs, a new key about 1.5 times as much, and an entry takes about twice the memory; a walk is faster than one of a Go map (numbers in ADR-0060). With keys compared by `equals`, a lookup is about ten times slower. Goldens `linked_map_order`, `linked_map_operations`, `linked_map_changed`, `linked_map_json`, `linked_map_library`, `linked_map_mismatch`, `linked_map_unsupported`.
- **Differences from Kotlin:** a list that is modified while a `for` loop walks it is not detected (Kotlin throws `ConcurrentModificationException`, Go ranges over the slice header it saw at the start); an out-of-range index is a Go runtime panic (`index out of range`) until exceptions arrive (S4); `setOf(1, 1)` keeps one element as in Kotlin (a constant key written twice is dropped); the last entry of a key wins in a map literal as in Kotlin (P-572): Go's compiler stores the entries with constant keys first, so a constant key after a key that is not constant, with a constant value, is written as `rt.Variable(1)` (`mapOf(k to "x", 1 to "y")` is `map[int]string{k: "x", rt.Variable(1): "y"}`; golden `map_literal_constant_keys`); `Float` / `Double` map keys and set elements (also as a field of a data class key) are not supported (NaN and `-0.0` compare differently in Go).
- **Text of a collection:** `[1, 2]` for a list and a set, `{a=1, b=2}` for a map, as Kotlin prints them; but the order of a set and a map is **not** insertion order (D14): the text lists the entries in the order of their keys (numbers, strings), so one map always prints the same. A nullable collection prints `null` (`println(xs)`, `"$xs"`, a `null` element of a list), see below.
- **`null` alone as an element (P-496).** `listOf(null, null)`, `1 to null`, `Triple(1, "a", null)`, `mapOf("a" to null)` and `runCatching { null }` have the type argument `Nothing?`, which is Go's `any`: `[]any{nil, nil}`. Given where a `List<String?>` or a `Pair<Int, String?>` is expected it is a copy (`rt.WidenList[*string](ns)`), as any other element type is; with the type known at the literal (`val p: Pair<Int, String?> = 1 to null`) nothing is converted. A `Set<Nothing?>` is reported, like every set of nullable elements.
- **Nullable collections (Q199, [ADR-0019](adr/0019-nullable-collections.md)).** `List<T>?`, `Collection<T>?`, `Set<T>?`, `Map<K, V>?` and `MutableList<T>?` are variables, parameters, results, properties, elements and type arguments like any other type; they have the Go type of the non-null collection and **`nil` is `null`** (`MutableList<T>?` is the `*[]T` of the box, nil for null). `xs == null`, `xs != null`, smart casts, `xs?.size`, any collection function through a safe call (`m[k]?.distinct()`, `xs?.map { }`, also of a `MutableList<T>?`, whose box is read: `*_t1`, P-259), `xs ?: emptyList()`, `xs!!`, `x in xs` (after a smart cast), `m?.get(k)`, `==` of two nullable collections (null equals only null, otherwise by elements) work as in Kotlin. **A null one given to `Any` / `Any?` stays null (P-343, Q806):** where a nullable list, array, map or set goes into Go's `any` (a local, a property, an argument, a result, an element of a `List<Any?>` or of a `vararg xs: Any?`, a map value, a lambda or function-reference result, a `Pair` component, a Go `any` parameter) it is `rt.SliceOrNil(xs)` / `rt.MapOrNil(m)`, the nil interface for null (Go would store the nil slice, an `any` that is != nil); both inline and allocate no more than Go's own conversion. A `MutableList<T>?` is `rt.IfaceOrNil[any](p)`, a `ByteArray?` `rt.BytesOrNil(b)`, a widened `List<List<Int>?>` as `List<Any?>` `rt.WidenNilList[any](xs)`. So `val a: Any? = xs` of a null `xs` gives `a == null`, `a ?: d` is `d`, `a as List<Int>?` is `null` and `a as List<Int>` throws `NullPointerException`; a type parameter instantiated by `List<Int>?` reads a nil slice or map as null as well (`x == null`, `x as Any?`, a `T?`). Only a nullable static type converts: a non-null list that is a nil Go slice is an empty list and stays a non-null `any`. Golden `null_collection_into_any`. Every collection a program creates (`emptyList()`, `listOf()`, `mutableListOf()`, `filter { }` with no match, `sorted()` of nothing, `emptyMap()`, and every copy: `toList()`, `copyOf()`, `toTypedArray()`, also of a nil Go slice, P-197, P-204) is a non-nil `[]T{}` / `map[K]V{}`, so an empty collection is never `null`. A **Go** value that is a nil slice or map is `null` where Go writes it into a nullable place itself (`json.Unmarshal` of an absent field into a `List<T>?` gives `null`, a nullable parameter of a Go function or a lambda that Go calls) and an empty collection where the Kotlin type is not nullable (a Go function returning a nil `[]string` as `List<String>` is the empty list). **A non-null Go value stays non-null when it is widened (P-340, Q793):** a Go function result, a Go field or a Go package variable whose binding says `ByteArray`, `List<T>`, `Map<K, V>` (rule 1 of *Nullability of a Go result*: a slice or map is never `null` in a result) and that may reach a nullable place (a `ByteArray?` / `List<T>?` / `Map<K, V>?` variable, property, parameter, result or element, also through a local, a parameter or a property of the non-null type, `!!`, `Any`) is made non-nil where it is read: `val b: ByteArray? = trimSpace(blank)` is `b := rt.OrEmpty(rt.Int8s(bytes.TrimSpace(...)))` (no allocation; a map is `rt.OrEmptyMap(m)`, a new empty map for nil), so `b == null` is `false` and `b!!` is the empty array. A Go slice field that Kotlin holds as a `MutableList` (the address `&cmd.Env`, never `null`) keeps its address, so `cmd.env.add(x)` writes the Go field; read as a list it is `rt.OrEmpty(cmd.Env)` there (`val env: List<String>? = cmd.env`). A read that only uses the value stays the plain Go call: passed to a Go function, iterated by `for`, `size`, an index, `isEmpty()`, `decodeToString()`, printed, copied (`toList()`), kept in a local or given to a function of the program that does no more with it, returned by a private function whose callers do no more. The empty value is not Go's value: a nil Go map read that way is a new empty map, and a write into it does not reach the Go field (a write into the nil map itself panics); a value that went through a nullable place reaches Go as an empty slice, not nil (`marshal` of it is `[]`). Golden `go_nil_slice_into_nullable`. **A map or set that is inserted into is never replaced (P-455):** where the program may add an entry to the value (`m[k] = v`, `put`, `putIfAbsent`, `getOrPut`, `putAll`, `add`, also through a local, `apply` / `also`, or a parameter of a function of the program), it stays Go's own map, so the write into a nil one panics (`assignment to entry in nil map`) and is never lost in a new map; a read of it that goes to a nullable place or a null test (`val q: Map<K, V>? = m`) is the empty map there, as for any Go map (`rt.OrEmptyMap(m)`), while the write still goes to Go's own map and panics. **Reported:** a Go map that may be nil given to a nullable `MutableMap<K, V>?` / `MutableSet<E>?` local or parameter through which it is written (`n!![k] = v`, `n?.put(k, v)`), since the write into a nil one would go into the new map and be lost; keep the type non-null. Not followed: a write through a nullable *property*, through the nullable result of a function, or in a member that is open or of an interface goes into that new map when the Go map is nil. Goldens `go_nil_map_write`, `go_nil_map_write_unsupported`. **The other ways a Go nil enters (P-346, Q799)** follow the same rule, decided by the same uses: a parameter of a method that implements a Go interface method (`io.Writer.write(p)` called with a nil `p`), of a lambda or of a function named by a reference (both may become a Go func value that Go calls), and (P-412, Q903) of an exported function or member of a library (a project without a top-level `fun main`; `public` / `protected`, `internal` too when the project has several packages; Go calls it directly and may pass nil; the `gokt export` wrappers of `@Throws` and `@GoOverloads` change results and fill defaults, they do not look at a nil argument; test `tests/interop/export_nil_prologue`) is made non-nil on entry, `if p == nil { p = []int8{} }` (no allocation), where the body may let it reach a nullable place (a method that only reads `p.size` has no check); a non-null array, list, map or set property of a class whose instances are given to Go (`unmarshal(data, doc)`, also a class with struct tags, and the classes its properties hold) is converted where it is read, as a Go field is, so a JSON `null` decoded into `var names: List<String>` is the empty list also as a `List<String>?`; the elements of a Go `[][]byte` result are non-nil arrays (`rt.Int8sList`); a component of a Go tuple (`scanWords(...)`: `Pair<Int, ByteArray>`, `parseDirent(...).third`) is made non-nil where the tuple is built, the variables of a destructured Go call (`val (n, count, names) = parseDirent(...)`) after the call where their reads need it; the success value of an `fResult` twin is non-nil (`rt.ResultOfSlice`, `rt.ResultOfMap`, `rt.ResultOfBytes`: `globResult(p).getOrNull()` of no match is the empty list); a `MutableList` local that holds a Go slice field (`val env = cmd.env`, `&cmd.Env`) is `rt.OrEmpty(*env)` where it is read as a list that may show the nil. Not covered (Q821): an element of a Go collection other than a `[][]byte` result (`m[k]` of a Go `map[K][]V` whose value for a present key is nil is `null`, Kotlin says empty; an element of a Go `[][]string`; write `m[k] ?: emptyList()` where that matters), a component of the pairs of a Go `iter.Seq2` (`maps.all(m)` of such a map), a `MutableList` Go field kept in a property. Golden `go_nil_slice_callbacks`. **Inside a collection (P-346, Q809)** rt cannot tell a null element from an empty one by the Go value (both are a nil `[]int`), so `==`, `equals`, `hashCode`, `in` / `contains`, `indexOf`, `lastIndexOf` and `contentEquals` of a collection or array whose elements or map values are nullable collections (`List<List<Int>?>`, `Map<String, IntArray?>`, `List<List<List<Int>?>>`) pass the depths that the static types make nullable: `rt.EqualsNulls(xs, ys, 0b10, 0b10)`, `rt.HashCodeNulls(xs, 0b10)`, `rt.ListContainsNulls(xs, x, 0b1, 0)` (bit 0 the value itself, bit 1 its elements, bit 2 theirs), so `listOf(null, listOf(1)).contains(null)` is true, `listOf(null) == listOf(emptyList())` false and a null element hashes as 0, as in Kotlin; a non-null element type keeps the plain forms, in which a nil element (a Go value) is the empty list. A `Pair` / `Triple` component of a nullable collection type is `null` for nil (`Pair<List<Int>?, Int>(null, 1)` prints `(null, 1)`, `==` sees it). `distinct()` / `toSet()` of such a list is reported (a list is no `Set` key). **Generic code (P-405, Q822)** reads a nil slice or map inside a value of a type parameter as `null`, at every depth, as `x == null` of a `T` already did: `==`, `equals`, `hashCode`, `x in xs`, `indexOf`, `lastIndexOf` and `contentEquals` of a `T`, `List<T>`, `Map<K, V>`, `Array<T>` are the `Nulls` forms with `rt.NullsAll` (`fun <T> same(a: T, b: T) = a == b` is `rt.EqualsNulls(a, b, rt.NullsAll, rt.NullsAll)`, a `List<T>` side `rt.NullsAll&^0b1`), so `same<List<Int>?>(null, emptyList())`, `same(listOf<List<Int>?>(null), listOf(emptyList()))` and `DBox<List<Int>?>(null) == DBox(emptyList())` of a `data class DBox<T>` are false as in Kotlin, and `null` hashes as 0. This is right because every collection a program creates is non-nil; a nil Go value that reaches a `T` where its Kotlin type is a non-null collection (an element of a Go `[][]string`, Q821) is `null` there, not empty. A type parameter that no collection can instantiate (`T : Comparable<T>`, `T : Shape`) keeps `rt.Equals`. **The text agrees (P-416, Q1020, Q1021):** templates, `toString()`, `"" + x`, `println`, `joinToString` and the generated `toString` of a data class print a nil slice or map as `null` where the static type makes it nullable and as the empty collection where it does not. `"$x"` of a `T` that may be a collection is `rt.ToStringNull(x)` (`fun <T> show(t: T) = "$t"` with `show<List<Int>?>(null)` prints `null`, `DBox<List<Int>?>(null)` prints `DBox(v=null)`); a collection that nests a non-null collection is `rt.ToStringNulls(v, n)` with the bits of its text (`rt.NullsAll&^0b11` for a `List<List<String>>`: a nil element that Go made, `json.Unmarshal` of `[null, ["x"]]`, prints `[[], [x]]`; a `Map<String, List<String>>` likewise); every other static type keeps `rt.ToString` / `rt.ToStringNull`, whose nil elements are `null`. Below an `Any` or a type parameter the static type is gone: a Go `[][]string` with a nil element held as `Any` or in a `T` (`Box(rows)`) prints that element as `null`, as its generic equality reads it. Goldens `null_collection_elements`, `generic_null_collection_text`. A `T?` whose `T` is a collection needs a nullable type argument as for any value type (`Holder<List<Int>?>`, ADR-0003). **Nullable arrays** (`ByteArray?`, `IntArray?`, `Array<T>?`, P-166) follow the same rule: the Go slice, `nil` is `null`, so `readFileResult(path).getOrNull() ?: return null`, `appendInt(prefix, 7L, 10)` with a `prefix: ByteArray?`, `b?.size`, `b!!`, smart casts and printing (`null`) work; `==` of arrays stays reported (Kotlin compares their identity, use `contentEquals`). An empty `vararg` and `arrayOf(*empty)` are non-nil arrays as well (P-325), so `var a: IntArray? = opts; a!!` of a call without arguments is the empty array, and so is a Go function's nil `[]byte` result stored in a `ByteArray?` (`bytes.TrimSpace` of only spaces, P-340, see above). Golden `nullable_arrays`.
- **A `MutableList` kept as a `List` is a snapshot (Q198).** Where a `MutableList` is stored into a read-only `List` type that outlives the statement (`result.add(chunk)` with `result: MutableList<List<T>>`, `val view: List<Int> = xs`, a `List` property or element set from a `MutableList`), the Go value is the slice as it is at that moment (Q72). Kotlin shares the list: a later `chunk.add(x)` shows through `result`. Here it does not (the `append` changes the header of `chunk` only), and a later `chunk[i] = v` of an existing index shows through only while no `add` has reallocated the backing array, which a program must not rely on. The same holds for `removeAt`, `remove`, `removeAll`, `retainAll` and `clear()`: they move and zero elements in the memory the view reads (a cleared list of strings, classes or other elements with a reference leaves zero values, `null` for a class, in the view; one of numbers, `Boolean`, `Char` or enums leaves the old values; P-477), so take a copy (`toList()`) of a list before it is emptied. A list that is passed on and kept should be finished first, or kept as the `MutableList`. A `List` *parameter* that is only read during the call always sees the current list.
- **Sets, entries, descending sorts (P-24, Q207).** `set.toList()`, `list.toSet()`, `set.toSet()` and `toSet()` of any other `Iterable` or `Collection` (`map.values`, an `Iterable` class, a range written at the call; P-449), `set.filter` / `map` / `forEach` / `any` / `all` / `none` / `count` / `sumOf` and `set.toMutableSet()` are loops that make new, non-nil collections (a set walk is in the random order of a Go map: sort the result); `list.toList()` / `toMutableList()` are one `append([]T{}, xs...)` (P-197, see [Transforms](#transforms-s2-04)). `m.entries` is a **List** of `Map.Entry` (a copy; Kotlin has a Set, but an entry holds any value type and cannot be a Go map key), `m.forEach { (k, v) -> }` / `forEach { e -> }` takes the entry. `sortedDescending()` is `rt.SortedDescendingOrdered` (a Go ordered element) or `rt.SortedDescending` (`Double` / `Float` / a class: stable, NaN first). `List<Double>.sorted()` puts NaN last as Kotlin (`rt.Sorted`). `m.values.toList()` / `m.values.sorted()` work (`Collection` receivers). Also: `isNotEmpty()` of collections and maps, `getOrNull(i)`, `takeWhile`, `filterIndexed`, `maxOf { }` / `minOf { }` (`Int`, `Long`, `Double`, `Float`), and `maxOf(a, b)` / `minOf(a, b)` (`kotlin.comparisons`): for `Int`, `Long`, `Short`, `Byte`, `Double` and `Float` (and the three-argument form of `Int`, `Long`, `Double`, `Float`) Go's builtin `max(a, b)` / `min(a, b)` (P-344, MK-33), with Kotlin's results also for `Double` / `Float` (a NaN operand gives NaN, `maxOf(0.0, -0.0)` is `0.0`, `minOf(0.0, -0.0)` is `-0.0`); any other `Comparable` compares with `compareTo`, the first argument winning a tie. `set.sortedWith(cmp)` and `m.keys.sortedWith(cmp)` (P-258) collect the elements into a new list and sort it stably (elements the comparator calls equal come in the random order of the Go map). Not there: `toSortedMap` (maps stay Go maps, Q197: `m.keys.sorted()` is the ordered walk), `take` / `drop` / `first` / `max` / `sum` on a set (Q208). `subList`, `takeLast` and `dropLast` of a list are in [Transforms](#transforms-s2-04) (P-231).
- **Everyday forms (P-129, Q287, Q434, Q435, Q437).** A top-level `typealias` (`typealias UserId = Int`, `typealias Names = List<String>`, generic ones too) is plain substitution: the Go has no declaration for it and every use is the aliased type (golden `typealias_basic`). `val ms = mutableListOf(1); ms += 2` and `ms -= 1` are `plusAssign` / `minusAssign` of a `MutableList` (`ms = append(ms, 2)`; a `var` of a read-only list keeps `plus`; golden `mutable_list_plus_assign`). `xs.withIndex().map { }`, `.filter { }` and the other list functions on the result work: a list receiver makes the list of `rt.IndexedValue[T]` (`it.index`, `it.value`, `(i, x) ->`; golden `with_index_map`); a `for ((i, x) in xs.withIndex())` loop still makes none. `isType<Int>("x")` (a reified `x is T` inlined with an operand of an unrelated primitive type) is `false` with a warning, not an error (golden `is_type_unrelated`).
- **Function values (P-461).** A function value is equal only to itself (its identity, as in Kotlin): one `val` read twice is one value, two lambdas, or two closures of one lambda with their own captures, are two. `==`, `!=`, `contains`, `in`, `indexOf`, `lastIndexOf`, `remove`, `-` of a list or array of functions, `==` and `hashCode()` of a list, map, `Pair`, `Triple` or generic data class that holds them, and `==` of two `Any` that hold them compare so (`rt.Equals`, `rt.ListContains`), and a nil function of a `(() -> Unit)?` element is `null`. **Reported** where the operand is made for that comparison alone, since Go then makes a value that equals nothing: a bound reference (`listeners.remove(this::onEvent)`, `a == obj::m`; Kotlin compares the receivers, Go makes a new method value each time), an adapted reference (`::f` with a default filled in) and a function used as another function type (`(Int) -> Int` looked up in a `List<(Int) -> Any>`). Keep the value in a `val`: `val h: (Int) -> Unit = this::onEvent; listeners.add(h); listeners.remove(h)`. **Not detected, false in Go:** the same member referenced twice through variables or parameters (`listeners.add(obj::m)` and later `drop(obj::m)` for a `fun drop(h: (Int) -> Unit) = listeners.remove(h)`; `val a: Any = obj::m; val b: Any = obj::m; a == b`), and a function value wrapped into another function type where it is stored (`val wide: List<(Int) -> Any> = listOf(f); val h: (Int) -> Any = f; h in wide`). `==` / `===` written directly between two function-typed operands (also two references to one function, `val a = ::top; a == ::top`, which are one value: Go has no `==` of funcs; `listOf(a).contains(::top)` and `val x: Any = a; x == ::top` compare them), `containsValue` and `assertEquals` of functions, a data class with a function property, and functions as map keys or set elements stay reported. Goldens `function_value_equality`, `function_value_equality_unsupported`.
- **A null function value is null (P-462).** A `(() -> Unit)?` is a nil Go `func`, which an `any` would hold as a value that is != nil: where it goes into an `Any?` (a variable, an argument, a result, an element of a list, map, tuple or `vararg`, `println`, a string template) it is `rt.FuncOrNil(f)`, the nil interface for null, and `rt.IsNil` / `rt.Erase` do the same for a value of a type parameter. The same holds for a property, a lambda or suspend result, a channel, a flow, an exception's property, a Go `any` or `...any` parameter; a named Go func type keeps its name (`rt.FuncOrNil(context.CancelFunc(c))`). `f is Any` is `f != nil`, `f as Any?` is `rt.FuncOrNil(f)`, `f as Any` of null is a `NullPointerException`; any other `is` / `as` of a function value is reported (goldens `null_function_any`, `null_function_any_sites`, `null_function_any_members`, `null_function_any_coroutines`, `null_function_any_go`).
- **Text of a function value (P-462, Q1181).** `println(f)`, `"$f"` and `f.toString()` are `rt.ToString(f)`: the address of its code (`0x4d8140`), `null` for null. The JVM prints a class name with an address (`MainKt$$Lambda/0x...@55f96302`); neither text is stable between builds, so do not compare it.
- **So is a null `Chan`, `Sequence` or `Flow` (P-512).** `Chan<T>?`, `SendChan<T>?`, `RecvChan<T>?` become the nil interface by `rt.IfaceOrNil[any](ch)`, a nullable `Sequence` or `Flow` by `rt.FuncOrNil(s)`; a value of a type parameter is checked by `rt.IsNil` / `rt.Erase` for channels too. `is Any`, `as Any?`, `as? Any` work on these and on `Result?` and `Job?` as on functions. Goldens `nil_chan_in_any`, `nil_chan_in_any_sites`.
- **Keys of a `Map` or a `Set` (P-18, Q11, [ADR-0024](adr/0024-map-keys-data-classes.md)).** `Int`, `Long`, `Short`, `Byte`, unsigned types, `Char`, `Boolean`, `String`, enums and value classes over them are keys as they are. So is a **defined Go integer, string or bool** of a binding (P-540): `mutableMapOf<Month, String>()` is `map[time.Month]string`, and `setOf`, `groupBy`, `associateBy`, `in`, a `Pair` or data class with such a component work as for an `Int` (golden `go_scalar_map_keys`); a Go struct (`Time`, held as a pointer), a Go interface, a defined map, slice or func, a defined float and a type with its own `Equals` method are reported with the reason. A **data class** whose primary constructor properties are all such types (or data classes of that kind) is a key too: `Map<Point, String>` is `map[PointKey]string`, `PointKey` being a struct of the same fields that Go compares by value, as the data class's `equals` does. `m[p]`, `m[p] = v`, `put`, `remove`, `containsKey`, `getOrDefault`, `getValue`, `p in s`, `add`, `setOf(p, q)`, `mapOf(p to 1)`, `toSet()`, `distinct()`, `groupBy { it.point }`, `associateBy`, `associateWith`, `keys`, `values`, `entries`, `for ((k, v) in m)`, `m.filter { }` and printing work; the keys you read back are data class instances (new ones: `===` with the instance you put in is false). A **`Pair` or `Triple`** of such simple components (`Pair<Int, Int>` grid coordinates, a memo table key) is a key too (`map[rt.PairKey[int, int]]V`). A **plain class** (final, no `equals` / `hashCode` of its own) is a key by identity, as in Kotlin. **Every other key is stored by `hashCode` / `equals` (P-25, [ADR-0043](adr/0043-hash-bucket-map.md)):** a `List` (compared by its elements: `Set<List<Int>>`, `groupBy { it.sorted() }`), a class or data class with its own `equals` / `hashCode` or a field the key struct cannot hold (`List`, `Double`, nullable), an open / abstract / sealed class or interface, `Float` / `Double`, a `Pair` / `Triple` with any other component. Such a `Map` / `Set` is `*rt.HashMap[K, V]` / `*rt.HashSet[E]` (buckets by `rt.HashCode`, `rt.Equals` inside) and keeps **insertion order** (the Go-map form does not, Q197: do not depend on either). `m[k]`, `m[k] = v`, `put`, `remove`, `containsKey`, `getOrDefault`, `getValue`, `k in s`, `add`, `size`, `isEmpty`, `clear`, `keys`, `values`, `entries`, the literals, `for` loops, printing, `==` and everything the stdlib writes with them (`groupBy`, `associateBy`, `toSet`, `distinct`, `filter`, `map`, `getOrPut` ...) work; any other operation on such a collection (`sorted()` of a set of `Double`, `plus` of two sets ...) is reported with the list of what works, and a hashed collection **cannot reach generic code over its key type or a Go function** (reported at the call). Still reported: a nullable key, an array, a `Set` / `Map` / `MutableList` as a key. Cost: a lookup goes through `rt.HashCode` / `rt.Equals` (type switches, `reflect` for a list); use an `Int` / `String` key in a hot loop (golden `set_of_lists`, `map_custom_equals`, `hashed_generic_unsupported`). A generic declaration over `Set<T>` / `Map<K, V>` is reported where it uses the type parameter (a type parameter is no key). **A type parameter as key (P-129, Q219):** `fun <T> countDistinct(s: Set<T>)` and `fun <K> keys(m: Map<K, Int>)` compile, the Go type parameter is `comparable` (`func CountDistinct[T comparable](s map[T]struct{})`); a call that instantiates it with a data class or `Pair` (a key struct, not the same Go type as `T`) is reported at the call, not the declaration (golden `generic_set_element`, `generic_keyed_unsupported`). **The same inside a generic class (P-140):** a type parameter of a class that its members use as a map key or set element is `comparable` on the struct and its methods (`type Registry[K comparable] struct`, golden `generic_class_key_comparable`). The element of `contains` / `indexOf` / `in` on a list needs no `comparable` (P-176): over a type parameter they are `rt.ListContains` / `rt.ListIndexOf`, so a data class may instantiate it. **A nullable map lookup in generic code (P-140):** `m[k] ?: d` and `m[k] ?: throw ...` with a type-parameter value type is `rt.LookupOpt(m, k)` (golden `generic_map_lookup_elvis`).

- **P-415 (Q606, Q778, Q610):** `set.sortedBy { }` and `set.sortedByDescending { }` (a `Set` overload, and an `Iterable` overload for any other receiver, as `sortedWith`); `HashMap(initialCapacity)` and `HashSet(initialCapacity)` (a negative one throws, P-484; the capacity is a hint that is ignored: the Go map grows on its own); the destructuring of a `List` (`val (a, b, c) = list`, `component1()` .. `component5()`, an index past the end is the same run-time failure as `list[i]`). Golden `stdlib_gaps_q610`.

### One set of collection functions (P-497)

A collection function has **one body** in the stdlib, an `inline` `for` over an `Iterable<T>` (`stdlib/src/kotlin/collections/Iterables.kt`), and the static type of the receiver decides the
loop ([ADR-0064](adr/0064-one-body-per-collection-function.md)). So what works on a list works on every collection:

| Receiver of `xs.map { }`, `xs.fold(0) { }`, `xs.sortedBy { }`, ... | the loop in Go |
|---|---|
| `List`, `MutableList`, `Color.entries`, `Collection` | `for _, x := range xs`; where the index or the length gives better Go (`first()`, `last()`, `take`, `sorted`, `joinToString`, `subList`) a list has a body of its own |
| `Set`, `MutableSet` | `for x := range s`; a data class key is read back (`it := it.AsValue()`), a hashed set is `for x := range s.All()` |
| `m.keys`, `m.values`, `m.entries` | `for k := range m`, `for _, v := range m`, `for k, v := range m`: the map itself, no copy. An entry that is only read as `it.key` / `it.value` is the two loop variables |
| a range written at the call or a local `val` of one, `xs.indices` | `for i := a; i <= b; i++`, see [ranges](#loops-and-ranges-s1-04) |
| a value of the type `Iterable`, a class that implements it | `Iterator()`, `HasNext()`, `Next()`; a call asks for one new iterator and for no element more than it needs |

- **The functions.** `forEach`, `forEachIndexed`, `onEach`, `map`, `mapIndexed`, `mapNotNull`, `flatMap`, `flatten`, `filter`, `filterIndexed`, `filterNot`, `filterNotNull`, `filterIsInstance`, `take`,
  `takeWhile`, `drop`, `distinct`, `reversed`, `sorted`, `sortedDescending`, `sortedBy`, `sortedByDescending`, `sortedWith`, `partition`, `groupBy`, `associate`, `associateBy`, `associateWith`,
  `chunked`, `windowed`, `zip`, `unzip`, `withIndex`, `fold`, `reduce`, `reduceOrNull`, `sum`, `sumOf`, `average`, `count`, `any`, `all`, `none`, `min` / `max` with `By`, `Of`, `With`, `OfWith` and the
  `OrNull` forms, `first`, `last`, `single`, `firstOrNull`, `lastOrNull`, `find`, `elementAt`, `indexOf`, `lastIndexOf`, `indexOfFirst`, `contains`, `containsAll`, `joinToString`, `plus`, `minus`,
  `union`, `intersect`, `subtract`, `toList`, `toMutableList`, `toSet`, `toMutableSet`; a `Set` and a `Collection` also have `toTypedArray`, `toIntArray`, ...
  Added with P-498: `singleOrNull`, `elementAtOrNull`, `elementAtOrElse`, `findLast`, `indexOfLast`, `firstNotNullOf`(`OrNull`), `minOfOrNull`, `foldIndexed`, `reduceIndexed`(`OrNull`), `runningFold`(`Indexed`),
  `scan`(`Indexed`), `runningReduce`(`Indexed`), `mapIndexedNotNull`, `flatMapIndexed`, `flatMap` with a lambda that gives a `Set` or an `Iterable`, `dropWhile`, `distinctBy`, `requireNoNulls`, `onEachIndexed`,
  `zipWithNext`, `chunked(n) { }`, `windowed(size, step, partialWindows)` with or without a transform, `groupBy` and `associateBy` with a value, `groupByTo`, `associateTo`, `associateByTo`,
  `associateWithTo`, `toMap`, `groupingBy` with `eachCount`, `fold`, `reduce`, `aggregate`, the `...To` forms (`mapTo`, `mapIndexedTo`, `mapNotNullTo`, `filterTo`, `filterNotTo`, `filterIndexedTo`,
  `filterNotNullTo`, `flatMapTo`, `toCollection`; the destination is a `MutableList` or, for most, a `MutableSet`), `toHashSet`, `asIterable`, `plusElement`, `minusElement`, `joinTo` and
  `joinToString` with `limit` / `truncated`. `sum` / `average` take every number type: `Byte` and `Short` add up to an `Int`, a `Float` stays a `Float`, unsigned ones to `UInt` / `ULong`; `sumOf` also `UInt`, `ULong`.
- **A list only** (an index gives better Go; an array through the list it is): `asReversed` (a copy, a `List` cannot change), `getOrElse`, `takeLastWhile`, `dropLastWhile`, `slice`, `foldRight`(`Indexed`),
  `reduceRight`(`Indexed`, `OrNull`), `binarySearch`, `binarySearchBy`, `listIterator`; `listOfNotNull`, `isNullOrEmpty` of a collection or map; `getOrNull` and `zipWithNext` also of an array (`zipWithNext` of an array is no Kotlin function).
- **Differences:** the list a lambda of `chunked` / `windowed` is given is a new one (Kotlin reuses one that is only valid inside the lambda); `slice` out of bounds has Go's index message; `a.equals(b)` of two
  `Double` / `Float` is `rt.EqDouble` / `rt.EqFloat` (NaN equals NaN, `0.0` is not `-0.0`).
- **Fused chains** begin at a `List`, a `Set`, an `Array`, `Color.entries` or an `Int` range; a chain from `m.values`, `m.entries` or an `Iterable` value has one loop per stage.
- **Order.** `first()`, `take(n)`, `chunked`, `withIndex`, `zip` of a set or a map take the elements in the random order of a Go map (D14).
- **A set as an `Iterable` value.** `val it: Iterable<Int> = s`, an argument, a property, a result, `f: () -> Set<Int>` as `() -> Iterable<Int>`: the view `rt.SetIterable(s)`. It sees later changes of the
  set, and prints and compares as a set. A `Set` is still no `Collection` value ([ADR-0004](adr/0004-mutablelist-representation.md)): `fun f(xs: Collection<Int>)` does not take one, take an
  `Iterable` or give it `s.toList()`.
- **Exceptions.** An empty receiver throws what Kotlin throws. The text is `Collection is empty.` for each that is no list (`List is empty.` for a list); Kotlin has no message for `min` / `max` and
  `minOf` / `minBy`.
- **A `Sequence`** has the same functions: the lazy ones are functions of `rt/seq.go`, the terminal ones the loops above over `for x := range seq`, see [Sequences](#sequences-p-06-adr-0023).
- **Not supported:** a receiver whose type is a type parameter bounded by `Collection` or `Iterable` in a function that is not `inline` (`fun <T, C : Collection<T>> f(xs: C) = xs.filter { ... }`; one bounded by a `List` or a `Set` works, golden `bounded_collection_receivers`, and so does the parameter type `Collection<T>` itself); a range written where a function wants an `Iterable` (`f(1..3)`: give it `(1..3).toList()`); a range as a parameter, a property, a `var` or an
  element (above).

Goldens `set_collection_functions`, `map_view_functions`, `range_collection_functions`, `iterable_set_values`, `collection_empty_and_exits`, `collection_functions_initializers`, `bounded_collection_receivers`.

### Transforms (S2-04)

The transforms are `inline` Kotlin over `List<T>` (`stdlib/src/kotlin/collections/Transforms.kt`, `MapTransforms.kt`): each stage is a
plain Go loop, the lambda is inlined (no closure) and the result is a new list.

**Fused chains (P-142, [ADR-0044](adr/0044-collection-chain-fusion.md)).** A chain whose lambdas have no effect and cannot throw is **one loop**:
`books.filter { it.pages > 300 }.map { it.title }` is `result := make([]string, 0, len(books)); for _, it := range books { if it.Pages > 300 { result = append(result, it.Title) } }`,
a terminal makes no list at all (`filter { }.count()` is a counter, `sumOf` a `total +=`, `first`, `any`, `find`, `take(n)` leave the loop with `break`).

- **Stages:** `filter`, `filterNot`, `filterNotNull`, `filterIsInstance<T>()`, `map`, `mapNotNull`, `mapIndexed`, `onEach`, `take(n)`, `takeWhile`,
  `withIndex()` (a counter in the loop; a lambda that takes `index` and `value` apart gets them as two locals, no `IndexedValue` is made, P-143).
  **Terminals:** `count()` / `count { }`, `sum()`, `sumOf`, `fold`, `reduce`, `any`, `all`, `none`, `first()` / `first { }`, `firstOrNull`, `find`,
  `forEach`, `joinToString`, `toList()`, `toSet()`, `associate`, `associateBy`, `associateWith`, `groupBy`. The first receiver may be a `List`, `Set`,
  `Array` or `IntRange` (`(1..10).map { }.filter { }` is a counting loop).
- **The gate.** A lambda is fused when it is local `val`s, `var`s of its own, `if` / `when` statements and assignments to its own `var`s (P-143), and one value made of: reads of locals, parameters, final properties with the default getter
  and Go struct fields; arithmetic (integer `/` and `%` only by a non-zero constant); comparisons, `&&`, `||`, `!`; `==` of primitives, `String`, enums,
  data classes without their own `equals`; string templates; `if` / `when`; `?.`, `?:`, `is`, `as?`; the constructor of a data class or `Pair` (`to`);
  and a few pure stdlib calls (`length`, `isEmpty`, `startsWith`, `uppercase`, `size`, `contains`, `abs` ...). **Anything else keeps one loop per
  stage**, with no warning and exactly the previous output: a call of your own function or a Go function, `println`, `!!`, `as`, indexing, `throw`, an
  assignment to a `var` declared outside the lambda, `return@filter`, an `object` property, a custom getter that is not `inline`. This is what keeps Kotlin's order: `filter` runs on every element before `map`
  runs on any (`f a, f b, m a, m b`, golden `collection_fusion_gate`).
- **Barriers.** `sorted*`, `reversed`, `distinct`, `flatMap`, `chunked`, `windowed` and a stage that fails the gate end a segment;
  the stages before and after it are fused separately (`filter { }.map { }.sorted().map { }` is two loops around `rt.SortedOrdered`). A terminal whose
  lambda fails the gate (`forEach { println(it) }`) runs after the fused stages, over the one list they build.
- **Names and lines.** The loop variable is the lambda's parameter (`it`, `b`); a stage that makes a new value from it names it after the next lambda's
  parameter with a suffix on a clash (`it_1 := it * 2`). `val titles = xs.filter { }.map { }` makes `titles` the list. The `if` of a `filter` maps to
  the `filter` line, the `append` to the `map` line, so a chain written over several lines steps line by line in a debugger.
- **Capacity.** A fused list starts at the most elements it can get, filter or not: `make([]R, 0, len(xs))`, `min(n, len(xs))` for `take(n)`
  (`max(min(n, len(xs)), 0)` when `n` is not a constant), the length of a set or range source; `[]R{}` only when the source has no cheap length.
  One allocation of the final element type: never more bytes than the two loops it replaces, which sized the `map` step by the previous stage (Q489).
- **Inline functions (P-143, ADR-0044 amendment).** The program's own `inline` functions are inlined before the pass, so a call of one in a lambda
  (`filter { isVip(it) }`, an `inline` getter `it.big`, up to three inline functions deep) is judged by its body with the arguments in place, and a
  chain inside an inline function is fused at each call with the caller's lambdas (`selectThen({ it.paid }, { it.id })`; an argument lambda that
  prints keeps one loop per stage). The loop variable keeps the lambda's name (`it`). An inline function of your own used as a stage
  (`orders.keep { }.map { }`) is not a stage: it runs its own loop (only the stdlib's stages are known).
- **Readable shapes (P-143).** `take(n)` appends and then `taken++; if taken == n { break }` (wrapped in `if n > 0 { }` when `n` is not a constant,
  so `take(0)` does not iterate); a lone `find { }` / `firstOrNull { }` is `var first *T; for ... { if ... { first = it; break } }`; `mapNotNull { it }`
  is a nil check without a copy; the loop after a barrier ranges over the barrier's list; a non-constant `joinToString` separator / prefix /
  postfix is evaluated once before the loop.
- **Constructors.** A chain in a class property initializer or an `init` block is fused in the constructor (P-143).
- **Top-level properties (P-144, Q492).** An initializer that needs statements (an inline collection call: a loop, a result list) is a package variable
  with a function literal, `var Doubled = func() []int { ...loop...; return result }()`, like every initializer that is more than an expression. The
  literal is the host of the loop: its temporaries are local to it and a chain in it is fused like one in a function (`val total = xs.filter { }.map { }.sum()`
  is one loop). Go initialises package variables in dependency order, which is Kotlin's declaration order wherever Kotlin's program is valid
  (see top-level properties); a chain with an effect keeps Kotlin's order of effects inside its own initializer.
- Two statements (`val a = xs.filter { }` then `a.map { }`) are not fused, and neither is a chain in a parameter default value (Q488); a `Set`, `Array` or range receiver
  counts only for the first call (later calls are on the `List` it returns).
- A function whose expression body is an inline call of type `Unit` (`fun show(xs: List<Int>) = xs.forEach { println(it) }`) is the Go of the
  block body `{ xs.forEach { println(it) } }` (Q490, P-143).

| Kotlin | Go |
|---|---|
| `forEach { }`, `forEachIndexed { i, x -> }`, `return@forEach` | `for _, x := range xs { }`, `for i := 0; i < n; i++`, `break` out of the body |
| `map`, `mapIndexed`, `filter`, `filterNot`, `filterIsInstance<T>()`, `flatMap`, `flatten`, `onEach { }` (P-142) | a loop into `result := []R{}` (`slices.Grow` first when the size is known) |
| `distinct()` | a loop over a `map[T]struct{}` of the elements seen so far |
| `reversed()`, `take(n)`, `drop(n)`, `takeLast(n)`, `dropLast(n)` (P-231), `plus(x)`, `minus(x)` | a loop copying the elements (`take` / `drop` / `takeLast` / `dropLast` copy, they do not share the backing array); a count beyond the size takes / drops everything |
| `xs.subList(from, to)` (P-231, GK-057) | the full slice expression `xs[from:to:to]` (`(*xs)[from:to:to]` for a boxed `MutableList`): **a view**, no copy, see below |
| `a + b`, `a - b` (`List` or `Set` with an element, `List`, `Set`, `Array` or any other `Iterable`; `Map` with a `Pair` or a `Map`, `Map - key`) (P-63); `+=` / `-=` of an array on a `MutableList` / `MutableSet` | a new collection from loops over both; the array form takes `Array<out T>`, so a `vararg` is one (P-466; a primitive `vararg` is an `IntArray` and, as in Kotlin, one element of a `List<Any>`: write `args.toList()`); `xs + x` still appends one element (`plus(element)`), `xs + ys` is the `plus(elements)` form like Kotlin's `plus(Iterable)`. On a shared key of `Map + Map` the right side wins. A `Set` argument is a `Set` overload, not an `Iterable` (a set is a Go map). `-` and `-=` of a collection or array remove every occurrence, `- x` only the first; on a `MutableList<Any>`, `+=` / `-=` of a collection or array is a compile error (element or elements?): use `addAll` / `removeAll` |
| `sorted()` | `rt.SortedOrdered(xs)` (a sorted copy, never nil; the element type must be a Go ordered type; a class with `compareTo` uses `rt.Sorted`) |
| `sortedBy { }`, `sortedByDescending { }` | `slices.SortStableFunc` on a clone (stable, O(n log n); the receiver is unchanged); the key may be nullable, null is the smallest (P-502, also `sortBy` of a `MutableList` and `sortedBy` of a `Set`, array or sequence) |
| `ms.sort()`, `ms.sortDescending()`, `ms.sortBy { }`, `ms.sortByDescending { }` (a `MutableList`, in place; P-151, GK-012) | `slices.Sort(ms)` for `sort()` (a class with `compareTo`, a `Double` / `Float`: `rt.SortInPlace`, NaN last); `sortDescending`, `sortBy`, `sortByDescending` are `slices.SortStableFunc` on the slice (equal elements keep their order; a `Double` / `Float` element or key compares with `rt.CompareDoubles`, P-402). `sortWith(cmp)` is as before |
| `groupBy { }` | `groups[k] = append(groups[k], x)` over a `map[K][]T` (the group order is the element order) |
| `associateBy { }`, `associateWith { }` | `m[k] = x`, `m[x] = v` over a `map` |
| `chunked(n)`, `windowed(n)` | `slices.Clone(xs[a:b])` per chunk or window |
| `toList()`, `toMutableList()`, `ArrayList(xs)` (a `List` or a `Collection` such as `m.values`; P-197) | `append([]T{}, xs...)`: one clone, no loop (`*l` for a boxed `MutableList`); a `MutableList` that is shared is the box `rt.Ptr(append([]T{}, xs...))`. This is `slices.Clone` without its nil case: the copy of a nil Go slice is `[]`, not `null` |
| `Map.filterKeys { }` | a loop over `for k, v := range m` into a new map |

- **Copy semantics.** Every transform returns a new list (`subList` excepted, below); `take`, `drop`, `takeLast`, `dropLast`, `chunked` and `windowed` copy (`slices.Clone`), so an `add` to a
  result never changes the input. `toList()` / `toMutableList()` / `ArrayList(xs)` are a new backing array too: a change of the copy is not seen by
  the original and the reverse (the elements themselves are shared, as in Kotlin: a list of lists copies the inner lists' references). A copy is
  never nil, even of a nil Go slice that a non-null `List` stands for (ADR-0019): JSON `[]`, `copy == null` is false. `squares.toList<Shape>()`
  converts the elements to the wider type first (`rt.WidenList`).
- **`subList` is a view, `takeLast` / `dropLast` are copies (P-231).** `xs.subList(1, 3)` reads the same memory, as on the JVM: `ms[1] = 20` on a `MutableList` source shows in the sub-list. Its capacity ends at `to` (the third index of `xs[1:3:3]`), so an `append` to it, or to a `MutableList` made from it (`toMutableList()`, `addAll`), always copies first and never writes into the source. Differences from Kotlin: the result is a read-only `List`, also of a `MutableList` (Kotlin's `MutableList.subList` writes through: `ms.subList(0, 2).clear()` does not compile here); after the source is regrown by an `add`, the sub-list keeps the old elements (Kotlin throws `ConcurrentModificationException` on the next read); a bound outside `0..size` is a Go slice-bounds panic, an `IndexOutOfBoundsException`, and `from > to` an `IllegalArgumentException` (P-484); constant bounds that Go would reject when it compiles (`xs.subList(3, 1)`, `xs.subList(-1, 2)`) are bound to locals first, so they fail when the call runs, as in Kotlin. Golden `stdlib_gaps_p231`.
- **Empty input** gives an empty, non-nil list: `[]`.
- **Iteration order.** `groupBy`, `associateBy` and `associateWith` build maps: their keys have Go's random order (D14); print them in a
  fixed key order.
- **Differences from Kotlin:** `sorted()` and `sortedBy { }` need a key that compares with Go
  operators (numbers, `String`, `Char`); a key of a user class that implements `Comparable` is not supported yet. A negative count and a size below 1 throw as in Kotlin
  ([Argument checks of the stdlib](#argument-checks-of-the-stdlib-p-484)).
- `filterNotNull()` and `mapNotNull { }` (S3-09) keep the elements that are not `null`; `List<Int?>` is `[]*int`, the result `[]int`.
- `zip` (with or without a `transform`), `associate`, `partition`, `unzip` and `Map.toList()` (S2-08) build or read `Pair`s, see [Pair, Triple and destructuring](#pair-triple-and-destructuring-s2-08);
  `Map.filter { }`, `mapValues { }` and `mapKeys { }` take a `Map.Entry` lambda (`it.key`, `it.value`, or `{ (k, v) -> }`).
- `Map.toMutableMap()` and `Map.toMap()` (P-161, GK-020) copy the entries into a new map: an inline loop over `mutableMapOf()`, so a nil Go map copies to a usable empty map (`maps.Clone` would give nil).
- **Not in this section:** the other receivers, see [One set of collection functions](#one-set-of-collection-functions-p-497).

### Aggregates and search (S2-05)

Reductions and searches are `inline` Kotlin over `List<T>` (`stdlib/src/kotlin/collections/Aggregates.kt`, `Join.kt`): a loop with a local
accumulator. An early exit (`any`, `all`, `none`, `first(predicate)`, `last(predicate)`, `indexOfFirst`) is a `break` (or a `return` from the
loop), so the scan stops at the deciding element; the test `collection_search` prints the elements it visits.

| Kotlin | Go |
|---|---|
| `fold(init) { acc, x -> }`, `reduce { acc, x -> }` | `acc := init; for _, x := range xs { acc = ... }` (`reduce` starts at `xs[0]`) |
| `sum()` on `Int`, `Long`, `Double` lists | a loop `total += x` with the type of the list (`int`, `int64`, `float64`) |
| `sumOf { }` with an `Int` result | a loop `total += selector(x)`, the selector inlined |
| `average()` on `Int`, `Long`, `Double` lists | a `float64` sum divided by `float64(len(xs))` (`Double`) |
| `count()`, `count { }`, `any()`, `any { }`, `all { }`, `none()`, `none { }` | `len(xs)`, a loop with `found = true; break` |
| `first()`, `last()`, `first { }`, `last { }`, `indexOfFirst { }` | `xs[0]`, `xs[len(xs)-1]`, a loop with a `break` |
| `single()`, `single { }` (P-258) | `len(xs)` checks and `xs[0]`; a loop over the indices that remembers the matching one and stops at a second match |
| `min()`, `max()`, `minBy { }`, `maxBy { }` | a loop comparing with Go operators (`<`, `>`) |
| `joinToString(sep, prefix, postfix)`, `joinToString { transform }` (P-469) | a `List<String>` (not `List<String?>` or `List<CharSequence>`) without `transform` is `strings.Join(xs, sep)`, with `prefix +` / `+ postfix` only when given; every other list, array, `Iterable` or `Sequence` is a loop writing into `joined := new(strings.Builder)` (linear; a fused chain too); the elements as string template parts |

- **`maxBy` / `minBy` of one element (P-631).** They and their `OrNull` forms call the selector for a single element too; Kotlin returns the element without a call. The result is the same: `listOf(1).maxBy { println("sel"); it }` also prints `sel`.
- **Empty collections (S4-08).** `first()`, `last()`, `min()`, `max()`, `minBy`, `maxBy`, `single()` and the predicate forms of `first` / `last` / `single` on an
  empty list (or with no match) throw Kotlin's `NoSuchElementException` with Kotlin's message (`List is empty.`); `reduce` on an empty list throws
  `UnsupportedOperationException` (`Empty collection can't be reduced.`). `single()` of more than one element throws `IllegalArgumentException`
  (`List has more than one element.`), `single { }` with a second match `IllegalArgumentException` (`Collection contains more than one matching element.`), as Kotlin. Both are catchable (`catch (e: NoSuchElementException)`) and uncaught they
  print `Exception in thread "main" NoSuchElementException: List is empty.`. `sum`, `count`, `any`, `all`, `none`, `average` of an empty list are
  the mathematical values (`average` is NaN).
- **Nullable results** (`firstOrNull`, `lastOrNull`, `find`, `minOrNull`, `maxOrNull`, `minByOrNull`, `maxByOrNull`, `reduceOrNull`; S3-09) are the same loops with an empty result of `null` (`nil`, a `*int` for `Int`).
- **NaN and `-0.0` in lists, arrays and sequences of `Double` / `Float` (P-402, P-664, Q497):** the order is `Double.compareTo`'s: NaN is the greatest, `-0.0` is less than `0.0`.
  `sort()`, `sorted()`, `sortedArray()`, `sortBy { }`, `sortedBy { }`, their descending forms and `minBy` / `maxBy` (and the `OrNull` forms) with a `Double` / `Float` key put NaN last
  (first when descending; `maxBy` finds it); `min()` / `max()` / `minOrNull()` / `maxOrNull()` give NaN if any element is NaN (as `minOf` / `maxOf`), and of the two zeros `min()` is
  `-0.0`, `max()` is `0.0`. A sort of the values themselves is Go's `slices.Sort` with the NaNs and zeros put in place after it (`rt.Sorted`, `rt.SortInPlace`), `min()` and `max()` of a
  list or array are `rt.MinFloats` / `rt.MaxFloats`. Goldens `nan_ordering_list`, `order_of_doubles_in_arrays_and_sequences`.
- **`sumOf { }`** has `Int`, `Long` and `Double` overloads; the type of the lambda's result picks one (`@OverloadResolutionByLambdaReturnType`, Q78).
- **Every other receiver (P-214, P-497):** a `Set`, `m.keys` / `m.values` / `m.entries`, `Color.entries`, a range and an `Iterable` have the calls of this section and of
  [Transforms](#transforms-s2-04) too, see [One set of collection functions](#one-set-of-collection-functions-p-497).
- **The element
  type** of `min()` / `max()` must be a Go ordered type (`Int`, `Long`, `Double`, `String`, `Char`) or `Boolean` (false < true, P-496).

### Arrays, numbers, `kotlin.random` (P-503)

**Arrays** have the reading functions of a `List` (`map`, `filter`, `fold`, `first { }`, `sumOf`, `average`, `maxOrNull`, `groupBy`, `zip`, `binarySearch`, `toSet`, `reversed`, `sortedDescending`, `flatten`, ...). An array is a Go slice, so each is the loop of the list function over the same memory (`asList()`, no copy). Functions that give an array: `sortedArray`, `sortedArrayDescending`, `reversedArray`, `sliceArray(a..b)`, `+` (element, array, collection; a new array). In place: `sort`, `sortDescending`, `reverse`, and for an `Array<T>` (not an `Array<out T>`: another Go slice type) `sortWith`, `sortBy`, `sortByDescending`; `sortedArrayWith` gives a sorted copy. `isSorted`, `isSortedDescending`, `isSortedWith`, `isSortedBy`, `isSortedByDescending`, `allEqual`, `allEqualBy` and `contentHashCode()` (the hash of the list of the elements) work on every array (P-610). The `isSorted*` and `allEqual*` functions are on every `Iterable` and `Sequence` too (P-652). As in Kotlin 2.4, `allEqual` and `allEqualBy` need `@OptIn(ExperimentalStdlibApi::class)`, the others do not.

**Infix.** `zip` without a transform, `then` and `thenDescending` of a `Comparator` and `compareTo` of a `Comparable` are `infix` as in Kotlin (`a zip b`, `byName then byAge`, `1 compareTo 2`; P-642). The stdlib declares these once, on the common supertype `ArraySource` of the array classes: an implementation detail, not a type to use in a program.

**Numbers.** `roundToInt` / `roundToLong` round a tie up (`2.5.roundToInt()` is 3, `(-2.5).roundToInt()` is -2), NaN throws `IllegalArgumentException`, a value outside of the range gives the bound of the (64 bit) type. `truncate`, `absoluteValue`, `sign`, `log2`, `log(x, base)`, `cbrt`, `ln1p`, `expm1`, `withSign`, `floorDiv`, `mod`, `countOneBits`, `countTrailingZeroBits`, `countLeadingZeroBits`, `takeHighestOneBit`, `takeLowestOneBit` as in Kotlin; an `Int` has 64 bits, so `(-1).countOneBits()` is 64. `a.equals(b)` of numbers, `Char` and `String` is Kotlin's boxed equality (`0.0.equals(-0.0)` is false, `1.equals(1L)` is false).

**Ranges of `Double`, `Float`, `String` and any `Comparable`** work in `x in a..b`, `x !in a..<b`, `when` branches, `coerceIn(range)` (also of `Int` and `Long` ranges) and as a local `val` that is read with `in`, `start`, `endInclusive`, `isEmpty()` or in text. They are comparisons in Go; a NaN is in no range. As the other ranges they are no values: a parameter, property or `var` of a range type is a compile error.

**Random.** `kotlin.random.Random` is `*rt.Random` on `math/rand/v2`: `Random.nextInt(..)`, `nextLong`, `nextBoolean`, `nextDouble`, `nextFloat`, `nextBytes`, `Random(seed)`; `random()` / `randomOrNull()` of a collection, array, `String` and `Int` / `Long` / `Char` range, `shuffled()`, `shuffle()`. A seeded generator gives the same numbers in every run, but **other numbers than Kotlin/JVM** (Kotlin does not promise its algorithm), and is not safe for goroutines; `Random` itself is.

### Sequences (P-06, [ADR-0023](adr/0023-sequences.md))

`Sequence<T>` is Go's `iter.Seq[T]` (`func(yield func(T) bool)`), so a chain of operators is a chain of function values and `for (x in seq)` is `for x := range seq`. It is lazy as in Kotlin: building a chain runs nothing, each terminal operation pulls the elements through the whole chain one at a time (a side effect in `map` / `onEach` interleaves with the next stage and runs again for the next terminal operation), and `take(n)` ends an infinite source without asking it for an element more. Golden cases: `sequences_basic`, `sequences_lazy`, `sequences_terminal`, `sequences_types`.

```kotlin
val powers = generateSequence(1) { it * 2 }               // an infinite sequence
println(powers.filter { it > 10 }.map { it - 1 }.take(3).toList())   // [15, 31, 63]
for ((i, name) in sequenceOf("a", "b").withIndex()) println("$i $name")   // for i, name := range rt.SeqIndexed(...)
```

- **Sources:** `sequenceOf`, `emptySequence`, `generateSequence(seed) { }`, `generateSequence { }` (consumed once, `IllegalStateException` the second time, as in Kotlin), `generateSequence(seedFunction) { }`, and `asSequence()` of a `List` (a snapshot of the slice), `MutableList` (a view: elements added later are seen), `Array`, `Set` and `Map` (its entries; both in Go's map order, D14), an `Iterable` class, an `Iterator` (P-674: the elements it has not handed out, read as the sequence is walked; once, `IllegalStateException` the second time), and `(a..b)` / `(a until b)` of `Int` and `Long` (a range is no value: write the range in the call).
- **Operators (lazy):** `map`, `mapIndexed`, `mapNotNull`, `filter`, `filterNot`, `filterNotNull`, `onEach`, `take`, `drop`, `takeWhile`, `dropWhile`, `flatMap` (a `Sequence`, `List`, `Set` or `Iterable` result), `flatten`, `distinct`, `zip` (also with a transform), `chunked`, `withIndex` (an `iter.Seq[rt.IndexedValue[T]]` of `rt.SeqWithIndex`; the source of a `for ((i, x) in ...)` written at the loop is the two-value `rt.SeqIndexed`, P-496), `sorted`, `sortedDescending`, `sortedBy`. Also (P-498): `+` (an element, a sequence, a collection), `-` (an element), `plusElement`, `minusElement`, `windowed`, `chunked(n) { }`, `zipWithNext`, `runningFold` / `scan`, `runningReduce`, `distinctBy`, `filterIndexed`, `mapIndexedNotNull`, `filterIsInstance`, `onEachIndexed`, `requireNoNulls`, `sortedByDescending`. A negative `take` / `drop` count and a `chunked` size below 1 throw `IllegalArgumentException` when the operator is called, not when the sequence is iterated. `sorted` collects its source when the sorted sequence is iterated.
- **Terminal operations:** `toList`, `toMutableList`, `toSet`, `forEach`, `forEachIndexed`, `fold`, `reduce`, `count`, `sum` (`Int`, `Long`, `Double`), `average`, `sumOf`, `any`, `all`, `none`, `contains` / `in`, `first`, `firstOrNull`, `find`, `last`, `lastOrNull`, `elementAt`, `elementAtOrNull`, `max`, `min`, `maxOrNull`, `minOrNull`, `joinToString` / `joinTo` (with `limit`), and (P-498) `single`, `singleOrNull`, `findLast`, `indexOf`, `indexOfFirst`, `indexOfLast`, `lastIndexOf`, `elementAtOrElse`, `firstNotNullOf`(`OrNull`), `foldIndexed`, `reduceOrNull`, `minBy` / `maxBy` / `minOf` / `maxOf` (and `OrNull`), `sum` / `average` / `sumOf` of every number type, `groupBy`, `associate`(`By`, `With`, `To`), `partition`, `unzip`, `toMap`, `toMutableSet`, `toHashSet`, `groupingBy`, `toCollection` and the `...To` forms. `first`, `any`, `all`, `none`, `contains`, `find` and `elementAt` stop reading at the answer; `last`, `max`, `min` and `reduce` read the whole sequence.
- **Where the code is:** `map`, `filter`, `take` ... are one call of a generic function of `rt/seq.go` (`rt.SeqTake(rt.SeqMap(xs, func(it int) int {...}), 3)`); `distinct`, `mapNotNull`, `generateSequence`, `sorted` and the terminal operations are inline Kotlin, so they are Go loops and function literals written at the call, like the collection operators.
- **A wider element type (P-511).** A `Sequence<Int>` given where a `Sequence<Any>`, `Sequence<Int?>` or `Sequence<Shape>` (of a `Sequence<Sq>`) is expected, as argument, result, property, assignment, tuple component or function result, is a new lazy sequence that converts each element as it passes (`func(yield func(any) bool) { s(func(x int) bool { return yield(x) }) }`); nothing is read before it is iterated, a consumer that stops early stops the source, the source expression is evaluated once, and a null sequence stays null. Elements that cannot be converted are reported as for a `List` (golden `sequences_widened`).
- **`sequence { yield(x) }`** writes a sequence by hand, see below (P-505).
- **Not provided:** `iterator { }`, `asIterable()` and calling `seq.iterator()` by hand (such an iterator would be a coroutine of Go's `iter.Pull`, and nobody would stop it: an error at the call that names the ways out: `sequence { }` with `for`, `zip` or `toList()`, or a class with `hasNext()` and `next()`), implementing `Sequence` in a class.
- **A difference of push iteration:** a function that stops by asking `hasNext()` on the JVM (`singleOrNull`) may run one more `onEach` action here.

#### `sequence { }` and `yield` (P-505, ADR-0023 and ADR-0029, amendments)

The block is the Go function of the sequence. `yield(v)` hands a value to the consumer and the code behind it runs when the consumer asks for the next one; there is no goroutine, no `iter.Pull` and no `ctx`:

```kotlin
val fib = sequence {
    var a = 0
    var b = 1
    while (true) { yield(a); val next = a + b; a = b; b = next }
}
println(fib.take(7).toList())   // [0, 1, 1, 2, 3, 5, 8]
```

```go
fib := func(yield func(int) bool) {
	a := 0
	b := 1
	for {
		if !yield(a) {
			return
		}
		...
```

| Kotlin | Go |
|---|---|
| `yield(v)` | `if !yield(v) { return }`; at the end of the block `yield(v)` |
| `yieldAll(xs)` of a list, set, range, `Iterable`, `Iterator` or `Sequence` (also an infinite one, or a sequence that the function itself makes for a child: `yieldAll(node.left.walk())`) | the loop over `xs` with the same exit |
| `suspend fun SequenceScope<T>.walk(n: Node?)`, also a member, generic, local, recursive, of an interface or of another package | `func SequenceScope_walk[T any](yield func(T) bool, n *Node) bool`: no `ctx`; false when the consumer has stopped, and the caller returns then: `if !SequenceScope_walk(yield, n.Left) { return false }` |
| `suspend fun SequenceScope<T>.header(..): Int` | `(int, bool)`, the result first: `n, _t1 := SequenceScope_header(yield, ..)` |
| `suspend SequenceScope<T>.(A) -> Unit` as a type (a parameter, a `val`, a list element) | `func(func(T) bool, A) bool`; `sequence(block)` of such a value is `rt.SeqOfBlock(block)` |

- `yield` may be anywhere in the block: in labelled loops and their conditions, in the branches of `if` / `when` / `?:` used as a value, in an argument (the arguments before it are evaluated first), and in the lambda of an inline function (`forEach`, `repeat`, `let`, `map`, `use`, `runCatching`, your own). In a lambda that is not inlined it is Kotlin's own error, and so is another suspend function (`delay(1)`) in the block: `SequenceScope` is `@RestrictsSuspension`. The code of the consumer may suspend: `for (x in seq) { delay(1) }`.
- Each iteration runs the block from its start: a `var` in it starts anew, one around it is shared.
- **A `catch` in the block never sees an exception of the consumer** (as in Kotlin), also in `runCatching` and `use`: the exception passes the block. In Go such a block calls a function `emit` that notes in `away` whether the consumer runs, and the handler starts with `if away { panic(_t1) }`.
- **Unlike on the JVM, `finally` runs when the consumer stops early** (`first()`, `take(n)`, `break`) or throws: Go's rule for iterators and that of `Flow`. `sequence { File(p).use { for (l in it.lines()) yield(l) } }.first()` closes the file. The rest of the block does not run. Kotlin's documentation leaves it open; the JVM skips the `finally`.
- A `yield`, `yieldAll` or helper call **in a `finally`** is an error: the `finally` also runs when the consumer has stopped, and Go panics when `yield` is called then.
- A lambda that takes a `SequenceScope` as a parameter (`suspend (SequenceScope<T>) -> Unit`) is reported: write it as the receiver.
- A helper as the member of a generic supertype whose result is a type parameter keeps the rules of any override (no covariant result, ADR-0003).

Goldens `sequence_builder*`, `sequence_iterator_errors`, `sequences_unsupported`.

### String API (S2-07)

`String` is a Go `string`, UTF-8 (D7). **`length`, `s[i]`, `substring` and `indexOf` count bytes**; `runeCount()`, `runes()` and `for (c in s)`
count code points (`Char` is a Go `rune`, D5), and so does every function that takes a number of characters (`take`, `drop`, `chunked`, `padStart`; ADR-0061). `"héllo".length` is `6` and `"héllo".count()` is `5`. The functions are `@GoIntrinsic`s
(`kotlin/text/Strings.kt`, members in `kotlin/String.kt`), so a call is the Go expression, not a wrapper.

| Kotlin | Go |
|---|---|
| `s.length`, `s.isEmpty()` | `len(s)`, `len(s) == 0` |
| `s[i]` | `strutil.CharAt(s, i)`: the `Char` (code point) that starts at byte index `i` (ASCII fast path, `utf8.DecodeRuneInString`) |
| `s.trim()`, `trimStart()`, `trimEnd()` | `strutil.Trim(s)`, `strutil.TrimStart(s)`, `strutil.TrimEnd(s)` (Kotlin's `isWhitespace` set) |
| `s.split(",")`, `s.lines()` | `strings.Split(s, ",")`, `strutil.Lines(s)` |
| `s.trimIndent()`, `s.trimMargin()`, `trimMargin("#")`, `replaceIndent(x)`, `prependIndent(x)` (P-301) | the Go string constant when the receiver (and the argument) is a constant, else `strutil.TrimIndent(s)`, `strutil.TrimMargin(s, p)`, `strutil.ReplaceIndent`, `strutil.PrependIndent` |
| `s.startsWith(p)`, `s.endsWith(p)`, `s.contains(x)`, `c in s` | `strings.HasPrefix`, `strings.HasSuffix`, `strings.Contains`, `strings.ContainsRune` |
| `s.startsWith(p, from)` (P-257) | `strutil.HasPrefixFrom(s, p, from)`: `from` is a byte index (ADR-0020, `"héllo".startsWith("llo", 3)`); a negative `from` or one past the end is `false`, also for `p == ""`, as Kotlin |
| `s.replace(a, b)` | `strings.ReplaceAll(s, a, b)` |
| `s.substring(a, b)`, `s.substring(a)` | `s[a:b]`, `s[a:]` (bytes) |
| `s.indexOf("x")`, `s.indexOf('c')` | `strings.Index(s, "x")`, `strings.IndexRune(s, 'c')` |
| `s.indexOf(x, from)` (P-114) | `strutil.IndexFrom(s, x, from)` (a negative start is 0, a start past the end finds only `""`, at the end) |
| `s.split(',', ';')`, `s.split("a", "b")` (P-114) | `strutil.SplitAnyRunes(s, []rune{',', ';'})`, `strutil.SplitAny(s, []string{...})`: the first listed delimiter that matches at a place ends the piece; an empty delimiter is ignored |
| `s.trimEnd('.')`, `trimStart('-', '+')` (P-114) | `strings.TrimRight(s, ".")`, `strings.TrimLeft(s, "-+")` |
| `s.trim { p }`, `trimStart { p }`, `trimEnd { p }` (P-437, EV-017) | inline loops over the code points: the bytes of the leading or trailing run of chars for which `p` holds are cut (`text[start:]`, `text[:end]`); each step is `strutil.RuneWidth(text, start)`, 1 for an invalid UTF-8 byte, also in `replaceFirstChar` (P-495) |
| `s.indices` (P-437, EV-017) | `0 until len(s)`: the byte indices, as `length` counts bytes (D7); `for (i in s.indices)` is the index loop `for i := 0; i < len(s); i++` |
| `s.lastIndexOf('c', from)` (P-437, EV-017) | `strutil.LastIndexFrom(s, string('c'), from)`: the last `c` that starts at or before byte `from` (a negative `from` is -1; past the end searches all of `s`) |
| `s.toIntOrNull(16)`, `n.toString(16)` (P-114) | `strutil.ToIntOrNilRadix(s, 16)`, `strutil.FormatRadix(int64(n), 16)`: radix 2..36, else `IllegalArgumentException` |
| `s.toLongOrNull()`, `s.toLongOrNull(16)` (P-231, GK-056) | `strutil.ParseInt64OrNil(s)`, `strutil.ParseInt64OrNilRadix(s, 16)`: the `*int64` box or `nil`; a leading `-` / `+` allowed, `null` beyond the `Long` range; radix 2..36, else `IllegalArgumentException` |
| `s.toULong()`, `s.toULongOrNull()` (P-258) | `strutil.ParseUint64(s)`, `strutil.ParseUint64OrNil(s)` (the `*uint64` box or `nil`): ASCII digits, a leading `+` allowed, `-` and `_` refused, `null` beyond 2^64 - 1; `toULong()` throws `NumberFormatException` with Kotlin's message (`Invalid number format: '-1'`). Kotlin also takes the decimal digits of other scripts, gokotlin does not |
| `s.toInt(8)` (P-181) | `strutil.AtoiRadix(s, 8)`: bad digits throw `NumberFormatException`; two literals fold to the Go constant in that base (`"600".toInt(8)` is `0o600`, `"ff".toInt(16)` is `0xff`; radix 2, 8, 10, 16, ASCII digits, no sign, at most `Int.MAX_VALUE`) |
| `StringBuilder("ab")` (P-114) | `strutil.NewBuilder("ab")` |
| `arr.contains(x)`, `x in arr` (P-114), `arr.indexOf(x)`, `arr.lastIndexOf(x)` (P-176) | as for a list: `slices.Contains(arr, x)`, `slices.Index`, `rt.LastIndex` for `Int` / `String` / enum elements, `rt.ListContains`, `rt.ListIndexOf`, `rt.ListLastIndexOf` (the equality of `==`) for a data class, an interface and the others |
| `xs.maxOfOrNull { }` (P-114) | the `maxOf` loop with `nil` for an empty list |
| `xs.maxOf { it.name }`, `minOf { }` and the `OrNull` forms, of every collection, array, sequence, map and string (P-669) | a loop that compares any `Comparable`: `v > best` for a number or a `String`, `rt.Compare(v, best) > 0` for a class or an enum; the first of equal ones. A `Double` or a `Float` folds with Go's `max` / `min`: NaN if any value is NaN |
| `maxOf(a, b)` to `maxOf(a, b, c, d)` of numbers, `minOf` | `max(a, b, c, d)`; more values or an array (`maxOf(a, *rest)`) are a loop over the slice. Any `Comparable` (`maxOf("a", "b", "c")`), or a comparator (`maxOf(a, b, c, comparator = cmp)`), is compared with `if` (P-669) |
| `compareValuesBy(a, b) { it.name }`, with several selectors (`compareValuesBy(a, b, { it.last }, { it.first })`) or a comparator for the key (P-665) | the first key that differs decides; null is the smallest. Two and three selectors are written out in Go, more are a loop over a slice of functions |
| `xs.sortedWith(cmp)`, `compareBy { }`, `compareByDescending { }`, `.thenBy { }`, `.thenByDescending { }`, `.then(other)`, `.reversed()`, `Comparator<T> { a, b -> }`, `ms.sortWith(cmp)` (P-114, P-129); `naturalOrder()`, `reverseOrder()`, `nullsFirst()`, `nullsLast()` (also with a comparator), `compareBy(a, b, ...)`, `thenDescending`, `String.CASE_INSENSITIVE_ORDER`, `minWith` / `maxWith`, `minOfWith` / `maxOfWith` and their `OrNull` forms on lists, sets, iterables and (element forms) arrays and sequences, `sequence.sortedWith(cmp)` (P-502); `compareBy(cmp) { }`, `compareByDescending(cmp) { }`, `.thenBy(cmp) { }`, `.thenByDescending(cmp) { }`, `maxOf(a, b, cmp)` / `minOf(a, b, cmp)` (also of three) (P-530) | a `Comparator<T>` is the Go interface `rt.Comparator[T]` (method `Compare(a, b T) int`); a lambda given where one is expected, or `Comparator<T> { a, b -> }`, is `rt.ComparatorFunc[T](func(a, b T) int {...})`. A class, `object` or `companion object` can implement it (`companion object : Comparator<Item> { override fun compare(a: Item, b: Item) = ... }`, then `items.sortedWith(Item)`). The selectors of `compareBy` / `thenBy` return a `Comparable<*>?` as in Kotlin (numbers, `String`, `Char`, `Boolean`, enums, classes with `compareTo`), and `compareValues(a, b)` gives -1, 0 or 1 (a class with `compareTo`: its result), null first. A key whose static type after inlining is a non-null integer (also unsigned), `Char` or `String` is compared with `cmp.Compare`, a `Double` or `Float` with `rt.CompareDoubles` (NaN greatest, -0.0 < 0.0), without boxing or allocating (P-468). A key of a class of the program with its own (or an inherited) `compareTo`, value classes too, calls it: `a.CompareTo(b)`; a nullable one goes through `rt.CompareRefs` (`rt.CompareBoxed` for a value class), null first. A non-null enum key is `cmp.Compare` too; two nullable keys of one integer, `Char`, `String` or enum type are `rt.ComparePtrs`, of `Double` / `Float` `rt.CompareFloatPtrs`, null first (P-502). Every other key (`Boolean`, a type parameter, `Comparable<*>`, a generic class, a `when` of mixed types, the keys of `compareBy` with four or more selectors) is compared by `rt.CompareValues`, which throws `ClassCastException` for a class; so does a key typed as an interface or abstract class that only inherits `Comparable<T>` without declaring or overriding `compareTo`, and a nullable key of an interface type. `sortedWith` is `slices.SortStableFunc` on a clone of the list (stable), like `sortedBy`; on a `Set` (`m.keys` too) and any other `Iterable` (`m.values`, an `Iterable` value, a class that implements it; P-258) on a new list of its elements, so a set's elements that compare equal come in Go map order. `sortWith` sorts a `MutableList` in place. `naturalOrder` and the others are inline, so the element type is known. `String.CASE_INSENSITIVE_ORDER` is `rt.CaseInsensitiveOrder`: code point by code point, upper case then lower case (Kotlin/JVM does it by UTF-16 `Char`, so it differs for the letters above U+FFFF, and the difference of lengths counts code points). `maxWith` and `maxOfWith` of an empty collection throw `NoSuchElementException`. Every function that takes a comparator takes a `Comparator<in T>` as Kotlin's: `dogs.sortedWith(byAnimalName)` with a `Comparator<Animal>`. Go generics are invariant, so there the comparator goes through an adapter, `rt.ComparatorFunc[*Dog](func(a, b *Dog) int { return byAnimalName.Compare(a, b) })`; a comparator that is no plain variable is evaluated once (P-530, golden `comparator_variance`) |
| `s.repeat(n)`, `s.isBlank()`, `s.isNotBlank()`, `s.isNotEmpty()` | `strings.Repeat(s, n)`, `strutil.IsBlank(s)`, `strutil.IsNotBlank(s)`, `len(s) != 0`; a negative count of `repeat` throws `IllegalArgumentException` (P-484) |
| `a < b`, `a.compareTo(b)` on `Boolean`; `sorted()`, `max()`, `sortedBy { it.flag }`, `maxOf(a, b)`, `compareBy { it.flag }` (P-496) | false < true: `rt.CompareBools(a, b) < 0`; a sort of the Booleans themselves is `rt.Sorted` / `rt.SortInPlace` (a Go bool has no `<`) |
| `a < b`, `a >= b` on `String`, `sorted()` of Strings | the Go comparison of the strings (UTF-8 byte order = Unicode code point order; it differs from the JVM's UTF-16 order only between a supplementary character and U+E000..U+FFFF: `"\uFFFF" < "\uD83D\uDE00"` is `true` here, `false` on the JVM; by design, P-417). The JVM order by name: `import gokotlin.text.compareToUtf16` / `utf16Comparator` (`a.compareToUtf16(b)` is -1, 0 or 1 as the JVM's `compareTo` sign, `xs.sortedWith(utf16Comparator)`; `rt.CompareUTF16`, a byte compare until the first difference); the code points of a string: `toCodePoints()` and `kotlin.text.unicode` (below) (golden `string_order_utf16_explicit`) |
| `s.utf16Length()`, `s.utf16OffsetOf(index)`, `s.indexOfUtf16Offset(offset)` (P-519, ADR-0061; `import gokotlin.text.*`) | `strutil.UTF16Length(s)`, `strutil.UTF16OffsetOf(s, index)`, `strutil.IndexOfUTF16Offset(s, offset)`: positions of LSP, JavaScript and the JVM. An index or offset inside a character gives its start, one outside the text throws `IndexOutOfBoundsException`; a byte that is not valid UTF-8 is one unit. O(length) |
| `s.graphemes()`, `s.graphemeCount()`, `s.takeGraphemes(n)`, `s.dropGraphemes(n)`, `s.takeLastGraphemes(n)`, `s.dropLastGraphemes(n)` (P-520, ADR-0061 section 4; `import gokotlin.text.*`) | `grapheme.All(s)` (an `iter.Seq[string]`), `grapheme.Count(s)`, `grapheme.Take(s, n)`, ...: what a reader calls a character, a flag, a family emoji, `e` + U+0301 (the extended grapheme clusters of UAX #29, Unicode 17.0, without rules of a language; JVM 25 has the tables of 16.0 in its regex `\X`). Each one is a part of the text, no copy; `joinToString("")` gives the text again. A byte that is not valid UTF-8 is a grapheme of its own with that byte. A negative `n` throws `IllegalArgumentException`. O(bytes visited), the `Last` functions read from the end. The tables are in `rt/grapheme`, about 8 KB, only in programs that call one of these functions ([how to update them](unicode-update.md)). No display width and no normalisation: `import go.github.com.rivo.uniseg.*`, `golang.org/x/text/unicode/norm` |
| `s.graphemeBoundaryBefore(index)`, `s.graphemeBoundaryAfter(index)` (P-520) | `grapheme.BoundaryBefore(s, index)`, `grapheme.BoundaryAfter(s, index)`, byte indexes: where a cursor goes to the left and to the right, `s.removeRange(s.graphemeBoundaryBefore(i), i)` is backspace. Inside a grapheme they give its start and its end; 0 stays 0 and `length` stays `length`; outside `0..length` an `IndexOutOfBoundsException`. Each call finds its place again: it costs the length of a run of flags in front of `index`, so visit a whole text with `graphemes()` |
| `a.compareTo(b)` on `String` | `rt.CompareStrings(a, b)`: the difference of the first differing code points (the JVM value for every pair below U+E000: `"a".compareTo("c")` is -2), else the difference of the lengths in UTF-16 code units (`"ab".compareTo("a")` is 1); the sign is that of `a < b` and `sorted()` also for `"\uFFFF"` and `"\uD83D\uDE00"` (negative; the JVM's value is positive; P-423, golden `string_compareto_value_order`). `compareToUtf16` is the JVM's order |
| `s.toCharArray()` | `[]rune(s)` |
| `s.toCodePoints()`, `cps.concatToString()` of a `List<Char>` or `CharArray` (also `(from, to)`), `String(chars)` (P-517, ADR-0061) | `[]rune(s)`, `string(cps)`: the code point view for algorithms by position (`cps[i]`, `cps.size`, `cps.reversed()`, all in characters); a byte that is not valid UTF-8 is U+FFFD there, so the way back does not restore it. The `codePoints()` of `gokotlin.text` is gone (**Breaking**): `toCodePoints().map { it.code }` |
| `s.uppercase()`, `s.lowercase()` | `strings.ToUpper(s)`, `strings.ToLower(s)` |
| `s.padStart(n, c)`, `s.padEnd(n, c)` | `strutil.PadStart(s, n, c)` (`rt/strutil`); a negative `n` throws `IllegalArgumentException` (P-484) |
| `s.toInt()`, `toLong()`, `toDouble()` | `strutil.Atoi(s)`, `strutil.ParseInt64(s)`, `strutil.ParseFloat(s)`: a bad input panics with a `NumberFormatException` |
| `s.runeCount()`, `s.runes()`, `s.bytes()` | `utf8.RuneCountInString(s)`, `[]rune(s)`, `strutil.Bytes(s)` |
| `s.reversed()`, `s.first()` | inline loops over the code points |
| `s.last()` | `strutil.LastChar(s)` (`utf8.DecodeLastRuneInString`), after the check for an empty string |
| `s.removePrefix(p)`, `s.removeSuffix(x)` (P-62) | `if strings.HasPrefix(s, p) { s[len(p):] } else { s }` (inline) |
| `s.substringBefore(d)`, `substringAfter(d)`, `substringBeforeLast(d)`, `substringAfterLast(d)`, each with a `String` or `Char` delimiter and an optional `missingDelimiterValue` | `strings.Index` / `strings.LastIndex` and a slice (inline) |
| `s.lastIndexOf("x")`, `s.lastIndexOf('c')` | `strings.LastIndex(s, "x")`, `strings.LastIndex(s, string('c'))`; a `String` that is not a constant is `strutil.LastIndex(s, sub)` (P-495): an empty one is found at the start of the last code point (Kotlin's `lastIndex`; -1 in an empty string), so `substringBeforeLast("")` and `substringAfterLast("")` follow |
| `s.lastIndexOf(sub, from)` (P-495) | `strutil.LastIndexFrom(s, sub, from)`: the last `sub` that starts at or before byte `from` (a negative `from` is -1) |
| `s.lastIndexOf('c', from)` (P-437) | `strutil.LastIndexFrom(s, string('c'), from)` |
| `s.take(n)`, `s.drop(n)`, `s.takeLast(n)`, `s.dropLast(n)` (P-516, ADR-0061) | `strutil.Take(s, n)`, `strutil.Drop`, `strutil.TakeLast`, `strutil.DropLast`: the first or last `n` **characters** (code points), never a half one; a byte that is not valid UTF-8 counts as one and stays; a negative `n` throws `IllegalArgumentException` (P-484) |
| `s.chunked(n)`, `s.chunked(n) { }`, `s.windowed(n, step, partialWindows)`, also with a transform (P-516) | `strutil.Chunked(s, n)`, `strutil.Windowed(s, n, step, partial)`: parts of `s` (`n` and `step` count characters, no copy), then `map`; a size or step below 1 throws `IllegalArgumentException`. The transform gets a `String` (Kotlin's gets a `CharSequence`) |
| `s.count()` (P-516) | `utf8.RuneCountInString(s)`: the number of characters; `count() == length` holds for ASCII only |
| `startsWith`, `endsWith`, `contains`, `indexOf`, `lastIndexOf`, `replace`, `replaceFirst`, `equals`, `compareTo`, `contentEquals` with `ignoreCase = true`; `commonPrefixWith`, `commonSuffixWith`, `regionMatches` (P-500) | `strutil.HasPrefixIgnoreCase(s, p)`, `strutil.IndexIgnoreCaseFrom`, `strutil.ReplaceIgnoreCase`, ..., `rt.CompareIgnoreCase`: one code point against one, as Kotlin/JVM compares Chars (`"ß"` and `"SS"` are unequal). `equals(other)` and `contentEquals` are `==`, `replaceFirst` is `strings.Replace(s, a, b, 1)`. `lastIndexOf` with `ignoreCase` takes no start index |
| `s.split(d, limit = n)`, `split(vararg d, ignoreCase, limit)`, `lineSequence()` (P-500) | `strutil.SplitLimit(s, d, n)` (`strings.SplitN`; `0` is all, negative throws), `strutil.SplitWith(s, []string{...}, ignoreCase, n)`; `lines().asSequence()` |
| `s.indexOfAny(chars or strings, from, ignoreCase)` (P-500) | `strutil.IndexOfAny(s, ...)`, a byte index |
| `s.substring(a..b)`, `slice(a..b)`, `slice(listOfIndices)`, `subSequence(a, b)`, `removeRange`, `replaceRange`, `lastIndex` (P-500; byte indexes) | `strutil.Substring(s, a, b+1)`, `SliceRange` (`""` for an empty range), `SliceIndices`, `s[a:b]`, `RemoveRange`, `ReplaceRange`, `len(s) - 1`. A range must be written at the call (`a..b`, `a until b`, `a..<b`; a range is no value) |
| `replaceBefore`, `replaceAfter`, `replaceBeforeLast`, `replaceAfterLast`, `removeSurrounding`, `isNullOrEmpty()`, `isNullOrBlank()` (P-500) | inline, as `substringBefore`; `isNullOrEmpty` smart-casts as in Kotlin |
| `toBoolean()`, `toBooleanStrict()`, `toBooleanStrictOrNull()`, `toByte`, `toShort` (also with a radix), `toUByte`, `toUShort`, `toUInt` and their `OrNull` forms (P-500) | `strutil.EqualIgnoreCase(s, "true")`, `strutil.ParseBoolStrict`, `strutil.ParseInt8(s, 10)`, `ParseUint`, ...: Kotlin's exceptions and messages |
| `s.ifEmpty { }`, `s.ifBlank { }` (P-79) | an `if` on `len(s) == 0` / `strutil.IsBlank(s)`; typed like Kotlin, the result is `R`, a supertype of `String`, so `s.ifEmpty { null }` is a `String?` |
| `list.ifEmpty { }` (P-79) | an `if` on `len(list) == 0`; `R` a supertype of the collection type, so `emptyList<Int>().ifEmpty { listOf(1) }` is a `List<Int>` |
| `s.any { }`, `s.all { }`, `s.none { }`, `s.count { }` | a `for _, c := range s` loop (code points) |
| `s.none()`, `s.orEmpty()` of a `String?` (P-449) | `len(s) == 0`; `""` for nil |
| `s.trim('x', 'y')` | `strings.Trim(s, string([]rune{'x', 'y'}))` (the no-argument `trim()` is the Kotlin whitespace set) |
| `s.startsWith('c')`, `s.endsWith('c')` | `strings.HasPrefix(s, string('c'))`, `strings.HasSuffix(s, string('c'))` |
| `c.isLetter()`, `c.isDigit()`, `c.isLetterOrDigit()`, `c.isUpperCase()`, `c.isLowerCase()`, `c.isWhitespace()`, `c.code` | `unicode.IsLetter(c)`, `unicode.IsDigit(c)`, both, `unicode.IsUpper(c)`, `unicode.IsLower(c)`, `strutil.IsWhitespace(c)` (Kotlin's set), `int(c)` |
| `buildString { append("a"); append(1); appendLine() }` | `b := new(strings.Builder)`, `b.WriteString("a")`, `b.WriteString(strconv.Itoa(1))`, `b.WriteString("\n")`, `b.String()` |
| `StringBuilder()`, `sb.append(x)`, `sb.appendLine(x)`, `sb.toString()` | `new(strings.Builder)`, `sb.WriteString(x)`, `sb.WriteString(x + "\n")`, `sb.String()` (`StringBuilder` is a `*strings.Builder`) |
| `StringBuilder(capacity)`, `appendLine(x)` of every type `append` takes, `append(a, b, c)`, `append(chars)`, `append(s, from, to)`, `appendRange(s or chars, from, to)` (P-501) | `strutil.NewBuilderCapacity(n)`; `sb.WriteString(...)` as for `append`; several values are a loop |
| `sb.insert(i, x)`, `delete(a, b)`, `deleteCharAt(i)`, `replace(a, b, s)` / `setRange`, `reverse()`, `sb[i] = c` / `set` / `setCharAt` (P-501, ADR-0061) | `strutil.Insert(sb, i, x)`, `strutil.Delete`, `DeleteCharAt`, `Replace`, `Reverse`, `SetCharAt`: each writes the new text into the emptied builder (O(length); a text `toString()` gave before stays). Indexes are byte indexes; `insert`, `delete` and `replace` may cut a character, as `substring`. `reverse()` reverses characters. `deleteCharAt(i)` removes the whole character that holds byte `i`; `sb[i] = c` inside a character throws `IllegalArgumentException`. Out of range: `IndexOutOfBoundsException` |
| `sb[i]`, `sb.indexOf(s)`, `lastIndexOf(s)`, `contains`, `substring`, `lastIndex` of a `StringBuilder` (P-501) | the same on `sb.String()` (no copy), `sb.Len() - 1`; any other `String` function is that of `sb.toString()` |
| `c.digitToInt()`, `digitToInt(radix)`, `digitToIntOrNull()`, `n.digitToChar()`, `digitToChar(radix)`, `Char(code)` (P-501) | `strutil.DigitToInt(c)`, ..., `strutil.CharOf(code)`: as JVM Kotlin with its exceptions, also the digits of other scripts and fullwidth letters; `Char(code)` takes 0 .. 0x10FFFF |
| `c.equals(d, ignoreCase = true)`, `c.isISOControl()`, `c.titlecase()`, `titlecaseChar()`, `c + "s"`, `s.mapNotNull { }`, `chars.concatToString()` (P-501) | an inline comparison of the upper and lower cases; `unicode.IsControl`, `unicode.ToTitle`; `string(c) + "s"`; a loop over the code points. `c.equals(d)` without `ignoreCase` is not supported (write `c == d`) |
| `sb.isEmpty()`, `sb.isNotEmpty()`, `sb.clear()`, `sb.setLength(n)` (P-257) | `sb.Len() == 0`, `sb.Len() != 0`, `sb.Reset()`, `strutil.SetLength(sb, n)`: `n` counts bytes (ADR-0020); `0` empties the builder, a smaller `n` keeps the first `n` bytes (a cut inside a multi-byte character keeps its first bytes, as `substring`), a larger one appends `'\u0000'` bytes, a negative one throws `IndexOutOfBoundsException`. `clear()` is a statement like `append` (its result is the builder) |

- **Differences from Kotlin (D7):** `"héllo".length` is 6, `s[1]` is `'é'` (the code point that starts at byte 1, ADR-0020) and `s[2]`, a continuation byte, is U+FFFD; `substring` and `indexOf` count bytes. An index out of range throws `IndexOutOfBoundsException`. Code that counts characters uses `count()`.
- **An index counts bytes, a number of characters counts code points** (ADR-0061). `take`, `drop`, `takeLast`, `dropLast`, `chunked`, `windowed`, `count` and `padStart` / `padEnd` never cut a character; `substring`, `indexOf`, `length` and `setLength` are the byte tools. A byte position given to `take` / `drop` is right on the JVM and for ASCII, and wrong here for other text: write `substring`. A warning says so where the argument is directly `indexOf` (or `lastIndexOf`, `indexOfFirst`, ...), `length` or `lastIndex` of a `String`, also plus or minus a constant: ``take counts characters, `length` counts bytes: use substring(0, n)``; a position that went through a variable is not found.
- `padStart(n, c)` / `padEnd(n, c)` count code points (Q81): `"é".padStart(3, '*')` is `**é`, although `"é".length` is 2.
- `trimIndent()` / `trimMargin(prefix)` / `replaceIndent` / `prependIndent` (P-301) follow Kotlin's `Indent.kt`: a blank first and last line are dropped, the smallest indent of the non-blank lines is removed (a blank middle line only loses up to that much, a line without the margin prefix is kept by `trimMargin`), a blank `marginPrefix` is an `IllegalArgumentException`. A raw literal without templates folds at compile time (the Go is a plain string constant); with templates (`$$"""{ "title": "$${x}" }""".trimIndent()`) the trim runs at run time, as in Kotlin.
- `lines()` splits on `\r\n`, `\n` and `\r` as Kotlin does (`strutil.Lines`).
- **`split("")` keeps Go semantics** (owner decision, 2026-12-08). `s.split("")` is `strings.Split(s, "")`: one piece per UTF-8 character and no leading or trailing empty piece. Kotlin gives `"abc".split("")` as `["", "a", "b", "c", ""]`, with the empty ends. A program that needs Kotlin's result drops the first and the last piece itself.
- `trim`, `trimStart`, `trimEnd`, `isBlank` and `isNotBlank` use Kotlin's `isWhitespace` set (`strutil.IsWhitespace`: the Unicode separators Z*, including the no-break spaces, plus `\t \n \u000B \f \r` and U+001C..U+001F), not Go's `unicode.IsSpace` (which also has U+0085).
- `s.indices`, `length`, `s[i]` and `substring` all count bytes (D7): on a non-ASCII string `"héllo".indices` is `0..5`, six indices, where JVM Kotlin has five chars. `trim`, `trimStart` and `trimEnd` with a predicate test each code point (`Char`), so `trim { it == 'ñ' }` works on a multi-byte character.
- `toInt`, `toLong`, `toDouble` throw `NumberFormatException` (an `IllegalArgumentException`, S4-08) with Kotlin's message (`For input string: "x"`); `"1e400".toDouble()` is `Infinity` and `"1e-400".toDouble()` is `0.0`, as in Kotlin (P-439, no exception); `toIntOrNull()`, `toLongOrNull()` (P-231) and `toDoubleOrNull()` return `null` (only for bad input, the range rule is the same) (a `*int` / `*int64` / `*float64`, S3-09). `first()` / `last()` of an empty string throw `NoSuchElementException` (`Char sequence is empty.`).
  A literal receiver with a constant bound out of range is bound to a local so that it panics at run time instead of failing `go build` (P-77).
- `sb.length` is `sb.Len()`, the number of bytes (like `String.length`, D7; P-335, MK-10). `StringBuilder.append` and `appendLine` are Go statements whose value is the builder: `sb.append(a).append(b)` is the two statements on `sb`, and `val same = sb.append(x)` is `same := sb` after the write (Q82). A call that is not a plain variable (`StringBuilder().append("a")`) first goes into a temporary. A
  `StringBuilder` in a signature needs the `strings` import, which only the constructor registers (Q79). A `StringBuilder` in a string template, `"x$sb"`, is `"x" + sb.String()` (P-318).
- `x.compareTo(y)` called explicitly on numbers is `cmp.Compare(x, y)` (-1, 0, 1; mixed numeric types meet in the wider one), on `Double` / `Float` `rt.CompareDoubles` (Kotlin's total order: NaN is the greatest, -0.0 is less than 0.0), also when it is compared with 0 (`a.compareTo(b) > 0` is `rt.CompareDoubles(a, b) > 0`, P-408; of integers it stays `a > b`), while the operators `a < b`, `a > b` of two `Double`s stay IEEE comparisons as in Kotlin (`nan > 1.0` is false); on `Byte` / `Short` / `Char` of both sides it is the difference of the two as `Int`, as on the JVM. So `override fun compareTo(o: X) = name.compareTo(o.name)` of a `Comparable` class works (P-24, Q205). `===` of two arrays is `rt.SameArray` (the same backing memory and length; two empty arrays may be `===`, Q803; P-335).
- The `String` API is the list above and the character functions below; `toByteArray(charset)` is not provided (`toByteArray()` gives the UTF-8 bytes). `ArrayList<T>` and `HashMap<K, V>` (P-62) are aliases of `MutableList<T>` / `MutableMap<K, V>` with the constructors `ArrayList()`, `ArrayList(capacity)`, `ArrayList(collection)`, `HashMap()` and `HashMap(map)` (a shallow copy, `maps.Clone`; P-335, MK-16), and `arrayListOf(a, b)` is `mutableListOf(a, b)` (P-258). `hashMapOf` is `mutableMapOf`. `LinkedHashMap` and `LinkedHashSet` are types of their own that keep insertion order (P-506, see [Collections](#collections-s2-03)).

- **P-415 (Q610):** `String.replace(oldChar, newChar, ignoreCase = false)` for a `Char` (without `ignoreCase` it is `strings.ReplaceAll` of the one-char strings; with it, a char matches its upper or lower case by `unicode.ToUpper` / `ToLower`); `String.replaceFirstChar { }` with a `Char` or a `CharSequence` result (the first char is replaced, the empty string is unchanged); `String.toList()` (the chars, in order). `Char.uppercaseChar()` and `Char.lowercaseChar()` are Go's `unicode.ToUpper` / `ToLower`; `Char.uppercase()` and `Char.lowercase()` (`String` results, Kotlin's full mapping: `'ß'` is `"SS"`, `'İ'` is `"i\u0307"`, the other SpecialCasing chars are not in yet, the same gap as `String.uppercase()`). Golden `stdlib_gaps_q610`.

#### The characters of a `String` (P-500)

A function that visits the characters walks the code points, as `for (c in s)` does; a function with an index counts bytes.

| Kotlin | Go / meaning |
|---|---|
| `map`, `mapIndexed`, `flatMap`, `forEach*`, `fold*`, `reduce*`, `scan`, `runningFold`, `sumOf`, `max*`, `min*`, `groupBy`, `groupingBy`, `associate*`, `toSet`, `toMutableList`, `toCollection` | the loop of the `Iterable` function over the string, `for _, c := range s`; no list is made |
| `filter`, `filterNot`, `filterIndexed`, `partition`, `onEach`, `takeWhile`, `dropWhile`, `takeLastWhile`, `dropLastWhile` | give a `String` (`partition` two) |
| `first { }`, `firstOrNull`, `find`, `last { }`, `lastOrNull`, `findLast`, `single`, `singleOrNull`, `any()` | as in Kotlin; `last`, `findLast` and `indexOfLast` test from the end |
| `getOrNull(i)`, `getOrElse`, `elementAt*(i)`, `indexOfFirst`, `indexOfLast` | **byte** indexes, as `s[i]` |
| `zip`, `zipWithNext`, `withIndex`, `asSequence`, `asIterable` | over a list of the characters (`toList()`); `withIndex` counts characters |

### Formatting (P-504, ADR-0063)

`"..".format(a, b)` and `String.format("..", a, b)` take a **constant** format (a literal or a `const val`) in Java's syntax, translated at compile time. Numbers are written as on the JVM with `Locale.ROOT` (a decimal point); there is no `Locale` parameter. A format that is known only at run time is a diagnostic: use `go.fmt.sprintf`, whose syntax is Go's.

| You write | Go |
|---|---|
| plain `%s %d %c %b %n %%` | a concatenation, as a string template (`"%d-%s".format(n, s)` is `strconv.Itoa(n) + "-" + s`) |
| `%.2f`, `%e`, `%E` | `rt.FormatFixed(x, 2)`, `rt.FormatExp(x, 6)`: the shortest digits of the number rounded half up as Java does (`1.005` is `1.01`; Go's `fmt` gives `1.00`) |
| widths, flags, `%x %X %o` | one `fmt.Sprintf` whose arguments are `int`, unsigned integers or `string` |
| flag `,` (`%d`, `%f`), `+` of `%f`, `0` of `%f` or `,` | `rt.GroupDigits`, `rt.PlusSign`, `rt.ZeroPad` on the text |

- Flags: `-` and `0` (they need a width) on `%d %x %o %f %e` (`-` also on `%s %c %b`), `+` on `%d %f %e`, `,` on `%d %f`. A precision on `%s %b %f %e`. `%2$s` picks an argument.
- Arguments: `%s` any value (its text as in a string template); `%d` `Int`, `Long`, `Short`, `Byte`; `%x %X %o` the same, not nullable; `%c` `Char` or an integer code point (`IllegalArgumentException` for a number that is none); `%b` `Boolean`; `%f %e` `Double` or `Float`. A nullable argument (other than for `%x %o`) writes `null` as Java does (`%.2f` of null is `nu`).
- Every argument is evaluated once, left to right, before any is written, also an unused or repeated one.
- Differences from the JVM: widths and precisions count code points (ADR-0061), not UTF-16 units; an `Int` has 64 bits, so `%x` of a negative `Int` has 16 digits. A first argument `null` (`"%s".format(null)`) is an argument here, while JVM Kotlin takes it as the `Locale`.
- Diagnostics: a non-constant format, a spread array, a missing argument, an argument of the wrong type, `%g %h %a %t %S %B %C`, the flags `#`, space, `(` and `<`, and every flag combination that Java throws for. Extra arguments are evaluated and ignored, as in Java.

### Regular expressions (P-515, ADR-0062)

`Regex` is Go's `regexp` (package `rt/regex`; a program without `Regex` does not link it). The syntax is RE2. `import go.regexp.*` stays the way to Go's own API.

| Provided | Go |
|---|---|
| `Regex(p)`, `Regex(p, option)`, `Regex(p, setOf(..))`, `p.toRegex(..)`, `Regex.fromLiteral(s)`, `Regex.escape(s)`, `Regex.escapeReplacement(s)` | `regex.Constant(p)` for a constant pattern (compiled at its first use), else `regex.New(p)` |
| `matches`, `containsMatchIn`, `find`, `findAll` (a lazy `Sequence`), `matchEntire`, `replace` (a text or a lambda), `replaceFirst`, `split(.., limit)`, `pattern`, `options` | methods of `*regex.Regex` |
| `s.matches(re)`, `re in s`, `s.replace(re, ..)`, `s.replaceFirst(re, ..)`, `s.split(re, limit)` | functions of `rt/regex` |
| `MatchResult`: `value`, `range`, `groupValues`, `groups[i]`, `groups["name"]`, `destructured` (`component1` to `component10`, `toList()`), `next()` | `*regex.MatchResult` |
| `MatchGroup`: `value`, `range` | `*regex.MatchGroup` |
| `RegexOption.IGNORE_CASE`, `MULTILINE`, `DOT_MATCHES_ALL`, `LITERAL` | flags `i`, `m`, `s`; `QuoteMeta` |

- **Rejected patterns** (a diagnostic for a constant one, `IllegalArgumentException` at run time): lookahead and lookbehind, back references, possessive and atomic groups, `[a-z&&[^b]]` and every class inside a class (also `[[:alpha:]]`), `\v`, `\0..`, `\b{`, `\G \Z \R \X \h \H \V \u \e \c`, the flags `U d u x`. Another error of syntax in a constant pattern is found when the pattern is first used.
- **Ranges count bytes** (ADR-0061): `s.substring(m.range)` is right for every text. `range` is written where it is used (`substring`, `for (i in m.range)`, `x in m.range`, `m.range.first`, `val r = m.range`); `m?.range?.first` too (P-673).
- **Differences from the JVM:** an empty match directly after a match is skipped (`"baac".replace(Regex("a*"), "X")` is `XbXcX`); `.` stops only at `\n`, `$` matches only at the very end (with `MULTILINE` before `\n`); `\s` is without U+000B; `IGNORE_CASE` and `(?i)` are Unicode; `Regex.escape` gives Go's form (`a\.b`, not `\Qa.b\E`); `matchEntire(..)?.next()` is `null`.
- A broken UTF-8 byte is one character for `.`; the texts of matches and replacements keep the byte.
- Not provided: `find(input, startIndex)`, `findAll(input, startIndex)`, `matchAt`, `matchesAt` (diagnostics), `splitToSequence`, the options `COMMENTS`, `UNIX_LINES`, `CANON_EQ`, `RegexOption.name` / `entries`, `==` of two `MatchGroup`, a data class property of type `MatchGroup`.

### `kotlin.text.unicode` (P-518, ADR-0061)

The names of Kotlin 2.5 whose meaning survives. They are experimental as there (`@OptIn(ExperimentalUnicodeApi::class)`). A `Char` is a whole code point here, so `CodePoint` is `typealias CodePoint = Char`: the type system does not tell the two apart. An index is a byte index.

| Name | Go |
|---|---|
| `CodePoint(code)`, `n.toCodePoint()`, `c.toCodePoint()` | `strutil.CharOf(n)` (`IllegalArgumentException` outside 0..0x10FFFF), `c` |
| `CodePointRange` (`a..b`, used where it is written, P-440) | a `CharRange` |
| `s.codePointAt(i)`, `s.codePointBefore(i)` | `strutil.CharAt`, `strutil.CodePointBefore`; a broken byte or an index inside a character is U+FFFD |
| `s.codePointCount()`, `(from)`, `(from, to)` | `utf8.RuneCountInString`, `strutil.CodePointCount` |
| `s.offsetByCodePoints(i, n)` | `strutil.OffsetByCodePoints` (`IndexOutOfBoundsException`) |
| `s.asCodePointSequence()`, `s.forEachCodePoint { }` | a `range` over the string |
| `c.lowercaseCodePoint()`, `uppercaseCodePoint()` | `unicode.ToLower`, `ToUpper` |
| `sb.appendCodePoint(c)`, `insertCodePointAt(i, c)`, `setCodePointAt(i, c)`, `deleteCodePointAt(i)` | as `append`, `insert`, `set`, `deleteCharAt` |

Left out, so that they are a compile error and not wrong: `CodePoint.size`, `isBasic`, `isSupplementary`, `toSurrogatePair`, `fromSurrogatePair`. **Breaking:** `codePointAt` (which gave an `Int`) and `codePointCount` moved here from `gokotlin.text`.

### Argument checks of the stdlib (P-484)

A stdlib function throws for an argument outside its contract what JVM Kotlin throws, with its message ([ADR-0059](adr/0059-kotlin-contract-where-go-has-no-rule.md): Go has no
rule of its own here). The check is one call of `rt` (`rt.CheckElementCount(n)`) before the function does anything; a constant argument inside the contract gets none.

| Call | Throws `IllegalArgumentException` for |
|---|---|
| `take`, `drop`, `takeLast`, `dropLast` of a list, array or `String` (also in a fused chain) | a negative count |
| `chunked(n)`, `windowed(n)` (of a list or a `String`) | `n < 1` (or `step < 1`) |
| `repeat`, `padStart`, `padEnd` | a negative count or length |
| `List(n) { }`, `MutableList(n) { }`, `ArrayList(n)`, `HashSet(n)`, `HashMap(n)` | a negative size or capacity |
| `subList`, `copyOfRange`, `decodeToString(from, to)`, `fill(x, from, to)` | bounds in the wrong order (`from > to`) |

A bound outside the receiver (`subList`, `copyOfRange`, `substring`, `slice`, `get`, ...) is an `IndexOutOfBoundsException`, for `fill` too, which tests the whole range before it
writes an element. `toDouble()`, `toFloat()` and their `OrNull` forms have the syntax of Java's `Double.parseDouble`: blanks around the number and a suffix `f`, `F`, `d`, `D` are
allowed, the only words are `NaN` and `Infinity` in this spelling, there are no underscores.

Differences from JVM Kotlin:

- `Int` is 64 bit (D1), so `1e30.toInt()` is `Long.MAX_VALUE`; string offsets and counts are bytes ([ADR-0020](adr/0020-string-index-char.md)), `padStart` / `padEnd` count code points.
- A panic of Go that already has the right exception class keeps Go's message (`index out of range [-1]`, `slice bounds out of range [4:3]`).
- `IntArray(-1)`, `Array(-1) { }`, `arrayOfNulls(-1)`, `copyOf(-1)` throw `IllegalArgumentException` (`makeslice: len out of range`); the JVM throws `NegativeArraySizeException`, which the dialect does not have.
- `toInt`, `toLong` and `toULong` read ASCII digits only (Go's `strconv`); Kotlin also reads the decimal digits of other scripts.
- `max()`, `min()`, `maxOf`, `maxBy` of an empty collection have a message (Kotlin: none), `first()` / `last()` of an empty array say `List is empty.`.

### `kotlin.math` (S2-10)

`import kotlin.math.*` (or the names) gives the functions of Go's `math` (`stdlib/src/kotlin/math/`). A Double function is the `math` call,
`PI` and `E` are `math.Pi` and `math.E`, and the Int / Long `min` / `max` are the Go builtins.

| Kotlin | Go |
|---|---|
| `sqrt(x)`, `floor(x)`, `ceil(x)`, `sin`, `cos`, `tan`, `atan2(y, x)`, `exp(x)`, `hypot(x, y)` | `math.Sqrt(x)`, `math.Floor(x)`, `math.Ceil(x)`, `math.Sin(x)`, `math.Cos(x)`, `math.Tan(x)`, `math.Atan2(y, x)`, `math.Exp(x)`, `math.Hypot(x, y)` |
| `ln(x)`, `log10(x)` | `math.Log(x)`, `math.Log10(x)` |
| `asin(x)`, `acos(x)`, `atan(x)`, `sinh(x)`, `cosh(x)`, `tanh(x)`, `asinh(x)`, `acosh(x)`, `atanh(x)` (`Double` and `Float`, P-477) | `math.Asin(x)` and so on; a `Float` as `float32(math.Asin(float64(x)))` |
| `abs`, `sqrt`, `floor`, `ceil`, `round`, `sin`, `cos`, `tan`, `atan2`, `exp`, `ln`, `log10`, `hypot`, `x.pow(y)`, `x.pow(n)` on `Float` (P-437, EV-015) | the same `math` call on `float64(x)`, converted back: `float32(math.Sqrt(float64(x)))`; `abs` is `float32(math.Abs(float64(x)))`, `sign(x)` is the inline `if` (`1.0F`, `-1.0F`, or `x`), `min` / `max` are the Go builtins |
| `x.pow(y)` (Double), `x.pow(n)` (Int `n`) | `math.Pow(x, y)`, `math.Pow(x, float64(n))` |
| `round(x)` | `math.RoundToEven(x)` (a tie goes to the even neighbour, as in Kotlin: `round(2.5) == 2.0`, `round(3.5) == 4.0`) |
| `abs(x)` (Double) | `math.Abs(x)` |
| `abs(x)` (Int, Long) | `if x < 0 { _t = -x } else { _t = x }` (the inline body) |
| `sign(x)` | an inline `if`: `1.0`, `-1.0`, or `x` itself (NaN, `-0.0`, `0.0`) |
| `min(a, b)`, `max(a, b)` on Int, Long, Double | `min(a, b)`, `max(a, b)` (Go builtins) |
| `PI`, `E` | `math.Pi`, `math.E` |
| `x.isNaN()`, `x.isInfinite()`, `x.isFinite()` (Double, Float) | `math.IsNaN(x)`, `math.IsInf(x, 0)`, `!math.IsNaN(x) && !math.IsInf(x, 0)` |
| `x.coerceIn(a, b)`, `coerceAtLeast`, `coerceAtMost` (Int, Long, Double, and any `Comparable`: `String`, a class of the program) | inline `if`s (`kotlin.ranges`); a `Comparable` that is a class compares with `rt.Compare`. `coerceIn` checks its limits first: `rt.CheckRange(a, b)` (`rt.CheckRangeOf` for any `Comparable`), no line for two constant limits in the right order |

- **Rounding.** `round` is half to even (Kotlin's `Math.rint`), not `math.Round` (half away from zero). `round(-0.5)` is `-0.0`.
- **The last digit.** Go's `math` is another library than the JVM's: `sin`, `cos`, `tan`, `acos`, `atan2`, `exp`, `ln`, `pow`, `hypot` and the like may differ from Kotlin/JVM in the last digit (a relative difference around 4e-16; `sqrt` is the same). Kotlin does not promise those digits; compare such results with a tolerance.
- **Edge values.** `abs` of the smallest `Int` / `Long` is the smallest again (two's complement, as in Kotlin). `min` / `max` with a NaN
  operand give NaN and `-0.0` is less than `0.0` (Go builtins and Kotlin agree here).
- **Not yet:** `Int.pow`, `BigInteger` / `BigDecimal`, and the
  bit operations beyond `shl` / `shr`.
- **Empty range** (P-474). `coerceIn(min, max)` with `min > max` throws `IllegalArgumentException` as in Kotlin (`Cannot coerce value to an empty range: maximum 3 is less than minimum 5.`); watch for `i.coerceIn(0, list.size - 1)` of an empty list (`coerceAtLeast(0).coerceAtMost(n)` never throws). A NaN limit of a `Double` is above nothing: no exception.
- `isNaN()`, `isInfinite()` and `isFinite()` are members of `Double` and `Float` (`Primitives.kt`, Q84).

### Preconditions (S2-09)

`require`, `requireNotNull`, `check`, `checkNotNull`, `error` and `TODO` are inline functions (`stdlib/src/kotlin/Preconditions.kt`). The
failure is a `throw` at the call site, so it is caught by `catch` and an uncaught one shows the `.kt` line of the call.

| Kotlin | Fails with | Message |
|---|---|---|
| `require(cond)` / `require(cond) { msg }` | `IllegalArgumentException` | `Failed requirement.` / the text of `msg` |
| `requireNotNull(x)` / `requireNotNull(x) { msg }` | `IllegalArgumentException` | `Required value was null.` / `msg` |
| `check(cond)` / `check(cond) { msg }` | `IllegalStateException` | `Check failed.` / `msg` |
| `checkNotNull(x)` / `checkNotNull(x) { msg }` | `IllegalStateException` | `Required value was null.` / `msg` |
| `error(msg)` | `IllegalStateException` | `msg` (type `Nothing`) |
| `TODO()` / `TODO(reason)` | `NotImplementedError` (an `Error`) | `An operation is not implemented.` / `An operation is not implemented: reason` |

- The lazy message (`{ ... }`) is evaluated only on failure, and it is inlined: no closure is made for it.
- `error(...)` and `TODO(...)` have type `Nothing`: `val s: String = error("boom")` and `if (c) x else TODO()` are valid; the code after the
  failure is not emitted (Go's vet reports no unreachable code).
- An operand of type `Nothing` ends the expression around it (P-496): `store(key(), fail("x"))` runs `Key()`, then `Fail("x")`; the call of `store` is not generated, as it never runs. The same for an element of a list literal, a template, a condition and the block of `runCatching { error("x") }`, whose result is a `Result<Nothing>` (`rt.Result[struct{}]`) with all operations of `Result`. An enum entry with such an argument (`B(fail("x"))`) is reported.
- A call of your own function that returns `Nothing` (`fun fail(m: String): Nothing = throw ConfigException(m)`) ends the path as well. Go does not know that it
  never returns, so where the path ends a function with a result, the call is followed by `panic(rt.Unreachable())`: last in the body, and in the branch of a
  `when` / `if` / `select` that ends it (`fun bool(v: String): Boolean = when (v) { "true" -> true; "false" -> false; else -> fail(v) }` is a `switch` whose
  `default` is `Fail(..)` and the panic; P-256, golden `nothing_when_branch`).
- `require(x != null)`, `check(x != null)`, `requireNotNull(x)` and `checkNotNull(x)` smart cast `x` afterwards: the stdlib declares them with `contract { returns() implies ... }` (`stdlib/src/kotlin/contracts/Contracts.kt`, Q138); a discarded `requireNotNull(x)` is a statement (Q137). Not yet: `assert`, `callsInPlace` contracts.

### `@GoIntrinsic` (S2-06)

A stdlib function without a body is mapped onto Go by `@GoIntrinsic("template")` (`stdlib/README.md#goIntrinsic`). It is stdlib-internal, not a user API: Go libraries are called through the bindings of S5. The call becomes the Go expression of the template, with the import added once per file; no wrapper function exists in the output.

## Stage S3 · Classes and types

### Classes (S3-01)

A final class is a Go struct; a reference to it is a pointer `*T`, a nullable one is the same pointer with `nil` as `null` (D11). A class is
never copied: construct it and pass the `*T`.

```kotlin
class Point(val x: Int, var y: Int) { fun len() = x + y }
```
```go
type Point struct {
	X int
	Y int
}

func NewPoint(x int, y int) *Point { return &Point{X: x, Y: y} }
func (p *Point) Len() int          { return p.X + p.Y }
```

| Kotlin | Go |
|---|---|
| constructor | a function `NewX(...) *X` that allocates `&X{}`, then runs the property initialisers and `init` blocks **in declaration order**, then the constructor body. Constants and parameters are in the struct literal, also behind an initialiser that calls something, where nothing before them could see the field; a constant that is Go's zero value is left out: `class P(val id: Int) { val made = now(); var hits = 0; var on = true }` is `p := &P{Id: id, On: true}; p.Made = Now()` (P-542). After an initialiser that hands `this` on, and in an open class, every store stays a statement |
| `private` / `internal` constructor, or a class that is not public | `newX` (unexported) |
| secondary constructor `constructor(...) : this(...)` | its own function; it calls the other constructor function, then runs its body |
| several constructors | every one is numbered, no matter which is primary: by its parameter count when no other constructor has as many (`NewRect_2` for `(w, h)`, `NewRect_3`), by its parameter types when several have the same count (`NewRect_Int`, `NewRect_String`) (golden `classes_ctor`) |
| `val x` / `var x` | field `X` (exported by D22), `private` / `internal` `x`; a default accessor is no method: `p.x` is `p.X`, `p.x = v` is `p.X = v`, `p.x++` is `p.X++` |
| property with a custom getter / setter | methods `X()` and `SetX(v)`; the backing field (`field`) is the unexported `x` (`x_` when a member of the struct, of a struct it embeds or of a subclass in the package is called `x` in Go, P-410); a property without `field` has no Go field |
| member function | method with a pointer receiver named like the first letter of the class (`p`); the receiver gives way to a parameter of that name (see [Names](#names-s1-10)) |
| `private` / `internal` member | unexported (`hidden()`, `x`) |
| `protected` member | unexported in a project of one Kotlin package (`label()`, `name_`); **exported** in a project of several (`Label()`, `Name()` / `SetName(v)`, P-328), so a subclass in another package can call and override it, as Go allows only for an exported name. `gokt api-dump` marks it `// protected`. A `protected` constructor stays `newX`: a subclass of another package runs it through `InitX` |
| property and function of one name in a class | the property keeps the Go name, the function gets `_2` (fields and methods share one namespace; P-163: `val config` + `fun config(block)` is the field `Config` and the method `Config_2`, whatever the order); overloaded methods are mangled (`Put_Int`, `Put_String`) |
| `lateinit var x: T` (member) | the field `x` (`x_` on a clash, as above), the getter `X()` and the setter `SetX(v)`; a read before the first write throws `UninitializedPropertyAccessException` (`lateinit property x has not been initialized`, via `rt.LateinitFailed`), also when nothing uses the value (a statement `x`, P-666). Unset is `x == nil` for a final class of the program (`*T`), else the flag field `xSet` (a `String`, a list or an interface has no value that means unset) |
| `::x.isInitialized`, `this::x.isInitialized` | `c.xSet` / `c.x != nil` |
| `p.toString()`, `p.hashCode()` of a class without an override | `rt.ToString(p)` (`Plain@1b6d3586`: the Kotlin simple class name, `@`, the hex of the identity hash) and `rt.HashCode(p)` (the identity hash: it differs per run, as Kotlin's does, and is the same for one object). The name of an open class, an object, a nested class or a lifted local class is not its Go struct name (`AnimalBase`, `counter`, `BoxItem`, `tableCase`): the generated `func init() { rt.RegisterClassName(new(AnimalBase), "Animal") }` tells `rt`, only for such a class that has no `toString` of its own (P-21, Q194). A nested class prints `Item`, not the JVM's `Box$Item`, and no package prefix; a generic class and an anonymous object print their Go name without the type arguments |
| `lateinit var x: T` at top level, or a local `lateinit var x: T` | the holder `var x rt.Lateinit[T]`; a read is `x.Get("x")` (throws `UninitializedPropertyAccessException` when unset), a write `x.Set(v)`, `::x.isInitialized` of a top-level property `x.IsSet()` (Kotlin has no `isInitialized` for a local variable). A top-level one is exported like any property (P-21, Q193) |
| `a == b`, `a === b` of two references of one class, `p == null` | `a == b` (pointer identity: no `equals` is generated), `p == nil` |
| `p.toString()`, `equals`, `hashCode`, `println(p)` | no `String()` / `Equals` is generated unless the class declares them (S3-12); `toString` / `hashCode` of a class without an override are `rt.ToString(p)` / `rt.HashCode(p)` (see above), `equals` is identity |

- Not yet: `inner` classes (a nested class is supported, see below), delegated properties other than `by lazy` (S3-16). Each is reported as `unsupported: ...` with the ticket. `data` (S3-02), `object` / `companion` (S3-03) and `value` (S3-14) are supported.
- **Nested classes (P-15, ADR-0015).** A class, data class, enum, interface or object declared inside a class, interface or object (not `inner`, not inside a companion object) is an ordinary Go type whose name is the outer chain joined: `Lookup.Found` is `LookupFound` (`NewLookupFound`), a nested object `Shape.Unit` is the type `shapeUnit` with the value `ShapeUnit`. Refer to it as `Lookup.Found` in Kotlin, from any package. On a clash with a top-level name (`BoxItem` next to `Box.Item`) the top-level class keeps its name and the nested one becomes `BoxItem_2` (`NewBoxItem_2`). `toString` prints the simple Kotlin name (`Failed(reason=x)`). An `inner class` is `unsupported` (it needs an outer reference).
- Nullable references: see [Nullability](#nullability-s3-09).
- Property initialisers and `init` blocks of a class without a primary constructor are copied into every constructor that does not delegate with `this(...)`.

### Interfaces (S3-05)

An interface is a Go interface with the same name; a value of its type is a Go interface value, and `null` is `nil` (nullable or not, the Go
type is the same). A class implements an interface by having its methods (Go is structural), so a class only lists the interface in Kotlin. Every interface also has an
empty **marker method** that only its implementers have (P-354, Q834): `IsShape_()` (exported when the interface is; `isShape()` for a private one and for a
sealed interface), so that `x is Shape`, `x as Shape`, `x as? Shape` and `when (x) { is Shape -> }` answer as in Kotlin, which is nominal. Without it Go's
type assertion would also accept any other type with the same Go methods: a class that implements another interface with identical members, a class that
merely has the method, an object of `BufWriter` for `interface Deep : BufWriter` (no members of its own), a Go `*strings.Builder` for `interface S : fmt.Stringer`.

```kotlin
interface Shape { val name: String; fun area(): Double; fun describe() = name + " area=" + area() }
class Circle(val r: Double) : Shape { override val name = "circle"; override fun area() = 3.0 * r * r }
```
```go
type Shape interface {
	IsShape_()
	Name() string
	Area() float64
	Describe() string
}

func shape_describe(self Shape) string { return self.Name() + " area=" + rt.FormatDouble(self.Area()) }

func (c *Circle) Describe() string { return shape_describe(c) } // forwarding method, generated

func (c *Circle) IsShape_() {} // the marker, generated
```

| Kotlin | Go |
|---|---|
| `interface A : B` | `type A interface { IsA_(); ...own methods; B }` (embedding; a value of A has the markers of A and B) |
| `x is A`, `x as A`, `x as? A`, `is A` in a `when` | a type assertion (`rt.Is[A](x)`, `rt.As[A](x, "A")`, `rt.AsOrNil[A](x)`, a type switch case): the marker `IsA_()` makes it nominal. Every class, object, enum, value class, companion object, anonymous object and `fun interface` func type that implements A, directly or through a superinterface or a superclass, has the marker (a subclass gets it from its superclass's struct); a user member named like a marker is renamed (`IsA_2`) |
| abstract and default members | all are methods of the Go interface; `private` members with a body are only the package function |
| default method body | unexported package function `<interface>_<method>(self I, ...)`: other members are reached through `self` (virtual) |
| class that does not override a default member | a forwarding method that calls the package function; a class that overrides keeps its own body and gets no forwarder |
| `val x: T` / `var x: T` in an interface | method `X() T` (and `SetX(v T)`) |
| `override val x` / `override var x` in a class | the backing field is `x` (`x_` when the superclass's struct has a field `x` already) and the accessors are real methods `X()` / `SetX(v)`, so the class satisfies the interface; a read through the class is `c.X()` too |
| `fun interface Check { fun ok(x: Int): Boolean }` | an ordinary Go interface and the func type `type checkFunc func(x int) bool` with the method `func (f checkFunc) Ok(x int) bool { return f(x) }` (generic ones: `transformFunc[T, R any]`) |
| `Check { it > 0 }`, a lambda or a function value given where a `fun interface` is expected | the conversion `checkFunc(func(it int) bool { return it > 0 })` (P-09, Q87). The `fun interface` may have default members and superinterfaces of the program (P-21, Q193): the func type implements the whole method set, the abstract method by calling the func value and every default member (own or inherited) as a forwarder to the package function of its body (`func (f checkFunc) Not(x int) bool { return check_not(f, x) }`). A generic abstract method is rejected by Kotlin itself; a generic default member is the generic-member diagnostic of the interface (ADR-0003) |
| the same with a `T?` in the method (`fun interface Src<T> { fun next(): T? }`) (P-491) | the lambda has the types of the method: `srcFunc[int](func() rt.Opt[int] { return rt.Some[int](5) })`. A function reference or value gets an adapter, evaluated once at the conversion: `srcFunc[int](func() rt.Opt[int] { return rt.OptBox(Load()) })` |
| the same with a `vararg` as the last parameter (`fun interface Log { fun log(vararg xs: Any?) }`) (P-509) | the func type takes the slice, the method the variadic: `type logFunc func(xs []any)`, `func (f logFunc) Log(xs ...any)`. A lambda gets the array, a reference to a function with a `vararg` is `logFunc(func(p0 []any) { Out(p0...) })`. A call without elements gives an empty array |
| `a: Shape = circle`, `List<Shape>` | `var a Shape = circle`, `[]Shape`; elements dispatch dynamically |
| a nullable class reference used as an interface value | `rt.IfaceOrNil[Shape](p)`: a nil `*Circle` inside a Go interface would be non-nil, the call turns it into the nil interface (assignments, arguments, returns, collection literals, and the element given to an operation of a collection of the interface: `xs.add(t)`, `xs[i] = t`, `xs.add(0, t)`, `m[k] = t`, `m.put(k, t)`, `xs.contains(t)`, `xs.indexOf(t)`, `xs.remove(t)` of a `MutableList<Named?>` / `MutableMap<String, Named?>`; P-225, golden `nullable_ref_into_iface_collection`) |
| a nullable value class or enum (a box, `l: Label?` is a `*Label`) used as an interface value it implements | `rt.BoxValue[Named](l)`: the value `Label` (its methods have value receivers) or the nil interface for null, in the same places, so `n is Label` holds and `n as Label` works (P-226, golden `nullable_value_class_into_iface`) |

- Names: a method that implements an interface method has exactly its Go name (so an overload mangled in the interface is mangled the same way in the class).
- Diamond: two interfaces with the same default need an explicit override in the class (Kotlin's own error); `super<A>.f()` is the package function of that default, `a_f(c)` (S3-06).
- Interface delegation `by` (S3-16), sealed interfaces (S3-07) and `when (x) { is Shape -> }` (S3-08) work. A `List<Circle>` given where `List<Shape>` is expected is a copy (`rt.WidenList`, Q88, [ADR-0021](adr/0021-generics-representation-p17.md)); a list of boxes (`List<Int?>` as `List<Any?>`), tuples or functions of another Go type (`List<() -> Sq>` as `List<() -> Shape>`, P-192) is a diagnostic: copy it with `map` (`fs.map { f -> fun(): Shape = f() }`); so is a list of lists or maps of another Go type (`List<List<Sq>>` as `List<List<Shape>>`, P-194). The same holds for a list inside a function type (`() -> List<Int?>` as `() -> List<Any?>`, a result or a parameter, P-194, Q543): the adapter closure copies the list like a single value (`rt.WidenList`, `rt.PtrList`), and what that copy cannot convert is the same diagnostic (write `{ f().map { it } }`); a map of another Go map type inside a function type is reported too. A `List<Double>` given where `List<Double?>` is expected (a Go value type to its nullable pointer type) is a copy of the values' addresses, `rt.PtrList(xs)` (P-122, Q478); the same for `Set` and `Map` is a diagnostic (a nullable set element is unsupported anyway; for a map write `mapValues { }`).

### Inheritance and its cost (S3-06, [ADR-0002](adr/0002-inheritance-lowering.md))

A class is `final` unless it is `open` or `abstract`. Go's struct embedding promotes methods but does not make them virtual, so an open class is **two Go
types** and a final class stays one struct (no `self`, no interface: nothing of the cost below).

```kotlin
abstract class Shape(val name: String) { abstract fun area(): Double; open fun describe() = name + " area=" + area(); fun twice() = describe() + describe() }
class Circle(val r: Double) : Shape("circle") { override fun area() = 3.0 * r * r; override fun describe() = "round " + super.describe() }
```
```go
type Shape interface { isShape(); Name() string; Area() float64; Describe() string; Twice() string }
type ShapeBase struct { self Shape; name_ string }
func initShape(s *ShapeBase, name string) { s.name_ = name }
func (s *ShapeBase) Describe() string { return s.name_ + " area=" + rt.FormatDouble(s.self.Area()) }   // virtual: through self

type Circle struct { ShapeBase; R float64 }
func NewCircle(r float64) *Circle { c := &Circle{}; c.ShapeBase.self = c; initShape(&c.ShapeBase, "circle"); c.R = r; return c }
func (c *Circle) Describe() string { return "round " + c.ShapeBase.Describe() }                          // super.describe(): static
```

| Kotlin | Go |
|---|---|
| `open class Shape` / `abstract class Shape` | the **interface** `Shape` (all members, the type of every Kotlin value of that class, `nil` is `null`) and the struct `ShapeBase` with a field `self` and the data |
| `class Circle : Shape(...)` (final) | `type Circle struct { ShapeBase; ... }`, `*Circle` as its value type; no `self` field of its own |
| `open class Square : Shape(...)` | the interface `Square` (embeds `Shape`), the struct `SquareBase` (embeds `ShapeBase`, has its own `self`) |
| `open` / `override` / `abstract` member | a method of the interface; an abstract member has no method on the struct; an override is a method of the subclass with the **same Go name** |
| a virtual call inside the class (`describe()` in `twice()`) | `s.self.Describe()`; `this` as a value is `s.self` |
| `final`, `private` member, any call inside a final class | a static method call |
| `super.f()` | `c.ShapeBase.F()` (static, the embedded struct); `super<I>.f()` of an interface default: `i_f(c)` |
| constructor of an open class | `initShape(s *ShapeBase, ...)` runs the constructor on an allocated value; `NewShape(...) Shape` (not for an abstract class) allocates, sets `self`, calls it |
| constructor of a subclass | allocates, **sets `self` of every open level first**, then calls `initBase(&c.ShapeBase, args)` and runs its own initialisers and body |
| property of an open class | accessor methods `Name()` / `SetName(v)` on the interface, the field is `name` (`name_` on a clash, P-410) (inside its own class a final property is the field); `protected` is unexported (`name()` / `setName(v)`), exported in a project of several Kotlin packages (P-328) |
| `private` property of an open class | the field of the struct (`s.name`), no accessor methods; on another instance (`fun same(other: Shape) = other.name == name`) the unexported method `shapeBase() *ShapeBase` of the interface returns its struct: `other.shapeBase().name`, also for a write, `+=` and an element of a fixed-size table. Only a class whose private property the program reads that way has the method; a subclass, also of another Go package, has it through the embedded struct (P-387) |
| field of a subclass named like a base member | mangled: `sound_2` |
| `x is Shape`, `x !is Shape` | `rt.Is[Shape](x)` (a type assertion; an unexported marker method `isShape()` keeps unrelated types out, as the marker `IsNamed_()` does for an interface, P-354), `!rt.Is[...]` |
| `x as Shape`, `x as? Shape` | `rt.As[Shape](x, "Shape")` (panics with a ClassCastException message when it fails, S3-08), `rt.AsOrNil[Shape](x)`; a smart cast after `is` is `s.(*Circle).R`, or a narrowed temporary inside `if (s is Circle)` (see Casts) |
| `a === b` of references of classes / interfaces | `a == b` (a pointer and an interface value that holds it compare in Go) |

- **A base constructor or `init` block that calls an open method reaches the override**, as in Kotlin, because `self` is set before any initialiser runs. The subclass's own
  properties are not initialised yet: they hold the Go zero value (`0`, `false`, `""`; Kotlin shows `0`, `false`, `null`; Q95).
- Cost: an open class carries one `self` word per open level, a virtual call is one interface call, a call on a final class is a static call. A subclass of an open class is
  still a pointer to one struct; nothing is copied.
- Go has no covariant results: `override fun make(): Sub` of `fun make(): Base` is reported as `unsupported`. The same for a property (`override val p: String?` of `val p: Any?`), an override in an interface or an abstract class, and a member that a class inherits from two supertypes with different types (P-480, golden `member_type_mismatch_errors`).
- **A `T?` in a member of a generic supertype (P-480).** Inside a generic declaration `T?` is an `rt.Opt[T]`. A class that keeps the type parameter implements such a member (`class L<T> : Source<T> { override fun next(): T? }`), and a class that only inherits it reads it as usual (`class Sub : Base<Int>()`, `Sub().next()` is an `Int?`, golden `inherited_generic_member`). An override for one type argument has the Go signature of the member it implements (P-487): `class Ints : Source<Int> { override fun next(): Int? }` is `func (i *Ints) Next() rt.Opt[int]`, `override fun put(x: Int?)` takes an `rt.Opt[int]`, and so do the accessors of an overridden property, whose field stays the `*int`. The code around it sees an `Int?` as everywhere: a call through the class or the interface is `i.Next().Ptr()` (`.Value()` for a type whose Go form has a nil, such as `Dog?` or `List<Int>?`), a parameter is read as `x.IsNull()`, `x.Value()`, `x.Get()` (`x!!`) or the box `x.Ptr()`, `return null` is `rt.None[int]()`. It holds at every level of a hierarchy, for `by`, `super`, references and `Ints<*>` (goldens `override_nullable_t*`). Reported (golden `override_nullable_t_errors`): a covariant type (`override fun next(): Int`), one method for two supertypes that disagree (`Source<Int>` with `T?` next to an interface with `fun next(): Int?`), and a type argument whose `T?` has no Go type (`Source<Unit>`). A nullable type parameter as the type argument of the supertype (`class Z<A> : Source<A?>`) needs a nullable argument (P-510, see [Generics](#generics-s3-13-adr-0003)).
- **A `T?` of a function type (P-491)** is the Go func itself, whose nil is null: `s.next()?.invoke()` of a `Source<() -> Int>` reads `s.Next().Value()`. In a declaration that uses `List<A?>`, where `A?` is the Go type `A`, the `T?` of another declaration is read with `Value()` too (goldens `nullable_t_*`).
- **An override with a `vararg` (P-492)** of a member of a generic supertype is a Go variadic of the element type as the supertype has it (`el(vararg xs: String)` of `el(vararg xs: T)` is `El(xs ...string)`). A `vararg` that overrides an `Array` parameter, or the other way round, is reported: a variadic and a slice are two Go signatures. `override fun put(vararg xs: Int)` of `fun put(vararg xs: T)` with `T = Int` is no override in Kotlin (`IntArray` and `Array<Int>` are two types); the error at the override says so and names the two ways out (P-507).
- A reference to a member of a generic class (`Box(1)::opt`, `Box<Int>::opt`) has the types of the receiver's type arguments, and a member that returns `T?` can be called through `Box<*>` (P-480, golden `generic_member_references`). The `U?` of a generic declaration as the type argument of a `T` with a bound (`fun <T : Named?> f(t: T)`, `f(u)`) is reported: test it for null first.
- Overrides are checked as Kotlin checks them (P-155): a wider result or property type (`String?` for `String`, also through a type alias), a changed parameter list (`overrides nothing`), a reduced visibility, overriding a final member, a `val` for a `var` and a missing implementation are errors at the `.kt` position. The check runs on your files, not on the stdlib or generated Go stubs.
- Not yet, each reported with its position: `inner` classes, a nested class in a companion object, a generic *member* of an open class (Q12).
  or any class outside the program (S4-01), overriding `toString` / `equals` / `hashCode` (S3-12), `is` / `as` of collections and erased generics (Q96, needs the generics representation of P-17).

### Casts (S3-08, [ADR-0005](adr/0005-casts.md))

`Any` is Go's `any`. A value of `Any` holds a Go value of its Kotlin type: `Int` is `int`, `Long` is `int64`, `String` is `string`, a final class is a `*T`, an
interface or open class is the interface value. `(x as Any) is Int` is true for `3` and false for `3L`.

| Kotlin | Go |
|---|---|
| `x is T`, `x !is T` | `rt.Is[T](x)`, `!rt.Is[T](x)` |
| `x as T` (primitive, class, interface) | `rt.As[T](x, "T")`: `x` when it holds a T, else a panic with a `ClassCastException` (`<Go type of x> cannot be cast to T`; catchable, S4-02) |
| `x as? T` (class, interface) | `rt.AsOrNil[T](x)`: `x` or nil |
| `x as? Int` (primitive) | `rt.AsPtrOrNil[int](x)`: a `*int`, the box of `Int?` |
| `x as? T`, `x as T?` (`T` a type parameter of the generic declaration) | `rt.AsOpt[T](x)`, `rt.AsOptCast[T](x, "T")`: the `rt.Opt[T]` of the `T?` (P-177) |
| `x as Any` of a non-null value | `x`; a constant of a type that Go does not default to keeps its Kotlin type (`3L as Any` is `int64(3)`, `2.5f as Any` `float32(2.5)`, P-392) |
| `x is Any`, `x as Any?`, `x as? Any` of a list, set, map or array (also `when (x) { is Any -> }`; P-680) | the types decide: the value as an `any`, nil for null (`rt.SliceOrNil(xs)`), `xs != nil` for `is Any`; `as Any` of null is the `NullPointerException` |
| a constant of such a type written into an element of type `Any`, `Any?`, `Number` or `Comparable<*>` of a mutable collection (`m["a"] = 3L`, `m.put("a", 3L)`, `ys.add(2.5f)`, `ys += 3L`, `ys[i] = 3u`; P-393) | the same conversion: `m["a"] = int64(3)`, `ys = append(ys, float32(2.5))`, so `m["a"] is Long` is true; where the template passes it to a Go generic function it is `any(...)` (`ys.add(0, 3L)` is `slices.Insert(ys, 0, any(int64(3)))`; `3L in ys` is `rt.ListContains(ys, int64(3))`, whose parameter is an `any` already, P-394). `Int`, `Double`, `String`, `Char` and `Boolean` constants stay as they are |
| a test or cast whose operand is such an upcast of a value whose Go type is no interface (`(3 as Any) as? Circle`, `(n as Any) is Shape` of an `n: Int`, `(Point(1, 2) as Any) as? Shape`; P-392) | the assertion on `any(x)`, the `any` that `rt.Is` / `rt.As` get too: `a, _ := any(3).(*Circle)`, `any(int64(3))` for `3L` (Go asserts only on an interface value) |
| smart cast of `x` to `T` in a branch of `if (x is T)` | `if _t1, _t2 := x.(T); _t2 { ... _t1 ... }`; without a use of the value it is `_, _t2 := x.(T)` |
| smart cast of a stable property `h.last` to `T` in a branch of `if (h.last is T && ...)` or `when (h.last) { is T -> }` (a `val` without a custom getter, not `lateinit` or delegated, of a final class or itself final, read from a `val`, a parameter or `this`: what Kotlin smart-casts; P-378) | as for a local: `if _t1, _t2 := h.Last.(*T); _t2 && _t1.Start == s { ... _t1 ... }`, the field is read and asserted once; the type switch binds it (`switch _t1 := _t1.(type)`). A `var` or open property is not smart-cast by Kotlin, its explicit casts stay `rt.As` |
| `x is I`, `x !is I`, `x as I`, `x as? I` of an interface `I` (of the program, an open class, a Go interface; `x` a local, parameter, call or field of type `Any` or of another interface; P-377, P-384) | the comma-ok assertion of the site, which Go caches per site: as the condition of an `if` `if _, _t1 := x.(I); _t1 && ... {` (`!_t1` for `!is`); as the value of a variable `_, b := x.(I)`, `i, _ := x.(I)`, or `i, _t1 := x.(I)` with `if !_t1 { rt.CastFail(x, "I") }` (the `ClassCastException` / `NullPointerException` of `rt.As`); anywhere else in a statement (an argument, a receiver, a returned value) a temporary of that form right before the statement, when nothing the statement evaluates before it has an effect (a test or `as?` of a `val` or parameter moves from anywhere). Elsewhere it stays `rt.Is` / `rt.As` / `rt.AsOrNil`, which assert through the dictionary of the generic function (`runtime.assertE2I2`, no cache): a later conjunct of an `if` whose operand may change, a cast nested in the condition of an `else if` or a loop, a cast after a call in the same statement, a top-level property initializer. Between two interfaces that do not extend each other (`ip as InlineRejecter` of an `InlineParser`, P-384) the site form needs an assertion that `go vet` accepts: vet rejects one ("impossible type assertion") when the Go method sets of the two have a method of the same Go name with different signatures (`Size() int` and `Size() int64`, `Read(n int) int` and `io.Reader`'s `Read`), as no Go type can implement both; such a pair keeps `rt.Is` / `rt.As` / `rt.AsOrNil` (as a temporary `_t1 := rt.As[I](x, "I")` where the cast was moved before the statement). The compiler errs on the safe side there: a method of the same name declared by a binding stub next to another declaration, a member of a generic superinterface, or an interface that extends a Kotlin type other than `Any` (`Iterable`, `Comparable`, an exception) also keeps `rt` |
| any other smart cast of `x` to `T` | `x.(T)` |
| the narrowing `if`, a smart cast or a type switch between two interfaces whose Go method sets have a method of the same Go name with different signatures (`if (s is Counted)`, `when (s) { is Counted -> }` of a `Sized`, `Size() int` and `Size() int64`; P-386) | the same forms on `any(x)`, which `go vet` accepts (`x.(I)` would be an "impossible type assertion"): `if _t1, _t2 := any(s).(Counted); _t2 { ... _t1 ... }`, the smart cast `any(s).(Counted)`, `switch _t1 := any(s).(type) { case Counted: ... }` (the binding is a temporary, the other branches read `s`). The answer is Go's: false when no Go type can implement both. The safe side of P-384 applies (a binding stub's method next to another declaration, a generic interface, an interface that extends a Kotlin type other than `Any`): such pairs also assert on `any(x)` |
| an explicit `x as T` that an `is` test before it guarantees (`if (x is T) (x as T).m()`, `if (x !is T) return` / `throw` and then `x as T`, `x is T && (x as T).m()`, `x !is T \|\| (x as T).m()`, a `when` branch `is T ->` or after a branch `x !is T ->`; `x` a parameter or a `val`, `T` a class or interface without type parameters, a primitive or `String`; P-344) | the smart cast: the narrowed `_t1`, the binding of the type switch or `x.(T)`, no `rt.As`. A test that is stored first (`val ok = x is T`), a `var`, a property or a test in another function (`xs.all { it is T }`) proves nothing: the cast stays `rt.As` |
| smart cast of a value that may be null to a nullable `T?` (`if (s !is Sq?) return`, then `s` is a `Sq?`; as a `when` subject, an argument, a local, a result, the receiver of `?.`) | `rt.AsOrNilCast[*Sq](s, "Sq")`, the cast of `s as Sq?`: null stays null (a plain `s.(*Sq)` would panic on a nil interface; P-212, golden `nullable_smart_cast_final_class`). A nullable value class target (`n = l` of an `l: Label?`, then `n` is a `Label?`) is `rt.AsPtrOrNilCast[Label](n, "Label")`, the box of the value the interface holds (P-226); where `n`'s own interface type is needed it is `n` itself. A nullable primitive target (`x !is Int?` of an `Any?`) stays reported |
| `isT<String>(v)` of `inline fun <reified T> isT(x: Any) = x is T` | `rt.Is[string](v)`: the inlined body (no helper function of its own) |
| `x is Number`, `x !is Number`, `x is Number?` (P-352) | `rt.IsNumber(x)`, `!rt.IsNumber(x)`, `rt.IsNumberOrNil(x)`: whether `x` holds an `int8`, `int16`, `int`, `int64`, `float32` or `float64`; a `Char`, an unsigned integer, an enum, a value class and null are no `Number`. In a type switch: `case int8, int16, int, int64, float32, float64:` (an earlier `is Int` branch takes `int` out of it) |
| `x as Number`, `x as? Number`, `x as Number?` (P-352) | `rt.AsNumber(x)` (the `ClassCastException` / `NullPointerException` of `rt.As`), `rt.AsNumberOrNil(x)`, `rt.AsNumberOrNilCast(x)`: `x` itself where it is a number, since a `Number` is an `any`. The smart cast to `Number` is `x`; `n as Number` of an `Int` is `any(n)` |
| `"x" as? Int`, `"s" as? String`, `null as PingA?` (an operand of a primitive or `String` type, a box `Int?`, or `null`; P-184) | decided by the static types: `(*int)(nil)`, `rt.Ptr("s")`, `(*PingA)(nil)`; `"x" as Int` stays `rt.As[int]("x", "kotlin.Int")` (the `ClassCastException`) |

- The operand must be `Any` or an interface / open class of the user's code (or a primitive, `String`, a box `Int?` or `null`, see P-184 below), or any other type whose Go type is `any`: `Comparable<*>`, the value type of a mixed literal (`mixed["n"] is Int`, `mixed["n"] as Int`, `mixed["s"] as? String`, `when (mixed["n"]) { is Int -> }` of `val mixed = mapOf("n" to 1, "s" to "x")`, P-207), tested and cast like an `Any`, smart casts and `x is Int && x > 0` included. A box stored there is its value (P-203, below), so the answer is Kotlin's; null is `false` / `NullPointerException` / `null`. A cast *to* `Comparable` stays reported. The target is a primitive, `Any`, `Number` (P-352), or a class or interface of the user's
  code. A nullable target is allowed (`x is Circle?` is `rt.IsOrNil[*Circle](x)`, `x as Int?` is `rt.AsPtrOrNilCast[int]`, `x as Circle?` `rt.AsOrNilCast`; Q96; a value class target is boxed like a primitive: `x as Label?` is `rt.AsPtrOrNilCast[Label]`, `x as? Label` `rt.AsPtrOrNil[Label]`, P-226), and so is `x is Int` of an `Int` (always true, as Kotlin warns). `x as Pair<Int, Int>` is a cast to the instantiation (`rt.As[*rt.Pair[int, int]]`, unchecked as in Kotlin; Q139); `x as Pair<*, *>` has no Go type. `ByteArray` is a target too (P-235). `x is ByteArray` is `rt.Is[[]int8](x)`, and a smart cast or type switch asserts on `rt.Unbytes(x)`, so a Go `[]byte` in the `any` is the ByteArray (see Bytes in the Go interop section). Anything else (`is List<*>`, `is IntArray`, `is Color`) is reported unsupported at the operator. Where an `Any?` may hold a list or one of your own values (the message of a Bubble Tea `Cmd`, whose `BatchMsg` is a slice), test for the classes you expect and treat the rest as not yours: `when (m) { is Tick -> ...; is Quit -> ...; else -> null }` (P-241, GK-068).
- **A local of type `Any` (P-227, Q576).** A local `Any`, `Any?` or `Comparable<*>` (Go's `any`) whose initializer has another Go type is declared at `any`: `var localAny: Any = count` is `var localAny any = count`, so a later `localAny = "t"` compiles; `val v: Any = name` is `var v any = name`, so `if (v is String) v.length` is a type assertion on the interface (`v.(string)`); `var n: Any? = count` can later hold `null`; a class-bounded `t: T` is `var a any = t`; an initializer that is an upcast `x as Any` of a value of another Go type is declared at `any` too (`val k = n as Any` is `var k any = n`, so `k as? Circle` is an assertion on the interface; P-392). An initializer that Go already types as `any` keeps the short form, also after its conversion: `same := v` of a `v: Any`, `boxed := rt.AnyOrNil(Maybe())` of an `Int?`, `a := rt.Erase(t)` of a `t: T`; an untyped constant is `var a any = 1`. The same rule declares a top-level property (P-217). Golden `local_any_declared_type`.
- `Int?` (a box, `*int`) given to `Any` / `Any?` is the value or nil (`rt.AnyOrNil`), so `x is Int` is Kotlin's answer (Q103). The same holds wherever Go's type is `any`, whatever Kotlin type it stands for: `Comparable<*>?`, the type Kotlin infers for a mixed literal (`mapOf("n" to d, "s" to "x")` with `d: Double?`, `listOf(1, "a", d)`), a result, a tuple component, a function result, `mm["k"] = d` / `list.add(d)` of a `MutableMap<String, Any?>` / `MutableList<Comparable<*>?>`, an element of a `vararg xs: Any?` or of a Go `...any` (`fmt.Sprint(n)` prints `3`, not the address of the box; P-221); a nullable class reference that is null is a nil `any` there (`rt.IfaceOrNil`, P-203), and a nil interface of the program where a `vararg xs: Shape?` element is (P-221); a null nullable list, array, map or set is a nil `any` there as well (`rt.SliceOrNil`, `rt.MapOrNil`, P-343, *Nullable collections*).
- **Operands of a primitive, `String`, a box or `null` (P-184, Q517).** After inlining, a reified cast meets the argument's own type: `b.safe<Int>("x")`, `topLevel<String>("s")` and `nullableCast<PingA>(null)` of `inline fun <reified T> safe(m: Any?): T? = m as? T`. A primitive or `String` value is an instance of `Any` and of its own type only, so the static types decide as on the JVM: the same type is the value (`as? T` / `as T?` its box `rt.Ptr(v)`), `Any` is `any(v)`, `null as T?` / `null as? T` / a safe cast that cannot succeed is the typed nil (`(*int)(nil)`), and `is` is a constant. What must throw stays the run-time cast on the value as an `any`, with the message of every other cast: `"x" as Int` is the `ClassCastException` of `rt.As[int]("x", "kotlin.Int")`, `null as PingA` the `NullPointerException` (`null cannot be cast to non-null type PingA`). An operand other than a literal is never dropped: `topLevel<Int>(next())` evaluates `next()` (`rt.AsPtrOrNil[int](_t1)`). A box `Int?` is tested against nil (`n is Int` is `n != nil`), `as? Int` of it is the box itself, and a cast that can fail asserts on `rt.AnyOrNil(n)` (`null as Int` is the `NullPointerException`). The same holds where such an operand is written directly (`n is Int` of an `Int?`). `Number` is a target too (P-352): `i is Number` of an `Int` is `true`, of a `Char` `false`, `n as Number` is `any(n)`, `d as? Number` of a `Double?` `rt.AnyOrNil(d)`, `'c' as Number` the `ClassCastException` of `rt.AsNumber`. Still unsupported: another supertype than `Any` and `Number` (`x as? Comparable<Int>`, `CharSequence`), an enum or value class target, and a `null` that is not the literal (golden `reified_cast_primitive_operand`).
- **A type test of a type parameter in an inlined body (P-663).** `inline fun <T> kind(a: T) = if (a is Double) a + 1.0 else 0.0`: after inlining, `a` has the type of the argument, and where that decides `is`, `!is`, a branch of a `when` or `a == b`, the answer is known at compile time. `kind(3)` is `0.0`, `kind(1.0)` is `1.0 + 1.0`; the branch that cannot run, the test, and what it leaves in `&&`, `||`, `!`, `if`, `while` are not in the Go. An argument that does something is still evaluated, once for each test as on the JVM (`f() is Int` of an inlined `f`). `a == b` of an `Int` and a `Double` that meet in `inline fun <T> eq(a: T, b: T)` (`eq<Any>(1.0, 1)`) is `false`, as for boxed values on the JVM; so are `o === S` of an inlined `o: Any` that was given another object or an instance of another class, and `==` of them unless the class has an `equals` of its own. `a == b` where `a` is of a class with an `equals` of its own and `b` of another type calls that `equals`, also with a null `b`, and a null `a` is equal to null only (P-668); a `b` that was given the literal `null`, or is of the class of `a`, is compared without calling it for a null (P-704). `x == null` of an inlined `x: Any?` that is a non-null list, set or map is `false`, also for the nil slice that Go returned (it is an empty list). What the type does not decide (a value of type `Any`, an interface, an open class, `Int?`) stays a test at run time. Tests between types of the standard library are answered as on the JVM too (P-668): `ArrayDeque`, `LinkedHashMap`, `LinkedHashSet`, `StringBuilder` and the ranges and progressions have the supertypes of Kotlin (`x is List<*>` of an `ArrayDeque` is `true`, `x is CharSequence` of a `StringBuilder` too), and an `Array<E>` is an `Array<F>` as the classes of `E` and `F` say (`arrayOf(1) is Array<String>` is `false`). Still a diagnostic: `is MutableList<*>` of an `ArrayDeque` (the same type as `ArrayList<*>` here, which it is not), a test that is `true` of an array whose Go slice is another one (`Array<String>` as `Array<CharSequence>` or `Array<*>`), and every use of the value as the supertype that has no Go form (`x.size` of an `ArrayDeque` that a test made a `List`). A test that you write on a value of a known type, outside an inline function, keeps its warning. Goldens `inlined_type_tests`, `inlined_type_tests_nested`, `inlined_type_tests_classes`, `inlined_equality_of_other_types`, `inlined_identity_of_other_objects`, `inlined_type_tests_of_the_library`, `inlined_equality_by_the_program`.
- **`Number` (P-352).** `Number` and `Number?` are Go's `any`, holding the value of a `Byte`, `Short`, `Int`, `Long`, `Float` or `Double` (`int8`, `int16`, `int`, `int64`, `float32`, `float64`; nil for null), like an `Any`: a parameter, result, property or element of type `Number` (`fun f(n: Number)`, `List<Number>` is `[]any`, a type parameter `T : Number` is `[T any]`) takes a number as it is, a constant keeps its type (`f(2L)` is `f(int64(2))`), and `n is Int` / `when (n) { is Long -> }` of a `Number` are type assertions. The members `toByte()`, `toShort()`, `toInt()`, `toLong()`, `toFloat()`, `toDouble()` of a `Number` are `rt.NumberToByte(n)` ... `rt.NumberToDouble(n)`, which convert by the dynamic type as that class's member does: an integer is truncated or widened, a `Float` / `Double` goes to `Int` / `Long` with the saturation and NaN rule of `Double.toInt()`, and to `Short` / `Byte` through `toInt()` (the 64-bit `Int` of D1, so `1e10.toByte()` is `0`, where the JVM's 32-bit `Int` gives `-1`). A member called on a value of a static primitive type (`x.toLong()` of an `Int`) stays the Go conversion. `toString()`, `"$n"`, `println(n)`, `==`, `equals` and `hashCode()` of a `Number` are those of the value (`rt.ToString`, `rt.Equals`, `rt.HashCode`: `3.0` prints `3.0`, an `Int` 3 is not `== 3L`). A class of the program cannot extend `Number` (reported, as any library superclass; golden `is_number_type`).
- **Operands of a type parameter (P-218, Q565).** A value `t: T` holds what its type argument is in Go: `T = Circle?` holds null as the typed nil `(*Circle)(nil)`, `T = Int?` the box `*int` (also a `T : Any` called with the `U & Any` of a `U = Int?`). Its `is`, `!is`, `as`, `as?`, `as T?`, smart casts and type switches therefore test `rt.Erase(t)`, Kotlin's `Any?` of it (nil for any nil, the value of a box): `fun <T> c(t: T) = if (t is Circle) ...` is `if _, _t3 := rt.Erase(t).(*Circle); _t3`, `c<Circle?>(null)` takes the else branch, `when (t) { is Int -> ... }` matches `b<Int?>(3)`, `t as Circle` of null is the `NullPointerException` and `t as Any` of null too. `rt.Erase` uses reflection (some 10 to 50 ns per test), so a `T` with an upper bound that is a non-null class of the program (`<T : Shape>`, also through the bound of a bound) keeps `any(t)`: its values are never nil and never a box (a `T?` of it that stays the Go type `T`, next to a `List<T?>`, is erased). An unchecked cast to a type parameter (`t as R`) also keeps `any(t)`, so a box or typed nil passes as itself (golden `type_param_operand_erase`).
- **A value of a type parameter given to `Any` / `Any?` (P-219, Q567).** For the same reason, a `t: T` that goes where Kotlin expects `Any`, `Any?` or another type whose Go type is `any` (`Comparable<*>?`) is `rt.Erase(t)`: as an argument (`takeAny(t)`, a constructor, a `vararg xs: Any?` element, a Go `...any` such as `fmt.Sprint(t)`), a local (`val a: Any? = t`), a result (`fun <T> r(t: T): Any? = t`, a lambda, a branch of `if` / `when` / `try` / `?:`), a property, a collection element (`listOf<Any?>(t)`, `xs.add(t)`, `m["k"] = t`), a tuple component and the result of a function adapter (`() -> T` as `() -> Any?`). So `fun <T> anyArgN(t: T) = takeAnyN(t)` with `fun takeAnyN(a: Any?) = if (a is Int) "int" else if (a == null) "null" else "other"` gives `int` for `anyArgN<Int?>(3)` and `null` for `anyArgN<String?>(null)` (the box `*int` and the typed nil `(*string)(nil)` before). A `T` bounded by a non-null class of the program stays `t` (no reflection); `println(t)` and `"$t"` already read it through `rt.ToString`. Golden `type_param_value_to_any`; a `T` given to an interface of the program is covered by P-222 (golden `type_param_into_iface`), a box that is not a `T` given to a `vararg` `Any?` element or a Go `...any` by P-221 (golden `vararg_any_box`).
- **A value of a type parameter given to an interface (P-222, Q569).** The same `t: T` that goes where Kotlin expects an interface of the program or of a Go package (`Named?`, an open class such as `Shape?`, `Throwable?`) is `rt.Widen[Named](t)`: the nil interface for any nil (Go would store the typed nil `(*Tag)(nil)` of a `T = Tag?` as an interface value that is `!= nil`) and the value of a box (the `*Label` of a value class `Label : Named` given as `T = Label?`, so that `n is Label` holds; also the `*Ids` of a value class over a list, a map or a set, `value class Ids(val xs: List<Int>) : Named` given as `T = Ids?`, P-228), in the same places as above (argument, local, result, lambda, branch, property, collection element, `xs.add(t)`, `m["k"] = t`, tuple component, function adapter). So `fun <T : Named?> namedArg(t: T) = takeNamed(t)` with `fun takeNamed(n: Named?) = if (n == null) "null" else "named"` gives `null` for `namedArg<Tag?>(null)`. After `n = t` Kotlin reads the interface variable `n` as a `T`; where a `T` is needed (`namedArg<T>(n)`) that is `rt.Widen[T](n)` (the typed nil for nil, the box again for a value), where `n`'s own type is needed it is `n` itself. `rt.Widen` uses reflection (some 10 to 20 ns), so a `T` bounded by a non-null class of the program (`<T : Shape>`) stays `t`; a `T : Named` (an interface bound) pays it, as a value class may implement `Named`. Likewise a `List<T : Any>` widened to `List<Any>` (`rt.WidenList[any]`) holds the value of each box, not the box: `fun <T : Any> widen(xs: List<T>): List<Any> = xs` called with the `List<U & Any>` of a `U = Int?` gives elements that are `is Int` (golden `type_param_into_iface`).
- **Casts to a Go class (P-322, Q787).** A value that Go hands out as an interface (a Go interface stub type such as `fs.FS` or `jwt.Claims`, nullable or not, an `Any` / `Any?` holding a Go value, the `err` of a `GoError`, a type parameter) is tested for and cast to a class of a binding stub with Go's type assertion: `token.claims as MapClaims` is `rt.As[jwt.MapClaims](token.Claims, "...MapClaims")`, the same map (a write through it is seen by the token). The target may be a Go struct (held as a pointer; `rt.IsStruct[fs.PathError](x)`, `rt.AsStruct`, `rt.AsStructOrNil`, which take the struct as a value or a pointer in the interface, P-105), a named non-struct Go type, i.e. a defined map, slice or basic type (`rt.Is[fstest.MapFS](x)`, `rt.As`, and `x as? MapFS` / `x as MapFS?` the box `*fstest.MapFS`: `rt.AsPtrOrNil[fstest.MapFS](x)`, `rt.AsPtrOrNilCast`; a nullable Go named type `MapFS?` / `Duration?` is that box everywhere, the same `*T` that a stub writes for a Go pointer `*jwt.MapClaims` / `*time.Duration`, so one Kotlin type is one Go type and a nil map stays a non-null empty map as everywhere else (P-340), not the null of ADR-0019's nil form; a defined func type is no box: the stub writes `Hook?` for the Go value `Hook`, whose nil is null, so `twice(h)` passes it as it is, and it is no target of a test or cast), or another Go interface (`fsys as ReadFileFS` is `rt.As[fs.ReadFileFS](fsys, ...)`, `x is io.Reader` is `rt.Is[io.Reader](x)`). `x is T?` / `x as T?` let null pass (`rt.IsStructOrNil` / `rt.AsStructOrNilCast` for a struct). An `if (x is MapFS)` narrows to the comma-ok assertion `if _t1, _t2 := x.(fstest.MapFS); _t2`, so the map, its methods and the fields of a struct are read on `_t1`; `when (x) { is PathError -> ...; is MapFS -> ...; is ReadFileFS -> ... }` tests the branches in order (Go's type switch where the `when` is one, the first match wins as in Kotlin). A failed `as` is the `ClassCastException` of `rt.As` (`*fs.PathError cannot be cast to go.testing.fstest.MapFS`), `as` of null its `NullPointerException`, `as?` gives null. The Kotlin frontend's rule that an `external interface` cannot be checked (a JS rule) does not apply: a Go interface is checked at run time. Rules:
  - **A Go interface test also looks into a GoError (P-409, Q841).** A Go `error` is the Kotlin exception `GoError` around it. A test or cast to a Go *interface* (`is`, `!is`, `as`, `as?`, `as I?`, a `when (e) { is I -> }` branch) of a value whose static type is `Exception`, `Throwable`, `Any` or `Any?` tests the value first (a Kotlin exception class may implement a Go interface) and then the Go error inside a GoError: `catch (e: Exception) { if (e is NetError) e.timeout() }` is true for a caught `net.Error` and calls Go's `Timeout()` on it. The smart cast, `as` and `as?` give that Go error, not the GoError around it (`if _t1, _t2 := rt.IsGoV[net.Error](e); _t2 { _t1.Timeout() }`; `rt.IsGo`, `rt.AsGo`, `rt.AsGoOrNil`, `rt.IsGoOrNil`, `rt.AsGoOrNilCast`), so `(e as NetError) === e` is false for a GoError. A Go error that is no `I` is `false` / the `ClassCastException` of `rt.As` (`*rt.GoErrorBase cannot be cast to go.net.Error`). Such a `when` is an `if` chain, not Go's type switch (the first branch that matches wins either way). The test is a type assertion, not `errors.As`: it does not look through wrapped errors (`fmt.Errorf("%w", err)`; `` `as`(err, target) `` of the stub does). A Go struct or named type is never looked for inside a GoError: of a `GoError` operand `e is PathError` / `e as PathError` / `e as? ReadFileFS` (also as a `when` subject) are reported with the hint `e.err is PathError` (Go's `err.(*fs.PathError)`), of any other Kotlin exception (`catch (e: Exception)`) `e as? MapFS` is reported, and an `Any` that holds a GoError is no Go struct or named type (`false` / `ClassCastException` as in Kotlin). An operand of another type keeps the plain test: a `RuntimeException` is never a GoError. A type parameter is looked into when its bounds let it hold a GoError (`T`, `T : Any`, `T : Exception`, `T : GoError`): `fun <T> isNet(x: T) = x is NetError` is true for a caught `net.Error` (P-649) (goldens `go_iface_test_caught_error`, `go_iface_test_type_parameter`).
  - **A generic Go type is no target** (`x is Pointer<*>` of `sync/atomic.Pointer[T]`): Kotlin erases the type arguments and Go's assertion needs them; reported.
  - Golden `go_iface_to_go_class_cast` (stdlib types: `error` -> `*fs.PathError`, `fs.FS` -> `fstest.MapFS` / `fs.ReadFileFS`, `error` -> `scanner.ErrorList`, `any` -> `time.Duration`), `go_iface_to_go_class_cast_unsupported`; e2e `go_map_claims` (`token.claims as MapClaims` of a jwt-shaped module).
- **Casts to a generic collection (P-334, MK-19).** `x as T`, `x as? T`, `x as T?` and the smart cast after them, where `T` is a `List`, `Collection`, `MutableList` (also written `ArrayList`), `Map` / `MutableMap` (`HashMap`), `Set` / `MutableSet` with concrete type arguments, cast an `Any` (or an interface value) to the Go type of that instantiation: `pc.get(key) as ArrayList<Cell>?` is `rt.AsOrNilCast[*[]*Cell](...)`, `x as? Map<String, Int>` is `rt.AsOrNil[map[string]int](x)`. A `List<E>` / `Collection<E>` takes both a read-only list (the slice `[]E`) and a MutableList (the box `*[]E`, read as its slice): `rt.AsList[E]`, `rt.AsListOrNil[E]`, `rt.AsListOrNilCast[E]`. Kotlin does not check the type arguments of such a cast (it warns "unchecked cast"); Go's assertion does, so a collection of another Go instantiation is the `ClassCastException` at the cast (not later at a use, as on the JVM): `listOf(1) as List<String>` throws, and so does `listOf(1) as MutableList<Int>` (a read-only list is no `*[]int`; on the JVM it passes). A `List<Circle>` stored in the `Any` is a `[]*Circle`, so cast it back as `List<Circle>`, not `List<Shape>`. Still reported: a test (`x is List<*>`, a star projection has no Go type), a use-site projection (`List<out Shape>`), an `Iterable` target, and a cast between two collection types (`m as? List<Int>` of a `Map`) (golden `cast_generic_collection`).
- **Reified casts (P-157).** `m as T` / `m as? T` of an inline function with a reified `T` are the casts of the substituted type: `m.(*PingA)`-like `rt.As[*PingA](m, "PingA")` and `rt.AsOrNil[*PingA](m)`. An operand that is already a subtype of the target (`x as PingA` of a `PingA`, a smart-cast `m` after `if (m is T)`) is the value itself, no assertion; a cast of a user class operand to an unrelated class asserts on it as an `any` and fails with the `ClassCastException` at run time. A cast that stays unsupported names both types and points to `if (x is T)` (golden `reified_casts`).
- **Casts to a type parameter inside a generic declaration (P-177, GK-048).** An inline reified member of a generic class also has a Go copy (`B_on[S, T any]`), where `T` is still a type parameter and `T?` is an `rt.Opt[T]` (Q112): `m as? T` there is `rt.AsOpt[T](m)` and `m as T?` is `rt.AsOptCast[T](m, "T")`, so `val t = m as? T; if (t != null) f(s, t)`, `(m as? T)?.let { f(s, it) }` and `m as? T ?: return null` compile; the calls themselves inline the member with `T` substituted, as before (golden `inline_member_generic_reified_safe_cast`). The same applies to an unchecked `m as? S` of a class or function type parameter: Go tests the type argument at run time, so where the JVM's erased cast lets a value of another type through, it is null here (and `as S` a `ClassCastException`). A `T?` used inside another type of the declaration (`(S, T?) -> String`) stays the Go type `T`, and `as? T` there stays `rt.AsOrNil[T]`.
  - **There a value of the `T?` is found in its box (P-582).** The `T` of such a declaration is `*string` for `String?`, and an `Any?` holds the `string`: `class Q<T>(val x: Any?) : P<T?> { override fun next(): T? = x as T? }` with `Q<String?>("c")` gives `"c"` (it was a `ClassCastException`). `rt.AsOrNilCast[T]`, `rt.AsOrNilView[T]` and `rt.IsOrNil[T]` box the value; a class, a `List` and `null` are as before, and a value of another type throws.
  - `x as T` of a `fun <T>` lets `null` pass where `T` is nullable, as on the JVM: `rt.AsParam[T](x, "T")`. With `T : Any`, or a `T` like `Int` that has no `null` in Go, it is a `NullPointerException`. Goldens `cast_nullable_type_parameter`, `cast_nullable_type_parameter_forms`, `cast_nullable_type_parameter_packages`.
- **A `T?` that a null test has narrowed is a `T` everywhere (P-583).** `b != null && a > b`, `b ?: return`, `b!!`, `a in lo..b`, `maxOf(a, b)`, `compareValues(a, b)` with a `b: T?`: Go reads the value of the `rt.Opt[T]`, `rt.Compare(a, b.Value()) > 0`. Two `T?` in `compareValues` are `rt.CompareOpts(a, b)`, null first. Golden `compare_narrowed_type_parameter`.
- The comma-ok narrowing applies to an `if` / `when` branch whose condition is one `is` test of a local `val` or parameter, or a conjunction of such tests
  without an `else`, where each conjunct after the first becomes a nested `if`. With an `else`, a conjunction keeps `rt.Is` and the repeated assertion (Q101).
- A comparison on a smart-cast `Any` (`x > 2` after `x is Int`) asserts the operand to the operator's parameter type, or reads the narrowed temporary inside a comma-ok `if` (Q102). The smart cast of a type parameter in an inlined stdlib body has no cast node, so `filterNotNull` keeps its `element!!` (Q99, Q130).
- `x is T` / `x !is T` of a non-null value whose static type is a user class (S3-21, Q110) has no run-time test: a subtype of `T` is an instance (`true`),
  a final class that is not a subtype of `T` is not (`false`). The answer is a constant. A read of a local, a parameter, a constant or an object
  is the constant alone, and a local read only under such a test gets `_ = x` (S1-11). An operand with effects is evaluated first, as `rt.Const(x, true)`. The frontend rejects the impossible checks of a final class (an error), so only the
  answer `true` and the negation of a subtype test (`Pair2(1) !is Node`) are reachable from source (Q126).
- A failed `as` panics with a `ClassCastException` (message `<Go type of x> cannot be cast to T`), `null as T` with a `NullPointerException`; both are catchable (S4-02).

### Extensions (S3-10)

An extension function is a package-level Go function with the receiver as its first parameter, named `<Receiver>_<name>` (D22: exported when the
declaration is public; the receiver's class is part of the name, so same-named extensions on different receivers do not clash; its type arguments are not (`fun <T> List<T>.second()` is `List_second`), unless two extensions would get the same Go name: `List<Int>.pick()` and `List<String>.pick()` are `List_pick_ListInt` and `List_pick_ListString`, Q115, ADR-0021). The receiver's Go
parameter is named after its type (`s` for a `String`) and gets a `_` suffix when the body has a local of that name.

| Kotlin | Go |
|---|---|
| `fun String.shout() = uppercase() + "!"`; `"a".shout()` | `func String_shout(s string) string { return strings.ToUpper(s) + "!" }`; `String_shout("a")` |
| `fun Int.twice(): Int`; `5.twice()` | `func Int_twice(i int) int`; `Int_twice(5)` |
| `fun String.describe()` and `fun Int.describe()` | `String_describe(s string)` and `Int_describe(i int)` |
| `fun String?.orEmpty2(): String = this ?: "empty"` | `func StringOrNull_orEmpty2(s *string) string`: a nullable receiver is a pointer, `nil` is null |
| `fun Named.hello() = "hello " + label()` (an interface receiver) | `func Named_hello(n Named) string { return "hello " + n.Label() }`: the calls on the receiver dispatch dynamically |
| `val String.doubled: String get() = this + this` | `func String_getDoubled(s string) string`; a read is the call `String_getDoubled(x)`, no field |
| `var Box.value: Int` with `get` and `set` | `Box_getValue(b *Box) int` and `Box_setValue(b *Box, x int)`; `b.value = 50` is the call `Box_setValue(b, 50)` |
| `fun Int.greet()` declared in a final class `Greeter` | a method `func (g *Greeter) Greet(i int) string`; `4.greet()` in the class is `g.Greet(4)` |

- A member extension (function or property) of an `open` class, an interface or an enum (S3-18) is a method with the extension receiver as its first
  parameter. The dispatch receiver is virtual like any member (ADR-0002: part of the virtual interface, called through `self`; an interface default is the
  package function `fmt_g(self Fmt, i int)`), the extension receiver is static: `open fun Int.f()` is `F(i int)` and `3.f()` in the class is `b.self.F(3)`.
  An extension property in a class is a getter (and setter) method: `val Int.label` is `Label(i int)` and `var Int.scaled` adds `SetScaled(i int, v int)`.
- Not yet, each reported with its position: an extension on a companion object (S3-03 follow-up).

### Enums (S3-04)

An enum class is an `int` type: an enum value is its ordinal, so it is a value (never `nil`), compares with `==` and works as a map key.

```kotlin
enum class Color(val rgb: Int) { RED(1), GREEN(2), DARK_BLUE(3); fun double() = rgb * 2 }
```
```go
type Color int

const (
	ColorRed Color = iota
	ColorGreen
	ColorDarkBlue
)

var ColorEntries = []Color{ColorRed, ColorGreen, ColorDarkBlue}
var colorNames = [...]string{"RED", "GREEN", "DARK_BLUE"}
var colorRgb = [...]int{1, 2, 3}

func (c Color) String() string { return colorNames[c] }
func (c Color) Rgb() int       { return colorRgb[c] }
func (c Color) Double() int    { return c.Rgb() * 2 }
func ColorValueOf(name string) Color { return Color(rt.EnumOrdinal(colorNames[:], name, "Color")) }
```

| Kotlin | Go |
|---|---|
| entry `RED`, `DARK_BLUE` | `ColorRed`, `ColorDarkBlue` (upper-case names are split at `_`; `private`/`internal` enums: `colorRed`) |
| `c.name`, `c.toString()`, `println(c)`, `"$c"` | `c.String()` (`fmt` prints it too) |
| `override fun toString()` in the enum | `func (c Color) String() string` (the user's method; the entry-name table is then read by `c.name` directly, S3-20, Q109) |
| `c.ordinal` | `int(c)` |
| `a.compareTo(b)` | `int(a) - int(b)` |
| `Color.entries` | the package variable `ColorEntries` (`[]Color`): `for (c in Color.entries)`, `.size`, `.map { }` as for any `List`; `println(Color.entries)`, `"${Color.entries}"`, `toString()` and `==` are those of a list (`[RED, GREEN]`, `rt.ToString`, `rt.Equals`; P-256, golden `enum_entries_print`) |
| `Color.values()` | `slices.Clone(ColorEntries)` |
| `Color.valueOf("X")` | `ColorValueOf("X")`, which looks the name up in the entry-name table (`rt.EnumOrdinal`, P-470); an unknown name panics with `rt.NewIllegalArgumentException` (`No enum constant Color.X`), which `catch (e: IllegalArgumentException)` handles (S4-02) |
| constructor property `val rgb` / `var hits` | a table `colorRgb` indexed by the entry, a method `Rgb()` (and `SetHits(v)` for a `var`); the table is filled from the arguments of the entries (defaults included) |
| property with an initialiser in the body (`val shout = label + "!"`) | a table whose elements are the initialiser for each entry (`LevelLow.Label() + "!"`). An initialiser that needs statements (an `if` / `when` / `try` as a value, an inlined collection call such as `map` or `sum`) is reported (P-359); compute the value in a function and call that |
| member function | method with a value receiver (`func (c Color) Double() int`); an enum can implement interfaces (`var d Describe = DirSouth`) |
| `when (c) { RED -> ..; GREEN -> .. }` | `switch c { case ColorRed: ... }`; a `when` that covers every entry has no dead `default` panic (as a value, its last case is the `default:`) |
| `Map<Color, V>`, `c == Color.RED` | `map[Color]V`, `c == ColorRed` |

| entries with a body (`ADD { override fun apply(a: Int, b: Int) = a + b }`), an abstract or open member, a member of an interface that the entries implement | the enum stays an `int`; each member that an entry overrides is a method that switches on the entry (`case OpAdd: return opAddApply(o, a, b)`, the last case of an abstract member is the `default`) and every function of an entry body is a package function with the entry first (`func opAddApply(o Op, a int, b int) int`); the members of the enum without an override run for the other entries. A function that only the entry declares (`helper()`) is such a function too (P-09, Q13) |
| `override val title = "x"` / `override val title get() = ...` in an entry body | a case of the method `Title()` that returns the value / calls the entry's getter function |
| `init { }` and the body of a secondary constructor of the enum | statements of a Go `func init()` that runs them for each entry, in entry order, with the entry's argument values, **at program start before `main`** (Kotlin runs them when the enum is first used; Q89) |
| a secondary constructor whose `this(...)` arguments need statements (`constructor(parts: List<String>) : this(parts.joinToString("+"))`, P-317) or run code (`this(tick(s), n * 10)`, P-355) | package variables of the entry that hold the arguments (without statements only those that run code, P-355: `n * 10` stays in the table), evaluated once: `var tagALabel = func() string { parts := []string{"x", "y"}; ...; return result }()`, `var labelJoinedN, labelJoinedText = func() (int, string) { ... }()` for several; the tables, the `init` blocks and the primary constructor read them, a chain of such constructors gives one variable per level (P-321, golden `enum_secondary_computed`). Go initialises them with the tables, before every `init()`, so an effect in an argument (a `println`) comes before the `init` output of all entries, as one in a property initialiser does |
| an entry argument that needs statements (`A(listOf("x", "y").joinToString("+"))`, an `if` / `when` / `try`, an elvis, an inlined `map`, named arguments in another order), with or without an entry body (P-323) | package variables of the entry that hold all its arguments, evaluated once, left to right, by one func literal: `var joinedAS = func() string { ...; return result }()`, `var mixedFirstN, mixedFirstText, mixedFirstFlag = func() (int, string, bool) { _t1 := Next("first.n"); ...; return _t1, result_1, true }()`; the tables, the `init` blocks and a secondary constructor read them (golden `enum_entry_computed_args`). As above, Go runs them before every `init()` |
| an entry argument that runs code or reads a `var` (`A(tick("a"))`, `SECOND(2, "two", next() > 0)`, a default `= tick()`), in any enum (P-355, Q843) | a package variable of the entry, evaluated once, entries in declaration order and arguments left to right (`var dupAX = func() string { return Tick("dup") }()`, `var pair2AFirst, pair2ASecond = func() (string, string) { return Tick("a1"), Tick("a2") }()`), however many properties and `init` blocks read its parameter; the entry's other arguments stay in the tables. Arguments that run nothing stay in the tables, which repeat them for each read of their parameter: constants, enum entries, operators (not a division, which may throw), string templates and collection literals of such values, a lambda, a reference to a function, and the `val` properties, `name` and `ordinal` of an entry (`B(tick(), A.a + "!")`: only the `tick()` is a variable). A `const val` counts as a constant (P-470: `A(PUBLISH or WILL)` is `PUBLISH | WILL` in the table) when the constructor stores the parameter as it is; where it computes with it (`val twice = p * 2`), or a `this(...)` combines a `const val` with a parameter, the argument is a package variable, so that Go does not evaluate the expression on constants. The variables come before the tables, so a property initialiser that reads what the arguments changed (`val at = calls`) sees the effects of the entry's arguments (golden `enum_argument_effects_once`). An entry made through a secondary constructor evaluates its own arguments first, then those of each `this(...)` (P-359) |
| a property initialiser of the enum body that runs code, reads a `var` or divides (`val at = calls`, `val id = next()`, `val shout = s.uppercase()`), in an enum that also has an argument in a package variable or a second such initialiser (P-359, Q848) | a package variable of each entry, right after the entry's argument variables and in declaration order (`var atAAt = Calls`, `var twoAX = Tick("two.x.a")`): each entry's initialisers run after its own arguments and before the next entry's, as in Kotlin (`A(tick()), B(tick()); val at = calls` gives 1, 2), and two of them run entry by entry, not table by table; the table holds the variables (`var atAt = [...]int{atAAt, atBAt}`). A read of a property of the entry itself or of an earlier entry reads its value directly (`var ownASum = ownAId + ownAN + Calls`). With only one such initialiser and no argument variable the table's own order (entry by entry) is Kotlin's and it stays a table (golden `enum_init_leftovers`) |

| a property of an entry body (`ADD { val extra = 1 }`), a `var` that an entry overrides (`override var bonus = 10`), an `init { }` block of an entry body | a package variable of the entry (`var opAddExtra int`, `levelLowBonus`) that the Go `func init()` sets, with the other initialisers of the entry, in declaration order (the entry's own constructor statements first, then the body's). The member that the entry overrides switches to the variable in its getter and its setter (`case LevelLow: return levelLowBonus`); the entry's functions read and write it directly (P-21, Q193). A `val` that an entry overrides keeps the value in the dispatching method (P-09) |

- **Where an enum differs from Kotlin: when its `init` code runs (Q89, Q191, P-21 owner decision).** Kotlin runs the `init` blocks, the initialisers of the body properties and the secondary-constructor bodies of an enum when the enum is first used. Here they are statements of a Go `func init()`, so they run **at program start, before `main`**, entry by entry in the order of the entries: an enum entry is a Go `const` (an `int`), which cannot trigger anything. A program that prints from an enum's `init` shows that text before the first line of `main`, not after the code that runs before the first use of the enum; the order of the lines among themselves is the same, except for an effect in the initialiser of a property of the enum (a table), in an entry argument (P-323, P-355) or in a `this(...)` argument that needs statements or runs code (P-321, P-355): those run while Go initialises the package variables, before every `init()`, the arguments entry by entry. A property initialiser of the enum body that runs code or reads a `var` runs right after the arguments of its entry (P-359, see above), still during the initialisation of the package variables, so an `init` block that comes before it in the body runs after it (`init { calls++ }; val at = calls` sees the `calls` of before the `init` blocks, as above). Such an initialiser that reads the enum's tables through a member function (`val d = describe()`) runs after the argument variables of the later entries that those tables hold: Go waits for them (Q856). An entry argument that runs nothing and reads a property of an entry of the same enum (`B(A.s + "!")`, `B(A.n + 1)`) holds that entry's value in the table where the read would make the table read itself (`var refS = [...]string{"a", "a!", "a!?"}`, P-359, Q842). A value that reads its own table in a way that cannot be resolved (through a member function or a getter: `val label = describe()` with `fun describe() = "... $label"`, where Kotlin reads the property before it is set) is reported at the value (`the initialiser of label reads the property label of Label, whose table holds this value (a Go initialization cycle ...)`, golden `enum_init_leftovers_unsupported`). An argument that runs code reads an earlier entry's value directly where that value runs nothing (`B(tick("x") + A.s)` is `Tick("x") + "a"`, `C(tick("c") + B.s)` reads `B`'s package variable; P-355), so it compiles; a property whose value runs code is a package variable of each entry (above), which it reads (`B("y" + tick() + A.loud)`); when it reads such a property through a function or a member and that table holds the argument, the compiler reports it at the argument (`an argument that runs code reads the property s of Ref, whose table holds this argument (a Go initialization cycle ...)`: compute the value in a top-level `val` and pass that, or pass the property's inputs; golden `enum_argument_cycle_unsupported`). Reading an entry itself, its `name` or its `ordinal` works (`ALL(listOf(A, B).joinToString { it.name })`). There is no lazy enum.
- An entry body is lowered like any class body (P-414, Q196): an anonymous object or a local class in an entry function or `init` block, an inlined stdlib call in a property initializer (`val extra = listOf(1, 2).sum()`), a `when` with a subject, a destructuring declaration (golden `enum_entry_body_lowered`).
- Not yet, each reported at its `.kt` position: a delegated or `lateinit` property and an inner class in an entry body (Kotlin itself rejects a nested class there; golden `enum_entry_inner_class`); a nullable enum `Color?` is `*Color` (S3-09).
- Package-level tables are initialised by Go in dependency order, not source order (see top-level properties), which is what makes `val shout = label + "!"` work.

### Objects and companions (S3-03)

An `object` is a struct like a class (its members are its methods) and one value of it. A companion object's members are package-level
functions and variables named after the class. Kotlin's `object` is lazy: a constant initialiser is stored at package initialisation, any
other initialiser runs the first time the object is used. An object passed to an `inline fun` that does not read it is used all the same, so
its initialiser runs there (P-680), in the order of the arguments, also when the inlined body reads it late or returns before it does (P-671):
`early(true, Registry)` is `Registry()` at the call, and a body that reads the object gets `_t1 := Registry()`. An object whose first use runs
nothing is written where it is read. A companion with an initialiser is started at the call (`configClassInit.Run(initConfigCompanion)`) and stands at each read.

```kotlin
object Counter { var n = 0; fun inc(): Int { n++; return n } }

class Point(val x: Int, val y: Int) {
    companion object { const val ORIGIN_NAME = "origin"; fun origin() = Point(0, 0) }
}
```
```go
type counter struct{ N int }

func newCounter() *counter     { return &counter{N: 0} }
func (c *counter) Inc() int   { c.N++; return c.N }

var Counter = newCounter()

const PointOriginName = "origin"

func PointOrigin() *Point { return NewPoint(0, 0) }
```

| Kotlin | Go |
|---|---|
| `object Counter` with constant initialisers only | the type `counter` (unexported) and the value `var Counter = newCounter()`; no `sync.Once` |
| `object Lazy` with a non-constant initialiser | the value is unexported `lazyValue`, an `rt.ClassInit` `lazyClassInit` runs the constructor on first use, and the accessor `func Lazy() *lazy` returns the value; every use of the object is the call `Lazy()`. The constructor stores the new object into `lazyValue` before it runs the initialisers, so an initialiser that reads its own object (`val x = Lazy.f()`) gets the half-initialised object, as on the JVM (P-21, Q93). An initialiser that throws an exception gives `ExceptionInInitializerError` (the exception is its `cause`) on the first use and `NoClassDefFoundError` (`Could not initialize class Lazy`) on every later one; an `Error` is thrown as it is |
| members of an object | methods of its struct, as for a class (`Counter.Inc()`) |
| `Dot?` (a nullable object type; `s as? Dot`, a reified `T` = `Dot`, `List<Dot?>`) | the pointer to its type, `*dot`, `nil` for `null`, as for a class (P-447, MQ-006): `dot, _ := s.(*dot)` |
| `companion object` member `fun origin()` | `func PointOrigin()` (`<Class><Member>`, exported when both are public, overloads mangled like functions); the call `Point.origin()` is `PointOrigin()` |
| companion `const val ORIGIN_NAME` | `const PointOriginName = "origin"` |
| companion `val` / `var` with a backing field and a constant, literal or library initialiser | package variable `PointCreated`, initialised by Go at package initialisation like a top-level property |
| a companion `val` / `var` that is `Vec(0.0, 1.0)`: a constructor nobody can see run (a class of the program without `init` blocks and superclass, whose constructor only stores its parameters and constants, with constants or such calls as arguments, and whose own companion is eager too) | a package variable, `var VecUp = NewVec(0.0, 1.0)`, read without a check (P-645) |
| a companion `init { }` block, or a companion `val` / `var` whose initialiser runs the program's code (a function or any other constructor of the program, `println`) | lazy (P-09, Q92, ADR-0017): the values are unexported variables (`configDefaultValue`) that `func initConfigCompanion()` assigns in declaration order; the property is the accessors `ConfigDefault()` / `SetConfigCount(v)`, a companion function and a constructor of the class begin with `configClassInit.Run(initConfigCompanion)` (`rt.ClassInit`). The initialisers run on the first use of the class, as Kotlin runs them; a use from the initialiser itself does not wait (it sees the half-initialised state, as on the JVM). The `init { }` blocks are statements of `initConfigCompanion` between the property initialisers, in declaration order; a `val` that an `init` block assigns is its variable. An initialiser or `init` block that throws gives `ExceptionInInitializerError` on the first use (the exception is the `cause`, the message is null) and `NoClassDefFoundError` (`Could not initialize class Config`) on every later use, which does not run it again (P-21, Q192); an `Error` thrown there is not wrapped. After the initialisation a use costs one atomic load |
| `companion object : Shape` (an interface of the program) | the companion is a value of the interface: the empty struct `pCompanionType` whose methods call the package-level members (`func (c pCompanionType) Area() int { return PArea() }`; the default members are forwarders to the interface's package functions) and the variable `PCompanion = pCompanionType{}`. `val s: Shape = P`, `show(P)` and `P.describe()` of an inherited default member use it; `P.area()` stays the direct call `PArea()` (P-21, Q193). A lazy companion read as that value starts first, as in Kotlin: `take(P)` is `pClassInit.Run(initPCompanion)` and then `take(PCompanion)` (P-675). In another package, or in a program whose library of `dependencies:` has the companion, that is the exported `store.StartPCompanion()`, which exists only where such a use does (P-654) |
| `@JvmStatic` | ignored (every companion member is package-level already) |
| `companion object` of an `interface` or an `enum class` | the same package-level members: `interface Mod { companion object : Mod { ... } }` gives `ModApply(...)` and the value `ModCompanion` of the interface; `enum class Preset { ...; companion object { fun byId(id: String): Preset? } }` gives `PresetById(...)`, which reads `entries` / `values()` and the constants as the enum's own methods do (`PresetEntries`, `PresetLow`); a companion constant is `PresetDefaultId`. The rules above (lazy initialisers, `@GoName`, `@JvmStatic`) apply as for a class (P-430) |

- Not yet, each reported at its `.kt` position: a companion that extends a class or implements a supertype that is not an interface of the program an extension function on a
  companion, a nested class in a companion, a custom accessor of a companion property. A companion that implements an interface has no Go type of its own name, so these are refused too (Q1401): `===` of such a companion with itself in the body of an inlined function, a lambda that captures such a companion handed to it as a `Companion` parameter from a nested lambda, a lambda whose value is the companion (`val f = { C.apply { } }`), `toString()` called on it.
- An `object` or `data object` may extend an open, abstract or sealed class (P-16, ADR-0002): the object is the final subclass with its base struct embedded, constructor arguments of the superclass, overrides and `super.m()` work, and the singleton is the usual unexported type with the exported accessor / variable. A `data object` has `toString` = its name, a constant `hashCode`, and equality is the identity of the singleton (no generated `equals`); in `when`, `Obj ->` and `is Obj ->` are the same type switch case. A companion object that extends a class is still not supported.
- An object whose lazy initialiser reads the object itself (`object A { val x = A.f() }`) works as on the JVM: the read sees the half-initialised object (the properties that are not set yet have their zero value). It used to be reported (Q93, P-09) and is supported since P-21.

### Anonymous objects (S3-17)

`object : Shape { ... }` and `object { val x = 1 }` in a function body, a property initialiser or a member are a package-level struct and one
value of it. Go has no methods on a type declared in a function, so the class is lifted to the file: its name is the enclosing declaration's name
and a counter, in source order (`makeObj1` for the first object in `fun make`, `mainObj2` for the second one in `main`). The struct, its methods
and the interface it implements (through the method set, S3-05) are generated as for a class.

```kotlin
interface Shape { fun area(): Double }

fun make(k: Double): Shape = object : Shape {
    override fun area() = k * 2
}
```
```go
type makeObj1 struct {
	k float64
}

func newMakeObj1(k float64) *makeObj1 {
	return &makeObj1{k: k}
}

func (m *makeObj1) Area() float64 {
	return m.k * 2
}

func Make(k float64) Shape {
	return newMakeObj1(k)
}
```

| Kotlin | Go |
|---|---|
| `object : Shape { override fun area() = ... }` | the struct `makeObj1` with the method `Area()`; the value is `newMakeObj1(captured...)` |
| `object { val x = 1 }` | the struct `mainObj3` with the field `X`, and `o.x` is `o.X` |
| a captured parameter or `val` of the enclosing function | a field of the struct, set by the constructor from a parameter of the same name (`newCounterObj1(base int)`; the parameter gets a `_` suffix only where it would hide a package-level name) |
| a member that calls another member of the object (`area()` in `doubled()`) | the method on the receiver, as in a class |
| an object made inside a member of another object | lifted too; the outer object captures what the inner one captures |

- **Captures (decision, S3-17, S3-26):** each captured declaration is a struct field set by the constructor:

| Captured | Field | In the object |
|---|---|---|
| parameter or `val` | a copy, `k float64` | `m.k` |
| `var` (read or written by the object) | a pointer to the variable of the enclosing function, `n *int`; the function declares `n` as usual and passes `&n`, Go keeps it on the heap | `*m.n`, `*m.n += 10`; the function's own `n = 2` is unchanged and both sides see every assignment |
| `this` of an enclosing final class | the receiver, `outer *Owner` | `m.outer.Calls++`, `len(m.outer.Name)` |
| `this` of an enclosing open class (S3-29) | the struct pointer of its base, `outer *ShapeBase`; `this` as a value and a virtual call go through its interface value | `m.outer.name_` (a field), `m.outer.self.Tag()` (a virtual call, so an override runs), `m.outer.self` (`this`) |
| local function of the enclosing function | its Go func value, `twice func(x int) int` | `m.twice(x)` |
| an object that extends a class (`object : Base(7) { }`) | as for a named subclass (ADR-0002): `BaseBase` is embedded, the constructor runs `initBase(&m.BaseBase, 7)` after the captured fields are stored | overrides are methods, `Start()` is the promoted member |

  Only a `var` that an object captures is shared by pointer; every other `var` stays a plain Go local.
- **An object that uses a type parameter of the function or class around it (P-550)** is a generic struct: `fun <T> of(xs: List<T>): P<T> = object : P<T> { override fun next(): T = xs.last() }` is `type ofObj1[T any] struct { xs []T }`, made by `newOfObj1[T](xs)`.
  - The struct has the type parameters that the object, what it captures and the objects it makes use, in the order of their declarations (`pairObj1[A, B]` for one in `fun <B> pair(b: B)` of `class Box<A>`), with their bounds; an object that uses none of them stays a plain struct. `this` of a generic final class is `outer *Box[A]`.
  - A `T?` in the object has the Go type that it has around it (ADR-0021): an object that is a `P<T?>` makes the function around it one that needs a type argument with a `nil` (`maybe<Int?>(1)`, not `maybe(1)`).
  - Goldens `anonymous_object_generic`, `anonymous_object_generic_uses`, `anonymous_object_generic_packages`.
- **An object as a default argument (P-581)** may read the parameters, earlier defaults, `this` and the type parameters of its declaration: `fun <T> run(x: T, p: P<T> = object : P<T> { override fun next(): T = x })` called as `run(3)` is `Run(3, newRunObj1(3))`. A call from another package makes it through the helper of the default (P-230). An object that shares a `var` of the default itself (`p: P<Int> = run { var n = 0; object : P<Int> { .. n++ .. } }`) is reported at a call that leaves the argument out: let the default call a function that makes the object. Goldens `anonymous_object_default`, `anonymous_object_default_more`, `anonymous_object_default_packages`.
- **An object whose type is inferred as a type argument (P-580):** `List(2) { i -> object : P { .. } }`, `xs.map { object : P { .. } }`, `x.let { object : P { .. } }` need no written type.
  - Kotlin infers a list of the object's own class. Where the program uses only members of the supertype, the Go is the list of the supertype, `make([]P, 0, 2)`, as `List<P>(2) { .. }` gives. Where it uses a member that only the object has (`List(3) { i -> object { val sq = i * i } }.sumOf { it.sq }`), the elements are the struct, `[]*mainObj1`.
  - Reported, with the advice to write the type: an object that shares a `var` or uses a reified type parameter, whose own members are used, in a lambda that an inline function has at several places. A named local class has the limits below (Q785).
  - Goldens `anonymous_object_inferred`, `anonymous_object_inferred_packages`, `anonymous_object_inferred_unsupported`.
- Not yet: `this` of an enclosing **generic** open class (reported at the read: `anonymous object that reads this of the generic open class Box`; an object in a default argument, or one in a lambda of an inline function that also reads a parameter of the lambda, can;
  the base struct has type parameters that the object cannot name). A named local class is lifted when it captures nothing, see below.

### Local classes (P-317)

A class declared in a function body, a lambda, an `init` block or a property initialiser (`class Case(...)`, `data class`, `open` / `abstract` ones and their local
subclasses, a generic one with its own type parameters) that **captures nothing** of its surroundings is lifted to its file, like an anonymous object: an unexported Go
type whose name is the enclosing declaration's name and the class name (`tableCase` for `Case` in `fun table`; a second `Case` of `table`, or one whose name a
top-level class has already, is `tableCase_2`). It is a class like any other from then on: `equals` / `hashCode` / `toString` / `copy` / destructuring of a
`data class`, a key of a map or set, `is` / `as`, an exception class caught by its type. The Kotlin name stays the class's own (`Case(input=a, want=1)`,
`::class.simpleName` is `Case`). A class in a lambda of an inline function is one class, however often the lambda is inlined, and a function may return it
(`private fun made() = run { class Made(val v: Int); Made(1) }`).

```kotlin
fun table() {
    data class Case(val input: String, val want: Int)
    for (c in listOf(Case("a", 1), Case("bb", 2))) println("$c ${c.input.length == c.want}")
}
```
```go
func Table() {
	for _, c := range []*tableCase{newTableCase("a", 1), newTableCase("bb", 2)} {
		fmt.Println(c.String() + " " + strconv.FormatBool(len(c.Input) == c.Want))
	}
}

type tableCase struct {
	Input string
	Want  int
}
// newTableCase, String, HashCode, Equals, Copy as for any data class
```

A local class that **captures** something stays an error, at its declaration, saying what it captures and what to do (``local class Denied reads `k` of the
enclosing function: move it to the top level or pass the values as constructor parameters``). A capture is a read or write of a parameter or local of the enclosing
function or lambda, `this` of an enclosing class (a member's implicit receiver included), the receiver of an enclosing extension function, a call of a local
function, a type parameter of the enclosing function or class, and a local superclass that captures. Its uses (a call of its constructor or members, a variable or a
result of its type, `is` / `as`) are not reported again (P-240, GK-069). Golden `local_class`, `local_class_unsupported`.

### Nullability (S3-09)

A nullable class or interface is the Go value that already has `nil` (`*T`, an interface value). A nullable **value type** (`Int?`, `String?`, `Color?`, ...) is a
pointer to a box: `Int?` is `*int`, `String?` is `*string`, `Double?` is `*float64`, an enum `Color?` is `*Color`. A box is made by `rt.Ptr(v)` and is never written
afterwards, so copying the pointer copies the value: `val b: Int? = a` is `b := a`, and `a = 6` makes a new box instead of writing into the old one (`b` keeps 5).

| Kotlin | Go |
|---|---|
| `val n: Int? = 3`, `return 5` in a function of `Int?`, an argument of `Int?`, `listOf<Int?>(1, null)` | `rt.Ptr(3)` (the type argument only when Go would default the constant to another type: `rt.Ptr[int64](3)`); `[]*int{rt.Ptr(1), nil}` |
| `null` | `nil` |
| `if (n != null) n + 1`, any smart cast of `Int?` to `Int` | `*n + 1`: the box is read, no `*` in the Kotlin source |
| `n == 3`, `n != 3` | `rt.EqVal(n, 3)`, `!rt.EqVal(n, 3)`: equality of the values, never of the addresses |
| `a == b`, both `Int?` | `rt.EqPtr(a, b)` (both `null` is equal) |
| `n == x` of an `Int?` and an `Any` / `Any?` | `rt.Equals(n, x)`: the box compares by its value, so an `Int?` holding 5 equals an `Any` holding 5 (P-195) |
| `n == null`, `c == null` | `n == nil`, `c == nil` |
| `a?.b?.c` | a chain of temporaries, `var _t2 *C; if _t1 != nil { _t2 = _t1.B }` (no `= nil`: the variable starts as `nil`); a receiver that is a call is evaluated once (`_t1 := top(t)`), a parameter or a `val` is read in place (`if a != nil {`, P-243), unless a local of that name declared after it would hide the read (`_t1 := a`, P-339) |
| `x ?: y` | `if x == nil { r = y } else { r = *x }`; `return x ?: y` is `if x == nil { return y }; return *x` (P-242); `x ?: return v` / `x ?: throw ...` is `if x == nil { return v }` / `panic(...)` and the code after it reads `*x`. A `var` that the code after the copy may change (an assignment, a lambda that assigns it and a call) is copied first (`_t1 := x`) |
| `x?.t ?: y` of a value that would need a box (`t` a number, a `String`, a value class) | `if x == nil { r = y } else { r = x.t }`, `return x?.t ?: y` is `if x == nil { return y }; return x.t`: no box in between; `val h = f() ?: continue` of a value class is `h, ok := f()` (P-645) |
| `x?.let { ... }`, `a?.f()` as a statement | the safe-call branch above; `let` is inlined (S2-02) |
| `n!!`, `c!!` | `rt.Deref(n)` (value) / `rt.NotNil(c)` (reference); of a collection or an array `rt.NotNilSlice(xs)` / `rt.NotNilMap(m)` / `rt.NotNilPtr(ml)` by its Go type, a nil test that allocates nothing (P-331); `nil` panics with `NullPointerException`. Of a `val` or parameter that a test around it proved non-null (`if (n != null) n!!`, `a != null && a!!.length > 0`) it is `*n` / `c` (P-243) |
| `"$n"`, `println(n)` of `Int?` | `rt.Str(n)` (the value, or `null`); `Double?` / `Float?` / `Char?` use `rt.StrDouble` / `rt.StrFloat` / `rt.StrChar` |
| `map[k]` (`Map.get`) | `rt.Lookup(m, k)` for a value type (the box, `nil` when the key is missing: a stored `0` is not null; with an elvis or a null test, the comma-ok `v, ok := m[k]` without the box, P-244), `m[k]` for a class value and for a map of nullable values (`Map<String, Double?>` holds the boxes, `map[string]*float64`: a missing key and a stored null are both `nil`, P-196) |
| `mapOf("a" to 1.5, "b" to null)` of a `Map<String, Double?>` | `map[string]*float64{"a": rt.Ptr(1.5), "b": nil}`: each value is converted to the map's value type as an argument is (an `Int?` into a `Map<String, Any?>` is its value, P-196). Kotlin infers `Map<String, Double>` for a literal without a `null` value; declared as `Map<String, Double?>` (`val m: Map<String, Double?> = mapOf("a" to 1.5)`) the literal is made at the declared type, the same map (P-202). A map that is not a literal stays reported (P-122) |
| `xs.firstOrNull()`, `find { }`, `minOrNull()`, ... | inline loops that end in `nil`; `takeIf { }` / `takeUnless { }` are `if cond { rt.Ptr(v) } else { nil }` |
| `s.toIntOrNull()`, `toLongOrNull()`, `toDoubleOrNull()` (P-439: a value beyond the Double range is Infinity or 0.0) | `strutil.AtoiOrNil(s)`, `strutil.ParseInt64OrNil(s)`, `strutil.ParseFloatOrNil(s)` |
| `s.toFloat()`, `s.toFloatOrNull()` (P-437, EV-019) | `strutil.ParseFloat32(s)`, `strutil.ParseFloat32OrNil(s)`: `strconv.ParseFloat(s, 32)`; a value beyond the `Float` range is Infinity (no exception), bad input throws / is `nil` as `toDouble` |

- `x!!` where the compiler knows `x` is not null (a smart cast, an elvis, a null check, a non-null type) is only the warning `Unnecessary non-null assertion` and the value itself in Go (P-67).
- `x!!` on `null` panics with a `NullPointerException` (`rt.NewNullPointerException`), which `catch (e: NullPointerException)` handles (S4-02). `throw e` is `panic(e)`.
- Nullable collections (`List<Int>?`, [ADR-0019](adr/0019-nullable-collections.md)) and nullable function types (`(() -> Unit)?`, P-17) work, `Any?` works (S3-12), and `!!` on the results of Go libraries works (S5-05).
- A nullable class reference stored into an interface type goes through `rt.IfaceOrNil` (S3-05), unchanged.

### Equality and `toString` (S3-12, D20)

Equality is decided by the static types of the operands. A primitive, a `String` or a `Boolean` compares with Go's `==`; a class without `equals`
compares its pointers; a class with `equals` (its own or an inherited one) compares through the method; `Any` and interfaces compare at run time.

| Kotlin | Go |
|---|---|
| `a == b` of primitives, `String`, `Boolean` | `a == b` |
| `a == b` / `a === b` of a class without `equals` | `a == b` (the pointers) |
| `a == b` of a final class with `equals` (a data class), nullable or not | `rt.EqualsRef(a, b)`: calls `a.Equals(b)`, null is equal only to null; no reflection (P-472) |
| `a == b` of an open class with `equals`, or of two instantiations of a generic class (`Box<Int>` and `Box<Any>`) | `rt.Equals(a, b)`: calls `a.Equals(b)` |
| `xs == ys` of two lists, sets or maps (P-472) | by the static type of the elements (map values): `slices.Equal(xs, ys)` / `maps.Equal` where Go's `==` is Kotlin's `equals` (numbers but `Double` / `Float`, `Char`, `Boolean`, `String`, enums, a defined Go integer or string, a value class of these, a final class without `equals`); `slices.EqualFunc(xs, ys, f)` / `maps.EqualFunc` with `rt.EqDouble` / `rt.EqFloat` (NaN equals NaN), `rt.EqPtr` (`Int?`, `String?`, `Id?` of a value class of one such property), `rt.EqualsRef` (a data class, `Pair`, `Triple`), `slices.Equal` (a `List<List<String>>`); a hashed set or map (ADR-0043) `rt.EqualsRef`. A nullable collection adds `(xs == nil) == (ys == nil) &&`. An array element is compared by identity (`rt.SameArray`, P-481). Any other element (`Any`, an interface, an open class, `T`) and a `MutableList` keep `rt.Equals` / `rt.EqualsNull` |
| `xs == ys` of two collections with different element types: `List<Int>` and `List<Int?>`, `List<Any>`, `List<Number>`; the same for maps, nested lists, `equals`, `contains`, `indexOf`, `assertEquals` and values of `Any` (P-481, golden `collection_equality_types`) | the elements decide, not the Go types: `slices.EqualFunc(xs, ys, rt.EqVal)` for a list of boxes with a list of the values, else `rt.Equals(xs, ys)`. An `Int` 1 is not a `Long` 1. Equal collections have equal hashes. A comparison that Kotlin rejects (`List<Int> == List<Long>`) stays its error |
| `a == b` of two instances of a generic data class with different type arguments (`Box<Int>` and `Box<Any>`, one class in Kotlin; P-481) | the generated `Equals` compares the properties as values of `Any` when the other instance has another Go type |
| `equals(other: Any?)` written by the program (P-481, Q1185) | gets the value, not the box, of a nullable argument (`Int?` of a `T`): the method starts with `other = rt.Unbox[int](other)` or `rt.Erase(other)` when it tests `other` for a value type or passes it on |
| `m.entries == n.entries`, `hashCode()`, `toString()` of the entries of a map (P-481) | those of Kotlin's set of entries, in any order (`rt.EntrySet`); a copy (`toList()`) is a list |
| `a == b` of `Any` or an interface | `rt.Equals(a, b)` |
| a nullable value class in a list, a map or an `Any` (`List<Id?>`, P-475) | `rt.Equals` calls the `Equals` of `Id` on the box `*Id` too, and that method reads its argument as the value or its box: `o, ok := rt.Unboxed[Id](other)`; an `equals` that the program writes for a value class starts with `other = rt.Unbox[Id](other)`. Equal values have equal hashes |
| a `Double?` / `Float?` property in the `equals` of a data class (P-475) | `rt.EqPtrDouble` / `rt.EqPtrFloat`: NaN equals NaN, `0.0` is not `-0.0`, as the hash says and as on the JVM. `a == b` of two operands declared `Double?` is IEEE, as in Kotlin |
| `p == q`, `p.equals(q)`, `p.hashCode()` of a `Pair` / `Triple` | `rt.EqualsRef(p, q)` (`rt.Equals` of two different Go types), `rt.HashCode(p)`: by components, whatever the type arguments of the other tuple (a `Pair<Int?, String>` equals its copy widened to `Pair<Any?, Any>`, P-195); a box component equals and hashes as its value; a nil slice or map component (of a `List<Int>?` component type) is null (P-346) |
| `==`, `equals`, `hashCode`, `x in xs`, `indexOf`, `lastIndexOf`, `contentEquals` of a collection or array whose elements (map values) are nullable collections (`List<List<Int>?>`, P-346) | `rt.Equals(xs, ys)`, `rt.HashCode(xs)`: a nil slice or map inside a value is null. Where the static type says that a nested collection is not null (`List<List<Int>>`, whose nil element can only be a Go value and reads as empty), or an operand is a `T`: `rt.EqualsNulls(xs, ys, 0, 0b10)`, `rt.HashCodeNulls(xs, 0)`, `rt.ListContainsNulls(xs, x, 0b1, 0)` (P-481): the bits name the depths at which a nil slice or map is null (bit 0 the value, bit 1 its elements, ...); a null element equals only null and hashes as 0, a nil element of a non-null element type (a Go value) is empty; in generic code (a `T`, `List<T>`) every depth is nullable, `rt.NullsAll` (P-405); the text follows the same bits (`rt.ToStringNulls(rows, rt.NullsAll&^0b11)` of a `List<List<String>>`, P-416) |
| `a == null`, `null == null` | `a == nil`, `true` |
| `x.equals(y)` of a class without `equals`, of `Any` | `rt.Equals(x, y)` (identity for a class) |
| `x in xs`, `xs.indexOf(x)`, `lastIndexOf`, `remove(x)`, `containsAll` of a list or array (P-176) | the same equality: `slices.Contains` / `slices.Index` where Go's `==` is `equals` (primitives except `Double` / `Float`, `String`, enums, a final class without `equals`), `rt.ListContains` / `rt.ListIndexOf` / `rt.ListLastIndexOf` for any other element (a data class, an interface, `Any`, a nullable element ...) |
| `override fun equals(o: Any?)` | `func (c *C) Equals(o any) bool` |
| `override fun hashCode()` | `func (c *C) HashCode() int` |
| `override fun toString()` | `func (c *C) String() string` (`fmt.Stringer`) |
| `"$c"`, `println(c)`, `c.toString()` of a class with `toString` | `c.String()` |
| `"$x"`, `x.toString()` of `Any` or an interface | `rt.ToString(x)`: `String()` when there is one, `null` for null |
| `x.hashCode()` of `Any` or an interface | `rt.HashCode(x)`: the `HashCode()` method when there is one, Kotlin's hash of a primitive or `String` otherwise (S3-20) |

- A class gets a `String()`, `Equals` or `HashCode` method only when it overrides the member (generated method sets stay minimal). In an open class the
  override is part of the interface and is called through `self` (ADR-0002), so a base class's `toString` is the subclass's when the subclass overrides it.
- A class without `toString` prints `ClassName@hash` (`"$c"`, `println(c)`, `c.toString()` are `rt.ToString(c)`: the Go type name, `@`, the hex of `rt.HashCode(c)`),
  and `c.hashCode()` is the identity hash `rt.HashCode(c)`, the address of the object (P-09, Q107): it differs per run and is the same for one object, as in Kotlin.
  A program must not depend on the digits. The text uses the Go type name (an open class prints its struct, `AnimalBase`, a `object` its unexported type).
- The width of `hashCode`: a Kotlin `Int` is 32 bits, and the Go `int` of this dialect is 64 bits (S0-09). `rt.HashCode` and the hash helpers return Kotlin's
  32-bit hash sign-extended into the 64-bit `Int`, so `println(x.hashCode())` prints what Kotlin prints (`1` for `1`, `97` for `"a"`, `1074003968` for `2.5`,
  `2146959360` for NaN). `rt.HashCode(nil)` is `0`, as `Any?.hashCode()` is in Kotlin; a value of type `Any` is not null.
- The IEEE rules of Go apply to `Float` and `Double` `==` (`NaN != NaN`, `-0.0 == 0.0`) of statically typed operands. The boxed `equals` of Kotlin (`Any`, interfaces,
  generic `T`, `rt.Equals`) compares the bits of a float: `NaN == NaN` (any NaN, also the one of `0.0 / 0.0`, P-472), `-0.0 != 0.0` (Q105).
- **A type parameter that is a `Double` or a `Float` (P-650)** follows the declaration, as on the JVM, also where the body is inlined and Go sees two `float64`: with
  `inline fun <T> eq(a: T, b: T) = a == b`, `eq(nan, nan)` is `true` and `eq(0.0, -0.0)` is `false`. The Go is `rt.EqDouble(a, b)` (`rt.EqPtrDouble`, `rt.EqValDouble` where one is a `Double?`; the same with
  `Float`), and stays `a == b` beside a constant that is neither zero nor NaN. `a < b`, `x in a..b`, `coerceIn`, `maxOf` of a `T : Comparable<T>` order by `compareTo`: `rt.CompareDoubles(a, b) < 0`. Two operands that Kotlin knows as `Double`,
  also by a smart cast from `Any`, compare as IEEE: `==` and `<` in Go. `==` of a `T : Double` (Kotlin: IEEE; such a `T` is an `any` in Go) is a diagnostic in a function that is not `inline`: write `Double`. In an `inline` function it is Go's `==`. Goldens `generic_equality_floats`, `generic_order_floats`, `generic_equality_floats_unsupported`.
- `rt.Equals` never compares the values of different Go types: `1` and `1L` are different, as in Kotlin.
- **Channels and the other reference types of the stdlib (P-494).** `==` and `===` of two channels are Go's `==`; of two `Iterator`, `Sequence`, `Result`, `Comparator`, `AutoCloseable`, `ByteBuilder`, `Job`, `Deferred`, `Flow` they are `rt.Equals` / `rt.Same`, and `==` of two `Comparable<*>` is `rt.Equals`, so `assertEquals`, `assertSame` and `assertNull` take them (golden `test_assert_reference_kinds`). Not supported: `===` of value types, collections, `Any` and `Throwable`, and `==` of two arrays or of two function values whose type says so (P-461).
- **Arrays (P-481).** An array has no `equals` of its own, so it equals only itself. That holds where the static type names the array: a `List<IntArray>`, a `Map<K, IntArray>`, a data class property. `a == b` written on two arrays is a diagnostic (`operator EQEQ on kotlin.IntArray`): write `a === b` for identity or `a.contentEquals(b)` for the elements. **Limit:** an array in an `Any`, a `Pair`, a value of a type parameter or a list inside a list (`List<List<IntArray>>`) is the Go slice that a `List` of the same elements is, so there it is **Accepted (owner, 2026-12-24, P-486):** `(intArrayOf(1) as Any) == intArrayOf(1)` is true here and false in Kotlin. Keep an array in a variable, property or element whose type names it when identity matters, and use `contentEquals` to compare contents.
  compared by its elements, and is equal to such a list. Use `===` or keep the static type.
- The hash of a `UByte` / `UShort` is that of the `Byte` / `Short` of the same bits, as in Kotlin (`200.toUByte().hashCode()` is -56).
- `Map` / `Set` keys of class type (S2-03) and the `Comparable` operators (S3-11) are not part of this section.

### Data classes (S3-02)

A `data class` is a final class (a struct, `*P`) whose members fir2ir generates from the primary constructor; they are emitted as the methods of
the class like the user's own:

```go
type P struct { X int; Y int }
func NewP(x int, y int) *P { return &P{X: x, Y: y} }
func (p *P) String() string { return "P(x=" + strconv.Itoa(p.X) + ", y=" + strconv.Itoa(p.Y) + ")" }
func (p *P) Equals(other any) bool { ... }     // Kotlin's equals: same class, equal fields
func (p *P) HashCode() int { ... }             // 31 * h + hash of each field
func (p *P) Copy(x int, y int) *P { return NewP(x, y) }
```

- `println(p)` and `"$p"` print `P(x=1, y=2)`; `p == q` is `rt.EqualsRef(p, q)` (the generated `Equals`), `p === q` the pointers.
- **The generated `Equals` and `HashCode` (P-472)** compare and hash each property by its static type. `Equals` is two statements,
  `o, ok := other.(*P)` and `return ok && (p == o || p.X == o.X && slices.Equal(p.Tags, o.Tags) && ...)` (a value class has no `p == o` and reads
  its argument with `rt.Unboxed[Id](other)`, P-475): it stops
  at the first property that differs. `HashCode` adds one term per property: `rt.HashInt(p.X)`, a nullable one `rt.HashPtr(p.Age, rt.HashInt)` or
  `rt.HashRef(p.Next)` (0 for null), a list or map `rt.HashCode(p.Tags)`.
- `p.copy(y = 5)` is a new `*P` with the defaults taken from `p` (S1-06); the original is unchanged.
- `val (a, b) = p` and `p.component1()` read the fields (`a := p.X`); the `componentN` methods are not emitted.
- A nullable field (`String?`, `Int?`) compares by value (`rt.EqPtr`) and prints `null` (`rt.Str`); its hash is 0 for null.
- A nested data class field uses its own `Equals`, `String` and `HashCode`.
- **Array properties (P-444)** behave as on JVM Kotlin: `toString` and `hashCode` are those of the elements (`Publish(topic=[97, 47, 98])`,
  `rt.ToString` / `rt.HashCode`; a null array is `null` / 0), `equals` is the identity of the array (`rt.SameArray`: `a == a.copy()` is true,
  two arrays with the same elements are not equal; two empty arrays made apart may be, as with `===`). Every primitive array and `Array<T>`,
  nullable ones too. Write your own `equals` (`contentEquals`) where the elements should decide. An array element of an `Array<Array<..>>` is
  printed with its elements (the JVM prints `[I@1b6d...`) and hashed by them.
- **Properties of Go types (P-444).** A defined Go number, string or bool (`time.Duration`, `fs.FileMode`, `time.Month`) is its
  underlying value: `==`, `hashCode` (`rt.HashLong(int64(d))`, so `Second.hashCode()` is the hash of the `Long` 1000000000; P-472) and `toString`, which is the
  type's `String()` where it has one (`read=2s`, `mode=-rw-r--r--`). A defined array type compares and hashes by its elements. A **Go struct**
  is a pointer in Kotlin and an object without an `equals` of its own: `equals` and `hashCode` are its identity (two `time.Time` of the same
  instant are different unless they are one value: compare with `at.equal(other.at)` in your own `equals`), `toString` is its `String()`, else
  `Name@hash`. A Go interface property compares with Go's `==` (`rt.Equals`). `x.hashCode()` and `x.equals(y)` of any of these types are the
  same operations outside a data class. A defined Go **map, slice or func** type (`url.Values`, `net.IP`) is not comparable: a data class with
  such a property is reported.
- A `toString`, `equals` or `hashCode` declared in the body is the one that is used; the generated member is not emitted for it.
- `hashCode` is Kotlin's: the hash of an `Int` is its value, of a `Long` the fold of its halves, of a `Boolean` 1231 / 1237, of a `Char` its code, of a
  `String` Java's hash over the UTF-16 units (the `rt` helpers of `rt/hash.go`). The values are reproduced; Kotlin does not promise them (D21).
- A `Double` or `Float` field compares as Kotlin/JVM does (S3-25): `rt.EqDouble` / `rt.EqFloat`, so `NaN` equals `NaN` and `0.0` is not `-0.0`
  (`Measure(nan) == Measure(nan)` is `true`, `Measure(0.0) == Measure(-0.0)` is `false`). Their hash is the canonical-NaN bits (`rt.HashDouble`), so
  equal values hash equally. The `==` of two values declared `Double` is IEEE (`NaN != NaN`, `0.0 == -0.0`), as it is in Kotlin.
- A `-0.0` literal is `math.Copysign(0, -1)`: a Go constant has no sign of zero.
- Not in this section: `@GoTag` (S5-09). `Pair` and `Triple` are in [their own section](#pair-triple-and-destructuring-s2-08).

### Pair, Triple and destructuring (S2-08)

`Pair` and `Triple` are hand-written in `rt/tuples.go` ([ADR-0007](adr/0007-pair-triple-in-rt.md)); the stdlib declares them with intrinsics.

| Kotlin | Go |
|---|---|
| `Pair<Int, String>` / `Triple<A, B, C>` | `*rt.Pair[int, string]` / `*rt.Triple[A, B, C]`; a nullable one is the same pointer, `nil` is null |
| `Pair(1, "x")`, `1 to "x"` | `&rt.Pair[int, string]{First: 1, Second: "x"}` (inside `mapOf(...)` the `a to b` is the entry `a: b`, no pair) |
| `p.first`, `p.second`, `t.third` | `p.First`, `p.Second`, `t.Third` |
| `println(p)`, `"$p"`, `p.toString()` | `(1, x)`: `rt.ToString(p)`, components printed as Kotlin prints them (`null`, `5.0`) |
| `p == q` | `rt.EqualsRef(p, q)` (`rt.Equals` when the Go types differ): components are compared with `equals` (D20) |
| `p.copy(second = 5)`, `pair.toList()` | inline extensions; a new pair, a new list |
| `val (a, b) = p` | `a := p.First`, `b := p.Second` (the pair is stored in a `_t<n>` first when it is not a variable); no `component1` call |
| `val (_, b) = p` | the unused component has no variable at all |
| `for ((k, v) in map)` | `for k, v := range m`: no entry exists; `for ((a, b) in listOfPairs)` is `for _, _t1 := range xs { a := _t1.First; b := _t1.Second }` |
| `list.forEach { (a, b) -> }`, `p.let { (a, b) -> }` | the same field reads at the start of the inlined body |
| `Map.Entry<K, V>` in the lambda of `filter` / `mapValues` / `mapKeys` | the loop's own key and value (P-543); where the entry itself is used, the struct value `rt.Entry[K, V]{Key: key, Value: value}`, made per pair on the stack |

- Destructuring works for every type with `componentN`: `Pair`, `Triple`, user data classes (S3-02), `Map.Entry`.
- A destructuring of a literal tuple makes no pair (S3-27): `val (a, b) = 1 to "x"` is `a := 1` and `b := "x"`, the arguments in order (a later
  argument that reads a name of an earlier component keeps the pair, so that the Go name does not capture it).
- Neither does a destructuring of a tuple that an `inline` function builds at every exit (P-331): `val (w, pos) = indentWidth(line, 0)` of an inline
  function whose `return`s are `Pair(w, i)` / `-1 to -1` declares `var w, pos int` first and each exit assigns them (`w = -1; pos = -1; break`), in the
  order of the arguments. An exit may be an `if` / `when` of such tuples, another such inline call, a `run { ... a to b }` or a `throw`. A tuple that is
  stored, passed, compared or returned as it is at some exit keeps the pair; when the inlined body names a variable like a component, the exits assign
  `_t<n>` temporaries that the components then read.
- **A `Pair` / `Triple` result is Go results (P-349, [ADR-0055](adr/0055-struct-values.md) phase 3, 0.11.0).** A function, member or interface
  method whose *root declaration* (the member that an override follows; the function itself when it overrides nothing) declares the result
  `Pair<A, B>`, `Triple<A, B, C>` or a nullable one has the Go results of the components: `fun split(s: String): Pair<String, String>` is
  `func Split(s string) (string, string)`, `fun open(line: String): Pair<Node, State>?` of an interface is `Open(line string) (Node, State)`. Overrides and
  implementations follow the root (also delegation by `by`, a default method of an interface, an open class's `self` dispatch), so every implementation has the
  same Go signature in every compilation. The Kotlin source does not change; the exported Go signature does (see Export to Go).

  | Kotlin | Go |
  |---|---|
  | `return Pair(a, b)`, `return a to b`, `return Triple(a, b, c)`, also in the branches of an `if` / `when` and as an expression body | `return a, b` / `return a, b, c` |
  | `return p` (any other pair) | `return p.First, p.Second` (`_t1 := p` first when it is not a variable) |
  | `return g()` of a function with the same Go results | `return g()` |
  | `val (a, b) = f()`, `var (a, b) = f()`, `val (_, b) = f()`, `f()` as a statement | `a, b := f()`, `_, b := f()`, `f()`: no pair |
  | `val (a, b) = if (c) f() else g()` (also `when`, nested ones, `var`; P-366) | `var a, b int; if c { a, b = F() } else { a, b = G() }`: a branch that is `Pair(x, y)` / `x to y` is `a, b = x, y`, a throwing branch assigns nothing |
  | `val p = f()`, `f()` as an argument, an element, in `==`, a template, `f().first` | the pair made at the call: `rt.MakePair[A, B](f())` / `rt.MakeTriple` |
  | `::f`, `obj::f`, `Type::f` | an adapter that makes the pair of the function type: `func(p0 int) *rt.Pair[int, string] { return rt.MakePair[int, string](F(p0)) }` (a bound receiver that is not a `val` or parameter is evaluated once, when the reference is made) |

  **Null of a nullable result.** The *niche* is the first component whose Kotlin type is a non-null class, object or interface of the program (yours or a
  gokotlin library's; not a value class, enum, `fun interface`, a class of the standard library or of a Go package): Go `nil` is never its value, so null is
  that component `nil` and there is no extra result. Without such a component the results end with `ok bool` (`false` is null):

  ```kotlin
  fun open(line: String): Pair<Node, State>?          // Open(line string) (Node, State)      null: return nil, 0
  fun nodeAt(i: Int): Pair<Int, Node>?                 // NodeAt(i int) (int, Node)            null: return 0, nil   (the niche is the 2nd)
  fun keyValue(s: String): Pair<String, Int>?          // KeyValue(s string) (string, int, bool) null: return "", 0, false
  fun <A, B> firstWith(xs: List<A>, b: B): Pair<A, B>? // FirstWith[A, B any](xs []A, b B) (A, B, bool)
  ```

  `val (node, state) = parser.open(line) ?: continue` is `node, state := parser.Open(line); if node == nil { continue }` (with the flag
  `k, v, _t1 := KeyValue(s); if !_t1 { continue }`; `?: break`, `?: return`, `?: throw` the same; through an `if` / `when`,
  `(if (c) entry(a) else null) ?: continue` declares `var k string; var v int; var _t1 bool`, the branches assign `k, v, _t1 = Entry(a)` /
  `k, v, _t1 = "", 0, false`, then `if !_t1 { continue }`); a nullable result kept as a value is made only when non-null
  (`rt.MakePairNil1(f())`, `rt.MakePairNil2`, `rt.MakePairOk`, `rt.MakeTripleNil1` ...). An override with a non-null result (`override fun open(line: String):
  Pair<Node, State>`) keeps the root's form: `return x, y` (with the flag `return x, y, true`).

  **Destructuring an `if` / `when` (P-366).** When every branch value is such a call, a `Pair(...)` / `to` / `Triple(...)` literal or (for a nullable pair) `null`,
  and at least one is a call, the components are declared before the `if` / `when` and each branch assigns them; no pair is made, each branch is evaluated once
  and in its order. The destructuring keeps the pair (`_t1 = rt.MakePair(F())`, which escape analysis keeps on the stack) when a branch is anything else (an
  elvis, a variable, a `try`), when a condition, the `when` subject, a branch or the jump of the elvis reads a variable of a component's name or a branch declares one (in Go the component would be in scope there; the same holds for the jump of `val (k, v) = f() ?: return k`), and when a
  component is a nullable value class of several properties (its local is `rt.Opt[X]`, P-348, the result `*X`; this also holds for `val (s, n) = f()`).

  Not affected: `inline` functions (above), lambdas, local functions and function types (`() -> Pair<A, B>` stays `func() *rt.Pair[A, B]`), properties of
  type `Pair`, a generic `T` result instantiated with a pair, `Result<Pair<...>>`, `operator` functions, a member that is itself the Go method with several
  results (P-113) and the stdlib. The Kotlin twin of a member that implements a Go method with two or three values has them (P-375, see
  [Kotlin twin](#kotlin-classes-that-implement-go-interfaces-s5-08)): its root is the Go interface method. A `@Throws` function has the Go results too (P-363): the body `(A, B)`, the exported wrapper `(A, B, error)` (see
  [Errors: `@Throws`](#errors-throws-p-39-adr-0030-5)). Reported: an override whose own
  component type is another Go type than the root's (`override fun open(): Pair<Paragraph, State>` of `Pair<Node, State>?`: Go has no covariant results;
  declare `Pair<Node, State>`), and a member that overrides two members with different Go forms (`class Both : A, B<Pair<Int, Int>>` of `A.get(): Pair<Int, Int>` and `B<T>.get(): T`; it compiled before 0.11.0, with the pair).
- Variance (S3-27, P-192): Kotlin's `Pair<out A, out B>` is covariant, Go's generic type is not. Where a tuple of other type arguments is expected
  (an argument, a declared variable, a return), a new tuple of the target type is made. A literal `Pair(a, b)` / `a to b` / `Triple(...)` is
  made as the literal of the target type, each argument converted as any argument is (`return Pair(null, "refused")` as a `Pair<Plan?, String?>`
  is `&rt.Pair[*Plan, *string]{First: nil, Second: rt.Ptr("refused")}`). Any other tuple is copied: `rt.WidenPair[any, Animal](p)` (`rt.WidenTriple`
  for `Triple`) when every component is a type assertion away (a nil element stays nil, a value widened to its nullable box is boxed, P-190); when a
  component needs a conversion of its own, the tuple is built component by component, `&rt.Pair[any, any]{First: rt.AnyOrNil(p.First), Second: p.Second}`
  (a value that is not a variable, or a nullable tuple, is the argument of a closure, so it is evaluated once and null stays null). Such a component is a
  nested tuple of other type arguments (`Pair<Pair<Sq, String>, Int>` as `Pair<Pair<Shape, String>, Int>`: the inner tuple is widened too), a
  function of another Go type (`Pair<() -> Sq, Int>` as `Pair<() -> Shape, Int>`: the adapter closure of function types, read once when the tuple is
  widened) and a box that goes into an interface (`Pair<Int?, String>` as `Pair<Any?, Any>`: the value, as for a single `Int?` given as `Any?`,
  so `first is Int` holds). A list inside a tuple whose Go element type differs stays a diagnostic (Q471), and so does a map of another Go map type (`Pair<Map<String, Double>, Int>` as
  `Pair<Map<String, Double?>, Int>`, as for a single map), a `Set` of other elements, a `MutableList` as a `List` and a `List` as an `Iterable` (P-194, Q542):
  build the tuple with the target type. A tuple and its widened copy are `==` and hash equally (P-195). `x is Pair<*, *>` (or `Triple<*, *, *>`) is the class test `rt.IsPair(x)` (the type arguments are erased in Kotlin too).
- **Differences from Kotlin:** a `Pair` / `Triple` as a map key or set element works when its components are Int, String, Char, Boolean, enums or value classes (P-18); read-back keys are new tuples; `x as Pair<*, *>` is reported unsupported
  (a star-projected tuple has no Go type; `x as Pair<Int, Int>` works, Q139).
- The order of the entries that `Map.filter`, `mapValues`, `toList` visit is the random order of Go maps (D14): print sorted keys or single entries.

### Value classes (S3-14)

A `value class` with one property is the named Go type of that property (with several properties a Go struct value, [below](#several-properties-a-go-struct-value-p-347-adr-0055-mk-04)). Its value is the Go value (no struct, no pointer):

```go
type UserId string
func NewUserId(raw string) UserId { return UserId(raw) } // with init blocks: u := UserId(raw); /* they run on u */ return u
func (u UserId) Raw() string { return string(u) }
func (u UserId) Shout() string { return u.Raw() + "!" }
```

- `UserId("ann")` is `NewUserId("ann")`; `u.raw` is `u.Raw()`, and inside the class the property is read as `string(u)`.
- Its methods have value receivers, so the value satisfies an interface it implements (`var l Labeled = NewTag("x")`).
- `u == v` is the Go comparison of the values; `println(u)` and `"$u"` print `UserId(raw=ann)` (the generated `String()`), `hashCode` and `equals` are generated
  as for a data class (S3-02).
- A value class is a map key (`Map<UserId, Int>`) when its property is a primitive or `String`: the Go map compares the values; over any other type it is
  stored by `hashCode` / `equals` (P-25).
- `UserId?` is a pointer to a box of the value (`*UserId`, as `Int?`, S3-09): `null` is `nil`.
- A `Label?` of a value class that implements an interface (`value class Label(val s: String) : Named`) given where Kotlin expects that interface (`val n: Named? = l`,
  an argument, a result, a property, a collection element, `xs.add(l)`, `m["k"] = l`, a `vararg` element, a tuple component, a lambda or function adapter result) is
  `rt.BoxValue[Named](l)`: the value `Label`, or the nil interface for null, never the box, so `n is Label` is `true` and `n as Label` works. The way back boxes the value
  again: `n as Label?` is `rt.AsPtrOrNilCast[Label]`, `n as? Label` `rt.AsPtrOrNil[Label]`. A nullable enum that implements the interface is its value the same way (P-226,
  golden `nullable_value_class_into_iface`). The same holds for a `T` that holds the box (`fun <T : Named?> gen(t: T) = takeNamed(t)` called with an `Ids?`, also
  `Any?` and `t is Ids` of such a `T`, and a spread of an `Array<Ids?>`): the value, also for a value class over a list, a map or a set (P-222, P-228, golden
  `type_param_nonscalar_box_into_iface`).
- **A value class over an interface, a class or a nullable type (P-327, MK-26)** cannot be a named Go type with methods (Go: "invalid receiver type", the type
  would be an interface or a pointer). It is a struct of one field with the same value receivers: `value class Html(val w: BufWriter)` is
  `type Html struct { w_ BufWriter }`, `Html(w)` is `NewHtml(w)` (`Html{w_: w}`), `h.w` is `h.W()` (inside the class `h.w_`). The same holds for a property of
  type `Any`, an open class, an exception, a Go interface or struct, or a nullable type (`value class M(val s: String?)` is `struct { s_ *string }`); the value
  classes over a primitive, `String`, an enum, a collection, an array or another value class stay the named type of their property. Everything else works as
  above (members, interfaces it implements, `Html?` as `*Html`, `toString`, collections, map keys stored by `hashCode` / `equals`). **A receiver lambda over it
  costs nothing**: with `inline fun BufWriter.html(block: Html.() -> Unit) = Html(this).block()` and inline members (`tag(name) { }`, `+"text"`), the inlined
  block reads the property only, so no `Html` is made and the Go is the writes on the writer itself (`w.WriteString("<p>")`). That holds when the receiver is a
  `val` or a parameter (or an expression, which is evaluated once into a temporary of the property's type); a non-inline member (`h.br()`), a use of the value
  as a whole, an `init` block, or a local of the writer's name declared inside the block keep the value (golden `value_class_over_interface`).
- `a == b` of a value class whose Go `==` is not Kotlin's `equals` (the struct form, whose interface field Go compares by identity, a value class over a
  list, a map or a set, which Go cannot compare, and, P-347, one over a `Double` / `Float`, whose `equals` has NaN equal to NaN and 0.0 unequal to -0.0, or with
  its own `equals`) is the generated `a.Equals(b)`; of a nullable one `rt.EqPtrEquals` / `rt.EqValEquals` (P-327). A value class over a function type is
  reported (a function has no `equals` / `hashCode` / `toString` in Go).
- `f(UserId("a"))` and `f("a")` are different functions in Go too (`Describe_UserId`, `Describe_String`), as the types differ.
- A `var` property, a secondary constructor and a generic value class are reported at the declaration (golden `value_class_unsupported_shapes`), and so are
  an `abstract` or `sealed value class` and a value class that extends one (P-347: a Go struct value has no subtypes; implement an interface instead, a sealed
  interface for a closed set; golden `value_class_unsupported`). A value class is final.
- A value class may have its own `equals` / `hashCode` (Kotlin's full value classes allow it): `==` calls it, a map key or set element of it is stored by
  `hashCode` / `equals` (P-25), and a companion object works as in a final class (`Segment.EMPTY`, `Segment.of(n)`).

#### Several properties: a Go struct value (P-347, [ADR-0055](adr/0055-struct-values.md), MK-04)

A `value class` with several `val` properties (Kotlin's full value class, `-XXLanguage:+FullValueClasses`, on in the compiler and the IDE) is a Go struct
**value**, the struct form above with one field per property:

```kotlin
value class Segment(val start: Int, val stop: Int, val padding: Int = 0) {
    fun len(): Int = stop - start + padding
    fun withStop(v: Int): Segment = Segment(start, v, padding)
}
```

```go
type Segment struct {
	Start   int
	Stop    int
	Padding int
}

func NewSegment(start int, stop int, padding int) Segment {
	return Segment{Start: start, Stop: stop, Padding: padding}
}

func (s Segment) Len() int { return s.Stop - s.Start + s.Padding }
func (s Segment) WithStop(v int) Segment { return NewSegment(s.Start, v, s.Padding) }
```

- The properties are fields named as in a final class: `seg.start` is `seg.Start`, no getter; a `private` one is unexported; a property that implements an
  interface property (`override val name: String`) is the field `name_` with the method `Name()`, as in a final class. Members have value receivers, so the
  value satisfies the interfaces it implements.
- `Segment(1, 4)` is `NewSegment(1, 4, 0)` (defaults filled at the call); the constructor is the literal, or with an `init` block (`require(from <= to)`) makes
  `r := Range{From: from, To: to}`, runs the block on `r` and returns it.
- A parameter, result, local, property of a class, element is the value: `List<Segment>` is `[]Segment`, `MutableList<Segment>` `*[]Segment`,
  `Array<Segment>` `[]Segment`, `Map<K, Segment>` `map[K]Segment`, one array of values (no object per element); as `T` of a generic declaration the Go type
  argument is `Segment`. A `var text: Segment` property of a class is a field of the struct: `t.value = t.value.withStop(5)` writes the field.
- `Segment?` as the whole type of a local, a parameter or a property is `rt.Opt[Segment]`, the value and a flag (P-348, ADR-0055 phase 2): no box,
  so a `Segment?` value allocates nothing. `null` is `rt.None[Segment]()` (a `var` that starts null needs no initialiser: the zero
  Opt is null), a value is `rt.Some(s)`, `x == null` is `x.IsNull()`, `x!!` is `x.Get()` (a `NullPointerException` for null), a smart-cast read and `?.` read
  `x.Value()`, `x == y` is Go's `==` of the two Opts (or `rt.EqOptEquals` where the value compares with `Equals`), `val s = x as? Segment` of an `Any`
  is `rt.AsOpt[Segment](x)`, `println(x)` and templates print the value or `null`.

- **A `Segment?` result is the Go results `(Segment, bool)` (P-374, ADR-0055 phase 2 follow-up).** A function, member or interface method whose result is
  `Segment?` returns the value (the zero `Segment{}` for null) and whether there is one, Go's comma-ok: two results come back in registers, where an
  `rt.Opt[Segment]` result is returned through memory and copied again by every `Value()` (in P-374's micro-benchmark the callee went from 60 to 19
  instructions, a caller that tests the result and reads a field from about 20 to 5 ns). Overrides and implementations have the same results (as for an `rt.Opt`
  result, the members they override decide); not affected: a property's getter (the Opt of its field), an `operator`, `inline`, `suspend` or `@Throws`
  function, a lambda, a local function, a member of a `fun interface`. The Kotlin source does not change; the exported Go signature does.

  ```go
  func Find(xs []Segment, start int) (Segment, bool) {
  	for _, s := range xs {
  		if s.Start == start {
  			return s, true
  		}
  	}
  	return Segment{}, false
  }
  ```

  | Kotlin | Go |
  |---|---|
  | `return s` (a non-null value), `return null`, also in the branches of an `if` / `when` and as an expression body | `return s, true`, `return Segment{}, false` |
  | `return g()` of a function with the same results | `return g()` |
  | `return x` (any other `Segment?`, also inside a `try`) | `return x.Values()` |
  | `val b = f()` read by null tests and smart casts (also the temporaries of `f()?.stop`, `f() ?: d`, `f()?.let { }`, `when (val b = f())`) | `b, ok := f()`; `b != null` is `ok`, `b.stop` is `b.Stop` |
  | another read of that `b` (passed on as a `Segment?`, `b!!`, `==`, a template, a copy) | `rt.MakeOpt(b, ok)`, the Opt, made where it is read |
  | `f()` as an argument, `f()!!`, `f() == null`, a `var` that holds it, `f()` as a statement | `rt.MakeOpt(f())`, `rt.MakeOpt(f()).Get()`, `rt.MakeOpt(f()).IsNull()`, `f()` |
  | `::f`, `obj::f` | an adapter that boxes for the function type: `func(p0 int) *Segment { return rt.MakeOpt(F(p0)).Ptr() }` |

  A local that an object expression captures keeps its Opt (`b := rt.MakeOpt(f())`). `rt.MakeOpt` and `Values` inline and allocate nothing; a null Opt is
  always the zero Opt, so Go's `==` of two of them stays Kotlin's `==`. Golden `value_class_nullable_result`.

  Inside another type it stays the box `*Segment` (D12): `List<Segment?>` is `[]*Segment`, `Map<K, Segment?>` `map[K]*Segment`, `Pair<Segment?, Int>`,
  `Array<Segment?>`, a `vararg`, a type argument (`Box<Segment?>`, a generic `fun <T> f(t: T)` given a `Segment?`) and a function type (`(Segment?) -> Int`, the
  parameters of a lambda and of a local function). The conversions at the boundary are `o.Ptr()` (which boxes) and `rt.OptBox(p)`; `Any?` takes the value
  (`o.Any()`), an interface the value class implements `rt.OptValue[Sized](o)`; a reference `::find` to a function with an Opt in its signature is an adapter
  func. Some declarations keep the box because their Go form is fixed by something else: an override of a member whose `Segment?` is a `T` (`Source<T>.get()`
  in `class SegSource : Source<Segment?>`), a member of a `fun interface`, the constructor and properties of an enum class, and a property of the class's own type (`value class Chain(val v: Int, val next:
  Chain?)` has a `*Chain` field, a struct cannot contain itself; its constructor parameter takes that box). A value class with one property keeps the box
  `*UserId` (Q812).
- `a == b` is Go's `==` when every field compares in Go as Kotlin's `equals` does (integers, `Char`, `Boolean`, `String`, enums, value classes of that kind,
  ADR-0024's key-struct rule); with a `Double` / `Float`, a nullable, a class, an interface, `Any` or a collection field it is the generated `a.Equals(b)`
  (Go's `==` would compare NaN / -0.0 by IEEE, a pointer by identity, or panic on an uncomparable dynamic type). `toString` (`Segment(start=1, stop=4, padding=0)`),
  `hashCode` and `equals` are the members Kotlin generates.
- `Set<Segment>` / `Map<Segment, V>` are Go map keys when `==` is Go's (above), else stored by `hashCode` / `equals` (P-25); a data class key struct or a
  `Pair` key may contain such a value.
- `x is Segment`, `x as Segment`, `x as? Segment` of an `Any` are type assertions on the value type; a `when (x) { is Segment -> }` is a type switch.
- **No `copy` and no `componentN`** (Kotlin's full value classes have neither): write `withX` members, or `operator fun component1() = start`. `===` of two
  values is a Kotlin error.
- **Costs.** A value is copied at every call, assignment and element read (Go passes small structs in registers; keep a value class to a few words, a big one is
  better a class). Given as `Any` or an interface (`val v: Sized = label`), the value is copied into the interface, on the heap when it escapes, where a class
  allocated once. `Segment?` is free as an `rt.Opt[Segment]` (above, a value one word bigger than `Segment`); where it is a box (`List<Segment?>`, a type
  argument, a function type) each non-null value that escapes is a heap allocation. A `var` property of a struct value type written by one goroutine and read by
  another can tear (a multi-word write; on the JVM a reference write is atomic): synchronise it (Q816).
- Goldens `value_class_multi_field` (with a `.escape` file: no `&Segment{...}`, the slices of values stay on the stack, `find`'s `Segment?` does not move to
  the heap), `value_class_multi_field_uses`, `value_class_multi_field_unsupported`, `value_class_multi_field_nullable` (every operation and boundary of
  `Segment?`, with a `.escape` file) and `value_class_multi_field_nullable_members`.
- `require` in `init` (a failing precondition) needs the exception and precondition work (S4-02, S2-09); the golden has the passing case only.

- **`@JvmInline` and the other `kotlin.jvm` names (P-411, Q801; P-422, Q1048).** `@JvmInline value class X(val v: Int)` compiles unchanged, as on the JVM: the annotation is the no-op `kotlin.jvm.JvmInline`, and a `value class` is the same Go type with or without it (golden `jvm_inline_value_class`). `kotlin.jvm.*` is a default import, as in Kotlin/JVM, so `@JvmInline`, `@JvmStatic`, `@JvmField`, `@JvmOverloads` and `@JvmName("x")` resolve without an import; the last four are no-ops too (golden `stdlib_followups_q1047`). The `kotlin.JvmInline` alias of P-411 is gone (`kotlin.jvm.JvmInline` is the name). Other `kotlin.jvm` APIs (`@Synchronized`, `@Volatile`) do not exist.

### Lambdas with receiver and builders (S3-15)

A function type with a receiver (`Html.() -> Unit`) is a Go function whose first parameter is the receiver. A lambda with a receiver is a
function literal whose receiver is named `this`:

```go
func Html_2(init_ func(*Html)) *Html { h := NewHtml(); init_(h); return h }

page := Html_2(func(this *Html) {
    this.Head(func(_this1 *Tag) { ... })   // a lambda nested in another receiver lambda: _this1, _this2, ...
})
```

- Inside the lambda, an implicit member access is a call on the receiver (`title("x")` is `this.Title("x")`); `this@html` names the outer receiver
  (`_this1` when the two are nested), `this` names the innermost one.
- A receiver lambda stored in a value is called as `t.f()` or `f(t)`; a local extension function (`fun Tag.shout()`) takes its receiver first.
- `apply`, `with` and `run` are inline (S2-02) and need no closure. `@DslMarker` is declared (`annotation class` declarations of the user have no Go
  form) and is checked by the frontend.
- A captured `var` is captured by reference (a Go closure); the builder's state is what the lambdas change.
- A context parameter (`context(...)`) is reported unsupported.
- The Go name of the function type is `func(*Html)`: Go function types have no parameter names, so the `this` of the lambda appears in its literal
  only (Q120).

### Delegation and `lazy` (S3-16)

`class C(b: Base) : Base by b` stores the delegate in a field of its own (`base_`, the lower-case interface name with `_`). Each member of `Base`
that `C` does not override is forwarded to it: `c.base_.Twice()`. An override wins, and a default method of `Base` is called on the delegate
(`Wrap.twice` calls `b.twice()`, whose `greet()` is `b`'s). The delegate is set by the constructor, in declaration order with the other initialisers.

- **The interface may be a Go interface (P-584):** `class Twice(val r: Reader) : Reader by r` with `go.io.Reader`, for a parameter, a property, an expression (`Reader by newReader(s)`), an `object`, and several interfaces in one class, with overrides beside it. Go code takes the class: its Go method hands the call on as it is, `func (t *Twice) Read(p []byte) (int, error) { return t.R.Read(p) }`, so Go sees every result of the delegate, also a count together with an error. Kotlin code calls the member (`t.read(p)`, which throws).
  - In an **open** class the Go method calls the Kotlin member, so that the override of a subclass runs: there a failed call returns zero values and the error, as for any Kotlin class that implements a Go interface.
  - A generic class that delegates is reported when a method of the interface needs a conversion or has an `error` (`class Gen<T : Reader>(t: T) : Reader by t`), as for a class that writes the methods (P-115).
  - Goldens `go_iface_delegation`, `go_iface_delegation_more`, `go_iface_delegation_packages`.

`val x: T by lazy { ... }` is a field of the class (`x_ *rt.Lazy[T]`, set in the constructor to `rt.NewLazy(func() T {...})`) and the getter
is `c.x_.Get()`. The initialiser runs on the first read; the later reads return that value, and a read from two goroutines computes it once
(rt/lazy.go holds a lock for the computation, as Kotlin's default mode does). A `lazy` in an `object` is the same, behind the object's accessor.

- Other property delegates (`by Delegates.observable`, `by map`, a user `getValue` / `setValue`) are reported unsupported.
- A **local** `val x by lazy { ... }` inside a function is reported unsupported (won't fix, 2026-12-24): only a property of a class or an object and a top-level property can be
  delegated. Keep the Lazy in a plain local and read its `value`: `val x = lazy { load() }`, then `x.value`. It runs on the first read and once, as the delegate would.
- Why not Go's `sync.Once`: it counts a call that panics as done, so a second read after a failed initialiser would return the zero value. Kotlin runs the initialiser again.
- A top-level `val x by lazy { ... }` (S3-24) is a package variable holding the Lazy (`var Top = rt.NewLazy(func() int {...})`), initialised
  with the package, and its getter is `Top.Get()`: the initialiser runs on the first read, not at start-up. Go's package initialisation order
  does not matter here, since no initialiser reads the Lazy.
- The exception rule of Kotlin's `lazy` (an initialiser that throws runs again on the next read) is kept by rt/lazy.go and tested in Go; the Kotlin
  test waits for `throw` (S4-02).
- `lazy(mode, init)` (S3-28) takes a `LazyThreadSafetyMode`: `SYNCHRONIZED` and `PUBLICATION` make the locked `rt.NewLazy` (PUBLICATION is
  stronger than Kotlin's contract), `NONE` makes `rt.NewLazyUnsynchronized` (no lock). The stdlib's `lazy` is an inline function that
  branches on the mode, so the Go is `if _t1 == rt.LazyThreadSafetyModeNone { ... rt.NewLazyUnsynchronized(...) } else { ... rt.NewLazy(...) }`.
  `LazyThreadSafetyMode` is an rt type, not generated code: `type LazyThreadSafetyMode int` with the entries `rt.LazyThreadSafetyModeSynchronized`,
  `...Publication`, `...None` (rt/lazy.go, the ordinals of Kotlin). Its `==` is the Go `==`, its text (`println(mode)`) is the name (rt's `String()`), and `when` over the modes works. `name`, `ordinal`
  and `values()` of the stdlib enum are reported unsupported; the other stdlib enums (`AnnotationTarget`) have no Go type yet.

### Sealed types and `when` (S3-07, [ADR-0002](adr/0002-inheritance-lowering.md))

A `sealed interface` is a Go interface with the unexported marker method of its name; every class that is a direct or indirect subtype has the marker,
so a type that is not in the hierarchy cannot be one. A `sealed class` is an open class (ADR-0002) that is not constructed on its own.

```kotlin
sealed interface Expr
class Num(val v: Int) : Expr
object Nil : Expr
fun eval(e: Expr): Int = when (e) { is Num -> e.v; Nil -> 0 }
```
```go
type Expr interface{ isExpr() }
func (n *Num) isExpr() {}
var Nil = newNil()                     // an object is a pointer to its struct
func Eval(e Expr) int {
	switch e := e.(type) {
	case *Num:
		return e.V
	case *nil_:
		return 0
	default:
		panic(rt.Unreachable())
	}
}
```

- A `when` over a subject whose branches are type tests (`is T`) or identity tests of objects (`Nil ->`) is a type switch. A branch with one type
  narrows the subject: its reads are the bound variable (`e` above). A branch with several types (`is A, is B`) keeps the type of the subject.
- The binding is only declared when a branch reads it (Go rejects an unused binding).
- A `var` subject that a branch assigns (`var v: Any = x; when (v) { is Int -> v = v + 1; else -> {} }`, also inside a lambda of the branch) is bound to a fresh
  `_t<n>` (`switch _t1 := v.(type)`), so the assignment writes the variable, not the binding; the branch that assigns reads the subject with an assertion per use
  (`v = v.(int) + 1`), so a read after the assignment sees the new value. A `val`, a parameter or a `var` that no branch assigns keeps `switch v := v.(type)`
  (P-351, golden `when_is_var_subject_assign`).
- A subject that Kotlin smart casts to a final class (`if (s is Sq) when (s) { is Circle -> ...; else -> ... }`, the frontend warns that the test is always false) is
  switched on as an `any`: `switch any(s).(type)`; a nullable one is `rt.IfaceOrNil[any](s)` (null matches no type), a box `Int?` is its value or nil (`rt.AnyOrNil`), so each
  branch gives Kotlin's answer (P-211).
- A subject that is a value of a type parameter (`fun <T> g(t: T) = when (t) { ... }`) is switched on as `rt.Erase(t)`: `T = Circle?` holding null is the nil
  interface (it matches `nil` of an `is Sq?` branch, not `case *Circle:`), `T = Int?` its value (`case int:` matches it). A `T` bounded by a non-null class of the
  program stays `any(t)` (P-218, golden `type_param_operand_erase`).
- A branch `is T?` takes a null subject, as in Kotlin: its case lists `nil` (`case *Sq, nil:`, `case int, nil:` for `is Int?`; `is Nothing?` is `case nil:`), and its
  body reads the subject as the `T?` (`rt.AsOrNilCast[*Sq](s, "Sq")`), not through the binding. The first branch that matches wins, as in Kotlin: only the first
  `is T?` lists `nil`, and a type that an earlier branch already tests is left out of a later case (Go rejects duplicate cases; `is Sq -> ...; is Sq? -> ...` is
  `case *Sq:` and `case nil:`). A `when` whose later conditions read the smart-cast subject (`is Sq? -> ...; is Circle -> ...`: Kotlin knows the subject is not null
  after the first branch) and `!is T?` stay an `if` chain with `rt.IsOrNil` (P-216, golden `type_switch_nullable_branch`).
- The synthetic `else` that the frontend adds to an exhaustive `when` is dropped when the branches name every subtype; when an earlier `return` ruled one out
  (`if (s is Dot) return` before `when (s) { is Circle -> ..; is Square -> .. }`) it stays as `default: panic(rt.NewNoWhenBranchMatchedException(nil, nil))` (P-261, see `when`). A type switch that ends a function with a result gets
  `default: panic(rt.Unreachable())`, the only default that Go needs. A missing subtype is a Kotlin error (the `sealed_missing` golden).
- Sealed hierarchies with nested sealed interfaces and sealed classes with state are supported; the subtypes are plain classes and objects in this
  section (data classes wait for S3-02, and cross-package sealed hierarchies are not part of the POC).
- An `object` is a pointer to its struct (`*Nil`), so it has a Go type of its own (an object may extend the sealed class itself, P-16).

### Operators (S3-11)

An operator of a class of the user's code is a method call. The names are the operator's function names in Go (`plus` is `Plus`):

| Kotlin | Go |
|---|---|
| `a + b`, `a - b`, `a * b`, ... (`operator fun plus`) | `a.Plus(b)`, `a.Minus(b)`, `a.Times(b)` |
| `-a` (`unaryMinus`) | `a.UnaryMinus()`; of a named Go integer or float type such as `time.Duration` it is Go's `-a` (P-545) |
| `a < b`, `a > b`, ... (`compareTo`, `Comparable<T>`) | `a.CompareTo(b) < 0`, ... |
| `a[i]`, `a[i] = v` (`get`, `set`) | `a.Get(i)`, `a.Set(i, v)` |
| `a[i] += v` | `_t1 := a; _t2 := i; _t1.Set(_t2, _t1.Get(_t2)+v)`: the receiver and the index are evaluated once |
| `a += b` (`plus`, a `var`) | `a = a.Plus(b)` |
| `a += b` (`plusAssign`) | `a.PlusAssign(b)` |
| `a(x)` (`invoke`) | `a.Invoke(x)` |
| `x in a`, `x !in a` (`contains`) | `a.Contains(x)`, `!a.Contains(x)` |
| `a++`, `++a` (`inc`) | `a = a.Inc()` |
| `for (x in c)` (`iterator`, `hasNext`, `next`) | `_t1 := c.Iterator(); for _t1.HasNext() { x := _t1.Next(); ... }` |
| `val (a, b) = v` (`component1`, `component2`) | `_t1 := v; a := _t1.Component1(); b := _t1.Component2()` |
| `operator fun Int.times(v: V)` (extension) | `Int_times(i, v)` (S3-10 naming) |

- `compareTo` is the library supertype of S3-11 (Comparable). A class of the user's code that implements `kotlin.collections.Iterator<T>` or
  `Iterable<T>` (S3-19) has the Go methods of the rt interfaces (`rt.Iterator[T]`, rt/iterator.go): `next()` is `Next()`, `hasNext()` is
  `HasNext()`, `iterator()` is `Iterator()`. The loops over them are the ones above: `for (x in it)` over an iterator is `it.HasNext()` / `it.Next()`
  (the stdlib's `Iterator<T>.iterator()` is the `@GoIntrinsic("$0")` identity: the iterator itself, no copy, so a partly read iterator goes on where it was; `it.withIndex()` is `rt.IteratorWithIndex(it)`, which counts from 0 what is left, P-675; also the iterator of a range or a string kept as a value, P-674: `(a..b).iterator()` is `rt.RangeIterator[int](a, b, 1)`, `"ab".iterator()` walks a `[]rune`. These are `Iterator<T>`; `IntIterator`, `CharIterator`, ... are no types of the dialect), and `for (x in obj)` over an `Iterable` class calls its `Iterator()`.
- An interface of the user's code that extends `Iterable<T>` / `Iterator<T>` embeds `rt.Iterable[T]` / `rt.Iterator[T]` in its Go interface (`type Squares interface { rt.Iterable[*Sq] }`, P-209), so a
  value of it is an `Iterable` / `Iterator` value, `for (s in squares)` and `squares.iterator()` work, and its implementers have the methods; the same for an abstract class
  that leaves `iterator()` (or `hasNext()` / `next()`) to its subclasses (golden `user_iterable_interfaces`).
- `Iterable<T>` as a type is the Go interface `rt.Iterable[T]` (Q124, ADR-0021): a class of the user's code that implements it is a value of that type (`val xs: Iterable<Int> = Bag()`),
  a `List` or `Collection` given where an `Iterable` is expected is wrapped (`rt.SliceIterable[int](xs)`, no copy; a `Set` is reported); a `MutableList` is the view `rt.PtrIterable[int](ml)`, which reads the list each time it is iterated, so an element `add`ed (or removed) later is seen through the `Iterable` as in Kotlin, and `==`, `hashCode` and `toString` of the `Iterable` are the list's (P-215). Elements of a wider type are converted as they are read (`rt.WidenIterable[Shape, *Sq](rt.PtrIterable[*Sq](ml))`, also `Int` as `Int?`); elements that cannot be converted that way (a box into `Any?`, tuples, nested collections of another Go type) are reported as for a `List`. A `MutableList` inside a tuple of other type arguments is reported (build the tuple with the target type: `Pair<Iterable<Int>, String>(ml, "a")`). `for (x in xs)` over an `Iterable` value calls `Iterator()`, `HasNext()`, `Next()`; over the view of a `MutableList`, an iterator ends at the length the list had when it was made, so a loop that appends to what it walks ends (Kotlin's `next()` throws `ConcurrentModificationException`; its `hasNext()` is `true` after an `add`, here `false`). A value typed `List` is never wrapped. A call of `iterator()` on a library collection (`list.iterator()`) has no Go mapping yet. A `var` of an `Iterable` type, local or top-level, is declared at that type even when its first value is a list (`var v: Iterable<Shape> = listOf(...)` is `var v rt.Iterable[Shape] = rt.SliceIterable[Shape](...)`; P-217 for a top-level one), so `v = bag` later assigns another `Iterable`; after `v = listOf(...)` Kotlin smart casts `v` to the `List`, and `v` given where its own `Iterable` type is expected is the variable itself (P-211). `println(xs)`, `print(xs)` and `"$xs"` of an `Iterable` print it as Kotlin does, null as `null`, and the everyday calls (`sumOf`, `count`, `any`, `all`, `map`, `filter`, `first`, `toList`, `joinToString`, ...) take an `Iterable` receiver (P-214, see [Aggregates and search](#aggregates-and-search-s2-05)).
- The operators of the standard library types are the mappings of S1-01 and S2-03; the `==` of references is in the section above.

### Generics (S3-13, ADR-0003)

Generic classes, interfaces and functions are Go generics, see [ADR-0003](adr/0003-generics.md) for the reasons.

```kotlin
class Box<T>(val v: T) {
    fun get(): T = v
    fun <R> map(f: (T) -> R): Box<R> = Box(f(v))
}
fun <T : Comparable<T>> max(a: T, b: T): T = if (a > b) a else b
```

```go
type Box[T any] struct{ V T }
func NewBox[T any](v T) *Box[T] { return &Box[T]{V: v} }
func (b *Box[T]) Get() T { return b.V }
func Box_map[T, R any](b *Box[T], f func(T) R) *Box[R] { return NewBox(f(b.V)) }
func Max[T any](a T, b T) T { if rt.Compare(a, b) > 0 { return a }; return b }
```

| Kotlin | Go |
|---|---|
| `class Box<T>`, `interface Source<T>` | `type Box[T any] struct`, `type Source[T any] interface`; a class that implements `Source<Int>` satisfies `Source[int]` |
| `Box<Int>`, `Box<Circle>`, `Stack<Box<Int>>` | `*Box[int]`, `*Box[*Circle]`, `*Stack[*Box[int]]` |
| `fun <R> map(...)` as a member of a final class | package function `Box_map[T, R any](b *Box[T], ...)`; `b.map { }` is `Box_map(b, ...)` |
| `T : Shape`, `where T : A, T : B` | `[T Shape]`, `[T interface{ A; B }]` (an interface or open class of the program) |
| `T : Comparable<T>` | `[T any]`; `a > b` and `a.compareTo(b)` are `rt.Compare(a, b)`, which orders `Int`, `String`, `Char`, `Double`, enums and classes with `compareTo` |
| `T` | the Go type `T` |
| `T?` as a whole type (field, parameter, result, local) of a generic declaration | `rt.Opt[T]`: `null` is `rt.None[T]()`, `x == null` is `rt.IsNil(x)`, `x!!` is `x.Get()`; a caller outside sees the Kotlin type (`Int?` is `b.V.Ptr()`; a type argument whose Go type has a nil, a class, a collection or an array, is the value: `uncheckedOrNull<ByteArray>(b)?.size` reads `.Value()`, a `[]int8`, P-414, Q589), the conversion is at the boundary (Q112, ADR-0021) |
| `Box<Int?>` | `*Box[*int]`; `Box<Shape?>` is `*Box[Shape]` |
| `Unit` as a type argument | `struct{}` (`Box<Unit>` is `*Box[struct{}]`, the value `Unit` is `struct{}{}`). A list of it is a `[]struct{}` (P-648): `xs.map { println(it) }`, `awaitAll()` of jobs without a value; for the effect alone `forEach` is the shorter Go; an array of it too, and `==`, `toString()`, `hashCode()` of the value work (P-662). Reported: `Unit?` (so `getOrNull()` of a `Result<Unit>`: use `isSuccess` or `exceptionOrNull()`), a map with `Unit` values (its Go type is the one of a set), a set of `Unit`. Goldens `list_of_unit`, `list_of_unit_uses`, `list_of_unit_suspend`, `list_of_unit_unsupported`, `unit_value_operations` |
| a lambda or function value without a result where the declaration has a function that returns a type parameter (P-662): `run2 { println() }` of `fun <T> run2(f: () -> T): T`, `sequenceOf(1).map { println(it) }`, `lazy { println() }`, a `fun interface Act<T>` | a `func() struct{}` that ends with `return struct{}{}` (`return@run2` is one too). A function is wrapped: `run2(::f)` is `Run2[struct{}](func() struct{} { f(); return struct{}{} })`, a call that makes one (`run2(make())`) runs once. The other way round, a `() -> T` read as a `() -> Unit` (`val f: () -> Unit = box.action`) is wrapped too. Every other lambda, and an inlined one, stays a `func()`. Reported: such functions in a list or a map that exists already (`all(fs)` with `fs: List<() -> Unit>`; write `all(listOf({ ... }))`), and a `() -> T?`. Goldens `unit_result_*` |
| a class or object that fills in `Unit` and overrides such a member (P-696): `class C : Cmd<Unit> { override fun exec() { } }` of `fun exec(): T`, `override fun on(f: () -> Unit)` of `fun on(f: () -> T)` | the member has the Go signature of the interface: `func (c *C) Exec() struct{}` that ends with `return struct{}{}`, `On(f func() struct{})`. A call that reads no result stays `c.Exec()`. All members of one override group have it, also one inherited from a class that knows nothing of the interface (`class D : B(), Cmd<Unit>`: `B.exec`), and an interface without type parameters that the same class implements with that member. A reference (`c::exec`) or the parameter `f` where a `() -> Unit` is expected is wrapped. Classes that fill in no `Unit` are unchanged. Goldens `unit_type_argument_members`, `unit_type_argument_overrides`, `unit_type_argument_hierarchy`, `unit_type_argument_properties` |
| `a == b` of two `T` | `rt.EqualsNulls(a, b, rt.NullsAll, rt.NullsAll)` (a nil slice or map in a `T` is `null`, P-405; `rt.Equals(a, b)` for a `T` that cannot be a collection, `T : Comparable<T>`); `"$x"` of a `T` is `rt.ToStringNull(x)` (a nil slice or map prints `null`, P-416; `rt.ToString(x)` for a `T` that cannot be a collection) |
| `a === b`, `a !== b` with an operand of a type parameter `T` (P-447, NG-001) | `rt.Same(a, b)`: the identity of the object for classes (also one with `equals`), lists, arrays, maps and functions; a value type has no identity in Go, so numbers, strings, enums and value classes (also `Int?`) are the same when they are equal, as small boxes are on the JVM; two reads of one Go error are the same. A `T` bounded by a class of the program (`T : Shape`) is a pointer or an interface: `any(a) == any(b)`. In an `inline` function the type argument decides: classes and interfaces only, as for `===` outside of generic code |
| `Box<*>`, `Box<out X>` of a generic final, open, abstract or sealed class | the generated interface `BoxAny`, declared in the class's Go package (`lib.BoxAny` from another package, P-391) (the class's unexported marker `isBox()` first, then the members with `any` in the `T` positions: `b.get()` is `b.GetAny()`); `x is Box<*>` is `x.(BoxAny)`, nominal through the marker, which only instantiations of `Box` (and subclasses of an open `Box`) have: another class with the same erased members, or any value for a class without such members, is no `Box<*>` (P-361); a `Box<Int>` is assignable to it; `b as Box<Int>` is `rt.As[*Box[int]](b, ...)` (Q113, ADR-0021); `Box<out X>` reads a `T` result back as `X` |
| `Box<in X>`, `Box<*>` of a generic interface | `any`; pass it around and cast it back; member access and `is` are reported |
| `is Box<Int>` | impossible: the type argument is erased, as on the JVM (the frontend reports it) |
| `List<out Shape>` | `[]Shape` (the projection repeats the `out` of `List`) |
| `List<Circle>` given as `List<Shape>` | `rt.WidenList[Shape](cs)`: a copy into the target slice; a change of a source `MutableList` made later is not seen by the copy (Q88, ADR-0021) |
| `val xs: List<Shape> = listOf(Circle())`, `val m: Map<String, Double?> = mapOf("a" to 1.5)`, `val s: Set<Shape> = setOf(Circle())` | a literal (`listOf`, `emptyList`, `setOf`, `mutableSetOf`, `emptySet`, `mapOf`, `mutableMapOf`, `emptyMap`) whose element types Kotlin infers narrower is made at the expected type: `[]Shape{NewCircle()}`, `map[string]*float64{"a": rt.Ptr(1.5)}`, each element converted, no copy (P-202) |
| `Set<Circle>` given as `Set<Shape>` (not a literal) | reported: the Go types differ (`map[*Circle]struct{}` / `*rt.HashSet[Shape]`), a set is not copied implicitly; copy it with `s.map<Circle, Shape> { it }.toSet()` (P-201) |
| `Iterable<Circle>` (a value of the stdlib type) given as `Iterable<Shape>`, also `Iterable<T>` with `T : Shape`, in a function type `() -> Iterable<Circle>` as `() -> Iterable<Shape>` and as a tuple component | `rt.WidenIterable[Shape, *Circle](xs)` (`rt.WidenIterable[Shape, T]`), the view of a class that implements `Iterable` below: no copy, each element widened as it is read, null stays null, `==` / `toString()` and type tests see the source. Elements `rt.Widen` cannot convert (`Iterable<Int?>` as `Iterable<Any?>`, tuples, `Iterable`s of other elements, a `T` that may be a box) are reported (P-210, golden `stdlib_iterable_widening`) |
| `() -> MutableList<Int>` as `() -> List<Int>`, `() -> List<Circle>` as `() -> Iterable<Shape>`, `(Iterable<Shape>) -> Int` as `(List<Circle>) -> Int` | the adapter converts the collection as a single value is converted: `*f()` (the slice of the `MutableList`), `rt.SliceIterable[Shape](rt.WidenList[Shape](f()))`, a `MutableList` as an `Iterable` the view `rt.PtrIterable[int](f())` (P-215), nil stays nil; a collection with no conversion (a `Set` of other elements, a `Set` as an `Iterable`) is reported (P-201) |
| `class Bag : Iterable<Sq>` given as `Iterable<Shape>` (a result, an argument, a local, a function type `() -> Bag` as `() -> Iterable<Shape>`, a tuple component) | `rt.WidenIterable[Shape, *Sq](b)`: a view, not a copy; each `Iterator()` asks the class for a new iterator and each element is widened as it is read, so a later change of the class is seen; null stays null. `==`, `hashCode()` and `toString()` are the class's, and an `is` / `as` / smart cast of an `Iterable` to a class of the program sees the class (`rt.Unview`: `shapes is Bag`, the smart cast after `v = bag`). Limit: a test of the view through an `Any` (`val a: Any = shapes; a is Bag` is false). Elements `rt.Widen` cannot convert (`Iterable<Int?>` as `Iterable<Any?>`, tuples, functions or collections of another Go type) are reported (P-208). An interface of the program that extends `Iterable<Sq>` is viewed the same way (P-209) |
| `class SqIt : Iterator<Sq>`, `ListIt<Sq>` of `class ListIt<T> : Iterator<T>`, an interface that extends `Iterator<Sq>`, a stdlib `Iterator<Sq>` or `Iterator<T>` with `T : Shape`, given as `Iterator<Shape>` (a result such as `override fun iterator(): Iterator<Shape> = ListIt(listOf(Sq(5)))`, an argument, a local, a `var`, a function type, a tuple component, an element of a list literal) | `rt.WidenIterator[Shape, *Sq](it)`: a view, not a copy; `hasNext()` / `next()` are the iterator's, so its state is shared (a `next()` of either is seen by the other), and each element is widened as it is read; null stays null. A `var` of an `Iterator` type (local or top-level, P-217) is declared at that type when its first value is another class, so a later value of another class can be assigned. Elements `rt.Widen` cannot convert (`Iterator<Int?>` as `Iterator<Any?>`, tuples, `Iterator`s of other elements, a `T` that may be a box) are reported (P-213, goldens `user_iterator_widening`, `user_iterator_widen_unsupported`). Not yet: `is` / `as` / a smart cast of an `Iterator` value to a class (`it is SqIt`, `v.next()` after `v = ListIt(...)` reads the smart cast), and `println` / `==` of an `Iterator` value |
| `List<T>` of a type parameter given as `List<Shape>` / `Iterable<Shape>`, also inside a function type (`fun <T : Shape> f(g: () -> List<T>): () -> List<Shape> = g`) | `rt.WidenList[Shape](xs)` when every `T` converts: the target is an interface or open class of the program, or `Any` with a bound that is not nullable (`T : Any`); otherwise (`fun <T> f(xs: List<T>): List<Any?>`, where a `T` may be a box) reported. `Iterable<T>` as `Iterable<Shape>` is `rt.WidenIterable` under the same rule (P-210); `Set<T>`, `Map<K, T>` as the same collection of `Shape` are reported (P-208) |
| a container of `S` where one of `T` is expected, `S : T`, both type parameters (P-620) | `Iterable<S>` as `Iterable<T>` (also a `Set<S>`) is the view `rt.WidenIterable[T, S](xs)`; a `List<S>` / `Collection<S>` is copied (`rt.WidenList`), as is the spread `*arr` of an `Array<S>` into `vararg T`; `Sequence`, `Pair` of the values, and function types of the values are converted as for any two types. Anything else has two Go types and no copy that the program could not see, so it is a diagnostic that names the copy: `Map` / `LinkedHashMap` (`mapValues<K, S, T> { it.value }`), `Set` (`map<S, T> { it }.toSet()`), `Array`, `MutableList`, `List<List<S>>`, `List<Map<K, S>>`, a `Pair` of containers, a class with `out` |

- Go infers the type arguments of a call when it can; they are written when it cannot (`EmptyBox[*int]()`, `Show[int64](3)`, `Drain[int](counter, 3)`). Go infers no interface from a typed value of another Go type, so an argument that goes to a `T` instantiated with an interface keeps them (P-394): `addTo(xs, l)` with `xs: MutableList<Any>` and `l: Long` is `AddTo[any](xs, l)` (also `addTo(xs, 4L)`, `addTo<Any>(xs, 1.5f)`, `addTo(shapes, circle)` `AddTo[Shape](shapes, c)`, `Bag(xs, l)` `NewBag[any](xs, l)`, a `T?` parameter `rt.Some[any](l)`), while `addTo(ints, 3)` and `addTo(xs, 3)` stay `AddTo(ints, 3)`. Where a stdlib template passes such a value to a Go generic function it is converted to the interface: `xs.add(0, l)` is `slices.Insert(xs, 0, any(l))`, `m.getOrDefault(k, l)` `rt.GetOrDefault(m, k, any(l))`, `shapes.add(0, c)` `slices.Insert(shapes, 0, Shape(c))`; `l in xs`, `xs.indexOf(l)` and `xs.remove(l)` are `rt.ListContains(xs, l)` / `rt.ListIndexOf(xs, l)`, which take an `any`.
- A type parameter is the Go type parameter of the same name; a `fun <T>` inside `class Box<T>` is `T_` in the lifted function.
- **Bounds.** The bound of a type parameter is the constraint of the Go one when it is an interface or an open class of the program (`fun <T : Shape>` is `[T Shape]`) or an **interface of a Go package** (P-570): `fun <T : Reader> f(r: T)` with `go.io.Reader` is `func F[T io.Reader](r T)`, and `r.read(b)` calls the method on the value. The type argument is any class that has the methods: a Go struct (its pointer, `F(strings.NewReader("a"))`), a Kotlin class that implements the interface, another type parameter with the bound (`<R : Reader, T : R>` is `[R io.Reader, T io.Reader]`). Several bounds (`where T : Reader, T : Closer`) are one interface that embeds them. A Go type that is no interface is reported as a bound. Goldens `go_iface_type_bound*`.
- A type parameter that a declaration only hands on to one that uses it as a map key or set element is `comparable` as well (`fun <T> seen() = Seen<T>()`, P-550).
- `class Cache<T> { var last: T? = null }` takes any type argument, `Cache<Int>` included (`rt.Opt[T]`, ADR-0021). Only a `T?` inside another type (`List<T?>`) keeps the old limit: such a declaration needs a type argument that has `nil` in Go (`Nest<Int?>`, `Nest<Shape>`, not `Nest<Int>` or `Nest<String>`; reported with its position).
- **`A?` as the type argument of a supertype (P-510).** `class Z<A>(val xs: List<A>) : P<A?>` is such a declaration too: an `A?` in the type arguments of a supertype (also `P<List<A?>>`, a base class, `P<A?> by b`, a supertype of a supertype) counts like the one of `List<A?>`. In Go `Z[A]` implements `P[A]`, so `Z<Int?>`, `P<Int?>` in Kotlin, is `Z[*int]`, a `P[*int]`, and `Z<Int>` is an error that names the way out: `type argument kotlin.Int for A of Z, which uses it as a nullable type argument such as P<A?> (... write kotlin.Int?, ADR-0021)`. A class or interface (`Z<Shape>`) needs no `?`, its Go type has a `nil`. Kotlin infers `Z<Int>` for `Z(listOf(4))`: write `Z(listOf<Int?>(4))` or `Z<Int?>(listOf(4))`. If only the members of the supertype have to be nullable, implement `Source<A>` whose member is `fun next(): T?`: it takes any type argument.
- **The limit follows a type parameter that is handed on (P-510).** `class Y<B>(xs: List<B>) : Z<B>(xs)`, `fun <B> use(xs: List<B>) = Z(xs).next()` or a `Holder(x)` whose class has a `List<T?>` pass their `B` to such a declaration, so they need an argument with a `nil` as well (`... such as P<A?> in Z, which it is handed on to`). It was not looked at before, and `use(1)` read a null as `0`. A library's header records it (`nullable=A`), also where only a body uses the type. Goldens `supertype_nullable_t*`.
- A generic `open`, `abstract` or `sealed` class follows the inheritance scheme with type parameters: `open class Wrapper<T>` is `Wrapper[T]` (interface) + `WrapperBase[T]` (struct) + `NewWrapper[T]`, and `class IntWrapper : Wrapper<Int>()` embeds `WrapperBase[int]`.
- Not supported, each reported with its position: a generic member of an interface, of an open class, an
  `abstract` / `open` / `override` generic member (Go methods cannot be generic and the lifted function cannot dispatch virtually); a generic local function or lambda; a bound
  that is a final class of the program; `Map<K, V>` / `Set<K>` with a type-parameter key;
  a member access, `is` or `as` on `Box<in X>` or on a generic interface's star projection (`Box<*>` and `Box<out X>` of a class work, ADR-0021); a member through `Box<*>` that has `T` in a parameter.
- A generic user function can call the standard library's inline collection functions on its own type parameter (`xs.map(f)`, `xs.filter(p)`, `xs.lastOrNull()`, `xs.max()` and `xs.sorted()` of a `T : Comparable<T>`, `buildList { }`, S3-23): the inlined body keeps `T` (`result := []R{}`). A comparison of two `T : Comparable<T>` values is `rt.Compare`, `sorted()` of one is `rt.Sorted`.
- `Source<Circle>` is not assignable to `Source<Shape>` in Go, whatever the declared `out` (a generic interface is not copied: the widening of ADR-0021 is for lists and function types).

## Stage S4 · Exceptions

### The exception classes (S4-01, ADR-0006)

`Throwable`, `Exception`, `Error`, `RuntimeException`, `IllegalArgumentException`, `IllegalStateException`, `NullPointerException`, `IndexOutOfBoundsException`, `ArithmeticException`,
`ClassCastException`, `UnsupportedOperationException`, `NoSuchElementException`, `AssertionError` (the failure of a `kotlin.test` assertion, an `Error`) and `GoError` (a Go `error` seen as an exception) are declared in the stdlib and written by hand in `rt/throwable.go`. `GoError.message` is the Go `err.Error()` text as a non-null `String` (P-318: `e.message` is `e.Err().Error()`, no `?: ""` needed) and `GoError.err` is the Go `error` value (typed `Any`); there is no `error()` method on the Kotlin side (P-152, GK-015).
Each has the constructors `()`, `(message)`, `(message, cause)` and `(cause)` (the message of the last is the text of the cause), the properties `message` and `cause`, and `printStackTrace()` /
`stackTraceToString()`.

```kotlin
class AppEx(m: String) : Exception(m)
val e = IllegalStateException("x", RuntimeException("y"))
println(e)                 // IllegalStateException: x
println(e.cause?.message)  // y
```

```go
type AppEx struct{ rt.ExceptionBase }        // the struct of the superclass is embedded
func NewAppEx(m string) *AppEx { a := &AppEx{}; rt.InitThrowable(&a.ThrowableBase, a, rt.Ptr(m), nil); return a }
func (a *AppEx) Kind() string { return "AppEx" }
```

- A Kotlin value of an exception class is the Go interface `rt.Exception` (`nil` is null); every exception is a Go `error` (`Error()` is `Kind: message`, or `Kind` for a null message; the one exception is `GoError`, whose `Error()` is the Go text `EOF`, P-413) with `Unwrap()` = the cause. `e.toString()` and `"$e"` print the same text, `Kind: message` with the simple class name (`IllegalStateException: boom`, not the JVM's `java.lang.IllegalStateException: boom`; P-318, golden `realworld_stdlib_gaps`). `e.equals(x)` of a stdlib exception is its `==` (`rt.Equals`): the identity of the exception, for a `GoError` the Go error it wraps (P-388); `hashCode()` of a stdlib exception is still reported.
  `is Exception` / `!is RuntimeException` are type assertions (`rt.Is[rt.Exception]`).
- The stack is captured when the exception is **constructed**, not when it is thrown; `stackTraceToString()` / `printStackTrace()` print one `at function (file:line)` per frame and the causes after `Caused by:`.
- User classes may extend them (also `open` ones); `override val message` is supported. The printed class name is the Kotlin name without a package (`AppEx`, not `main.AppEx`).
- The arguments of the superclass call may be any expression (P-317, RW-04): `class ApiException(val status: Int, val errors: List<String>) : Exception(errors.joinToString("; "))`,
  a string template, `?:`, `if` / `when`, the `cause` as well (`IllegalStateException("wrapped: ${inner?.message}", inner ?: fallback)`), and the call of a superclass of the
  program (`class Leaf(x: Int) : AppEx(label(x))`) or of another constructor (`: this(xs.joinToString())`). As on the JVM, the arguments are evaluated first (their
  statements open the Go constructor, the builder and the loop of `joinToString` before `rt.InitThrowable(..)`), then the superclass's constructor runs, then the
  property initialisers and `init` blocks of the class. Golden `exception_super_expression`.
- `throw` and `try`/`catch`/`finally` are below (S4-02); the exceptions of the Go runtime (an index out of range, a division by zero) become Kotlin exceptions with S4-03.
- Members of an exception subclass named `Kind`, `Message`, `Cause`, `Stack`, `Unwrap`, `Error`, `String` (and `AddSuppressed`, `Suppressed`, and from P-445 `Is` and `As`, which `go vet` checks) would collide with the Go methods of `rt.Throwable`: the Go name of such a member (a property, its accessors, a function) gets a `_` suffix (`Kind_`, `Error_`; P-09, Q116). An override of `message`, `cause` or `toString` keeps the name that rt gives it.
- `UninitializedPropertyAccessException` (a `lateinit` property read before it is set, P-09) is a `RuntimeException`.
- `NoWhenBranchMatchedException` (the `else` of a `when` that is exhaustive only through an earlier `return`, P-261) is a `RuntimeException`.
- `LinkageError` is an `Error`; `ExceptionInInitializerError` (the initialiser of a companion object or an object threw: the exception is its `cause`, the message is null) and `NoClassDefFoundError` (every later use of that class, `Could not initialize class Name`) are `LinkageError`s (P-21, Q192). Neither is raised by code of the program; `rt.ClassInit` throws them.

### Runtime panics as exceptions (S4-03)

A Go runtime panic that a `catch` sees is converted by `rt.ToThrowable` (rt/convert.go, [spec](spec/05-exceptions.md#go-runtime-panic-conversion-s4-03)):

| recovered value | Kotlin exception | message |
|---|---|---|
| a `Throwable` (`throw`, `!!`, `as`, the stdlib's exceptions) | itself | its own |
| index out of range (`list[10]`) | `IndexOutOfBoundsException` | `Index 10 out of bounds for length 3` |
| slice bounds out of range | `IndexOutOfBoundsException` | Go's text |
| nil pointer dereference | `NullPointerException` | Go's text |
| integer division by zero (`1 / zero`) | `ArithmeticException` | `/ by zero` |
| failed type assertion | `ClassCastException` | Go's text |
| type assertion of a nil interface (`... is nil, not *K`; the direct call `x.(*K).M()` of `--prod`, P-401) | `NullPointerException` | `invalid memory address or nil pointer dereference`, as the interface call `x.M()` |
| another Go `error` (`panic(err)`) | `GoError` | the text of the error; `err` is the Go error (`e.err`), `cause` is null |
| another runtime error (a nil map write) | `GoError` | Go's text |
| any other value (`panic(42)`) | `RuntimeException` | `fmt.Sprint` of the value (`42`) |

- The kind of a runtime error is told by its text (Go has no typed error for these); the messages of Go 1.27 are pinned in rt/convert_test.go, and only
  `runtimeErrorException` reads the text. A `try` / `catch` of one of these is the same as of a `throw`: a `catch (e: ArithmeticException)` matches a division by zero.
- The stack of a converted exception is the one of the recovery site (the `catch`), not of the panic.
- A nil map write and a close of a closed channel are recoverable panics of Go: they are `GoError`s (the ticket expected them fatal; the test is in
  rt/convert_test.go). Fatal in Go, not recovered at all, so no `catch` sees them and the program ends: a stack overflow, a concurrent map write,
  a deadlock (`all goroutines are asleep`).
- A Go `error` value reaches Kotlin only through a `panic` of the runtime or of a Go library that a program calls (the stdlib panics with messages, Q135),
  or through a bound Go function that returns an `error` (golden `go_errors`).
- `GoError.cause` is always `null`: a Go `error` is not a `Throwable`. The original error is `e.err` (and `errors.Is` / `Unwrap` work on it).
- Not reachable from Kotlin code, so only covered by Go unit tests (rt/convert_test.go): `panic(42)` -> `RuntimeException` (Kotlin has no way to panic a
  non-`Throwable` value) and a nil pointer dereference -> `NullPointerException` (a nullable `T?` is only dereferenced through `!!`, which throws the
  NPE itself).

### `throw`, `try` / `catch` / `finally` (S4-02, ADR-0008)

`throw e` is `panic(e)`; the value is any exception object (`rt.Throwable`, a user subclass). A `try` is one func literal that is called at once, with a `defer` for the `finally` block and one for the `catch` clauses:

```kotlin
try { risky() } catch (e: IllegalStateException) { println(e.message) } catch (e: Exception) { println("other") } finally { println("done") }
```

```go
func() {
	defer func() { fmt.Println("done") }()            // finally: last, on every way out
	defer func() {                                    // catch: first
		if _t1 := recover(); _t1 != nil {
			switch e := rt.ToThrowable(_t1).(type) {  // the clauses in source order
			case rt.IllegalStateException:
				fmt.Println(rt.Str(e.Message()))
			case rt.Exception:
				fmt.Println("other")
			default:
				panic(_t1)                            // nothing matched: the original value goes on
			}
		}
	}()
	Risky()
}()
```

- `recover()` is called directly by the deferred func literal. A `try` without `catch` has only the `defer` of the `finally`; one without `finally` only the one of the catches; `catch (e: Throwable)` has no `default`.
- A non-matching exception continues unchanged (the same object, its stack still the one of its construction). A `throw` in a `catch` clause replaces the exception in flight, one in `finally` replaces both (they are new panics of deferred calls).
- `try` is an expression: `val x = try { f() } catch (e: Exception) { 0 }` is `var _t1 int` that the body and each catch assign (S1-02); a branch that ends in `return`, `throw`, `break` assigns nothing.
- `return`, `break` and `continue` in the body or a catch that leave the closure set a flag (a `bool`, or an `int` numbering the ways out when there are several), the value of a `return` goes in a temporary, and the closure returns;
  after the call the flag is tested and the jump is made (`if _t1 { return _t2 }`, `continue outer`). The `finally` block runs before the jump. A `try` whose body and catches all leave (type `Nothing`) makes its last jump unconditional, so it can end a function; one that
  always throws is followed by `panic(rt.Unreachable())`. A body that ends in a `while (true)` / `do { } while (true)` that no `break` leaves counts as leaving too (P-234): `fun f(n: Int): Int { var i = 0; try { while (true) { if (i >= n) return i; i++ } } finally { println("fin") } }` ends in `return _t1` after the closure (golden `try_finally_infinite_loop`), and statements after such a loop are not emitted (Kotlin reports them as unreachable).
- An uncaught exception ends the program as Kotlin does: the generated `main` starts with `defer rt.Uncaught()`, which prints `Exception in thread "main" <Kind>: <message>` and the frames (`at function (file:line)`, the `.kt` lines through `//line`, see [Stack traces](#stack-traces-s4-06)) on the standard error and exits with status 2.
  The `NullPointerException` of `!!`, the `ClassCastException` of a failed `as` and the `IllegalArgumentException` of `valueOf` are ordinary exceptions and are handled the same way (Q90, Q97, Q100).
- A `return`, `break` or `continue` that leaves a `finally` block cancels the exception in flight (Q134): that deferred func starts with `recover()` and, unless the block jumped, panics again with the recovered value (`_t2 := recover() ... if _t2 != nil { panic(_t2) }`; a block that always jumps just calls `recover()`). The jump is made like any other way out of the closure. A `return` inside a `try` of a (secondary) constructor leaves the closure the same way and the code after it returns the new object.
- `defer { }` in a `try` block (Q151): the function declares `var _t1 []func()` and `defer rt.RunDeferred(&_t1)` and every `defer { }` of that function (in or out of a `try`) is `_t1 = append(_t1, func() { ... })`, so they all run at the end of the function in reverse order, and one that panics does not stop the others. Functions without a `defer` in a `try` keep the plain Go `defer`.
- Each `try` in that form allocates a closure (the forms below do not). `panic(nil)` arrives as a Go `PanicNilError`; `runtime.Goexit` and a panic in another goroutine are not seen by `catch`.
- A Go panic that is not an exception (`panic("text")` of the standard library, an index out of range) is caught by `catch (e: Exception)` as a `RuntimeException` / `GoError` today; the proper classes come with S4-03; the stdlib's empty-collection and number failures are the Kotlin exceptions since S4-08.

#### `try` without the closure (P-246, [ADR-0006 amendment](adr/0006-exception-hierarchy.md#amendment-p-246-2026-12-12-try-without-a-closure-where-go-needs-none))

Three common shapes need no closure; everything else keeps the form above. What a program does is the same either way.

**Error checks.** A `try` whose body can throw only through the `error` of its Go calls, with one `catch` of `Exception`, `GoError` or `Throwable` and no
`finally`, is the check Go code writes. The other statements of the body must not be able to throw: no call of a Kotlin or Go function, no `!!`, cast,
index or integer division; reading locals, parameters, fields of `this`, string templates of strings and numbers and number arithmetic are fine.

```kotlin
fun describe(s: String): String {
    try {
        val n = atoi(s)
        println("parsed " + n)       // a Kotlin call: this body is NOT an error check (println may throw)
    } catch (e: GoError) { ... }

    val n = try { atoi(s) } catch (e: Exception) { -1 }
    try { chdir(dir) } catch (e: Exception) { return false }
}
```

```go
n, err := strconv.Atoi(s)                // P-248: `n` itself, no `_t1` copy
if err != nil {
	rt.Catch[rt.Exception](err)          // throws on what `catch (e: Exception)` would not catch
	n = -1
}
if err := os.Chdir(dir); err != nil {
	rt.Catch[rt.Exception](err)
	return false
}
```

- `e` is `rt.Catch[T](err)`: the same exception `rt.Must` threw before (a `GoError`, or the Kotlin exception that Go code returned), with the line of the
  call in its stack; one that is no `T` is thrown on. `catch (e: Throwable)` with an unused `e` needs nothing.
- The rest of the body follows the `if`, or is its `else` when the catch can complete (or a name of the body is used elsewhere in the function).
  `return`, `break` and `continue` are plain Go jumps. The error variable is `err` (`err_1` when the function has a local `err`).
- A Go function that returns an `error` is taken at its word: a panic inside it (a bug of the Go code) is not caught by such a check. A call that gets a
  lambda, a function value or a Kotlin object that implements a Go interface (Go could call back into Kotlin) keeps the closure.
- Several Go calls (P-272): each call is checked where it is, with a copy of the catch, the statements between them (which must not throw either) after
  its check; a catch that completes puts the rest after a call into the `else` of the check, the next check is an `else if`. Only a short catch is
  copied (its copies add at most four statements; an `if` counts as one plus its branches) and one without a loop, a `try`, a lambda, a local function or
  class; a longer one keeps the closure, as does a declaration of the body that hides a name the catch uses.

```kotlin
fun sumPairs(xs: List<String>): Int {
    var total = 0
    for (x in xs) {
        try {
            val a = atoi(x)
            val b = atoi(x + "0")
            total += a + b
        } catch (e: Exception) {
            if (x == "stop") break
            continue
        }
    }
    return total
}
```

```go
for _, x := range xs {
	a, err := strconv.Atoi(x)
	if err != nil {
		rt.Catch[rt.Exception](err)
		if x == "stop" {
			break
		}
		continue
	}
	b, err := strconv.Atoi(x + "0")
	if err != nil {
		rt.Catch[rt.Exception](err)
		if x == "stop" {
			break
		}
		continue
	}
	total += a + b
}
```

**A `try` that ends a function** (also `return try { ... } catch ...`, and an expression-bodied `fun f() = try { ... }`): the function defers the
`finally` block and the catch handler itself; a catch that returns a value sets the named result.

```go
func Safe(n int) (result int) {
	defer func() {
		if _t1 := recover(); _t1 != nil {
			switch rt.ToThrowable(_t1).(type) {
			case *Failure:
				result = -1
			default:
				panic(_t1)
			}
		}
	}()
	return Risky(n)
}
```

**`try` / `finally` that ends a function** is a plain `defer`: `mu.withLock { balance }` at the end of a function is `b.mu.Lock()`, `defer b.mu.Unlock()`,
`return b.balance` (P-543: no temporary for a `val` field; a `var` one keeps it). A `return` in the `finally` block keeps the closure (Q134).

**`defer c.Unlock()`** (P-272): a `finally` block that is one call of a method without arguments on a `val` or a parameter (also `this`, or the variable
an inline function made for its receiver) is deferred as it is, with no func literal, in a function or in a `try`'s closure: `val g = Gate(); g.enter();
try { ... } finally { g.leave() }` is `g.Enter()`, `defer g.Leave()`. Go evaluates `g` when the `defer` is reached, Kotlin at the end; that is the same
value only when nothing can change it in between, and registering the method must not fail, so the rule is narrow: the method is declared with a pointer
receiver on the struct that the value points to (a final class of the program, a Go struct of a binding, a `Mutex`, `WaitGroup` or `StringBuilder` of
the stdlib), and the try does not store into the variable. A `val` field of such a value counts as well (`h.gate.leave()`, P-543). A `var`, a `var` field, an interface or open class (a `nil` interface would
panic at the `defer`), a method inherited from a base class (promoted through the embedded struct), a Go method with a value receiver (the `defer` would
copy the struct) and a call with arguments keep `defer func() { ... }()`.

**Inline functions around a `try`** (P-248): `use { }`, the `withLock` of `kotlinx.coroutines` and `runCatching { }` count like the `try` they are
inlined from. At the end of a function (also `val n = r.use { ... }; return n`) the function defers the close of `use` itself:

```kotlin
fun copied(): Int {
    val n = Res("copied").use { r -> println("in " + r.name); r.name.length * 2 }
    return n
}
```

```go
func Copied() int {
	_t1 := NewRes("copied", false)
	var primary rt.Throwable = nil
	defer func() { /* the finally of use: _t1.Close(), the close failure suppressed onto primary */ }()
	defer func() { /* catch (e: Throwable): primary = e; panic(e) */ }()
	fmt.Println("in " + _t1.Name)
	return len(_t1.Name) * 2
}
```

Elsewhere `use { }` is a block `{ var primary ...; func() { ... }() }` (no `for { ...; break }`). A `try` at the end of a `try`'s body is deferred after
the outer handlers (`try { r.use { ... } } catch (e: Boom) { ... }` at the end of a function, or anywhere when nothing jumps out of the inner `try`): one
closure, or none, instead of two. The close, the suppressed exception and the order of the handlers are the same as before.

`val n = try { f() } catch (e: Exception) { v }` of an error check declares `n` with the call: `n, err := f()`, `n = v` in the `if`, no `_t1` copy.

### `use` and `Closeable` (S4-04)

`AutoCloseable` and `Closeable` are the Go interfaces `rt.AutoCloseable` / `rt.Closeable` (rt/closeable.go): a class of the program that implements one has the method `Close()` (its `close()`). An interface or abstract class of the program that only inherits `close()` embeds the rt interface (`interface G : AutoCloseable`, as `interface O : Comparator<T>` embeds `rt.Comparator[T]`; P-698). `use` is an inline extension of `AutoCloseable?` (`stdlib/src/kotlin/Closeable.kt`; P-698, before it took a `Closeable` only), written as Kotlin's own: the block runs in a `try`, the resource is closed in the `finally`, and a close failure after a failed block is added to the block's exception.

```kotlin
class Res(val name: String) : Closeable {
    override fun close() { println("close " + name) }
}
val n = Res("a").use { r -> println("using " + r.name); 7 }   // using a, close a; n is 7
```

- The block's value is the value of `use`; a `return` inside the block returns from the enclosing function and still closes the resource (the `finally` runs first).
- The resource is closed once, after the block, before the `finally` of an enclosing `try`. A `null` receiver is not closed.
- Go form: `use` is inlined; at the end of a function (also `return r.use { ... }` and `val n = r.use { ... }; return n`) or at the end of a `try` body the
  close is a `defer` of the function (or of the `try`'s closure), elsewhere the closure called at once in a block (P-248, see [`try` without the closure](#try-without-the-closure-p-246-adr-0006-amendment)).
- A close failure after a block that succeeded is the exception that goes on. After a block that threw too, the close failure is added to the block's exception with `addSuppressed`, the block's exception goes on: `e.suppressed` is the list of the close failures (`Throwable.addSuppressed(exception)` and the `suppressed` property are the rt methods `AddSuppressed` / `Suppressed`, rt/throwable.go). Adding `null` or the exception itself is an exception of its own (as on the JVM).
- `use` on a Go value whose type has `Close() error` (`os.File`, `io.ReadCloser`, `sql.Rows`): the stub of its package has the same `use` as an extension of that type, so `import go.os.*` (or `import go.os.use`) brings it in. A `Close()` error is the `GoError` that `use` throws (or adds as suppressed after a failed block), as for a Kotlin `Closeable` (Q145, P-11). It is written per type: `use` of a value of a type that does not itself have `Close` (`Any`) is not available.
- Not supported: `use` of several resources in one call (nest them).

### `Result<T>` and `runCatching` (S4-05)

`Result<T>` is a stdlib class whose Go form is the pointer `*rt.Result[T]` (rt/result.go, the same pattern as `Pair`, ADR-0007): a success holds the value, a failure the `Throwable` that was caught (no sum type). `runCatching { }` and `T.runCatching { }` are inline functions around one `try` that catches `Throwable`, so a runtime error such as a division by zero is a failure with an `ArithmeticException`.

```kotlin
val r = runCatching { 10 / d }.map { it * 2 }
println(r.fold({ v -> "ok " + v }, { e -> "err " + e.message }))
val n: Int = r.getOrThrow()     // rethrows the same exception object
```

- Members: `isSuccess`, `isFailure`, `getOrNull()`, `exceptionOrNull()`, `getOrThrow()`, `getOrElse`, `getOrDefault`, `fold`, `map`, `mapCatching`, `onSuccess`, `onFailure`, `recover`, and the companion `Result.success(v)` / `Result.failure(e)`. They are inline extensions (`stdlib/src/kotlin/Result.kt`), so no closure is made beyond the `try` of `runCatching`; `toString()` is `Success(5)` / `Failure(ArithmeticException: / by zero)`.
- Not Kotlin's API: `value` and `failure` are public members that the inline extensions read (there is no `@PublishedApi` in this stdlib); `failure` is only meaningful after `isFailure`. `recoverCatching` is not provided.
- `Result<Unit>` (`runCatching { check(a, b) }`, P-414, Q1022) is `*rt.Result[struct{}]` (`Unit` as a type argument, D9): the block is a statement, then `rt.ResultSuccess[struct{}](struct{}{})`; `isSuccess`, `exceptionOrNull()`, `getOrThrow()`, `onFailure { }`, `onSuccess { }` (`it` is `Unit`), `mapCatching` and `toString()` (`Success(kotlin.Unit)`) work. Not provided: `getOrNull()` of it, a `Unit?` (won't fix, Q1056). The same holds for any argument of type `Unit` that runs code (`println(f())` of a `fun f()` calls `f()`, then prints `kotlin.Unit`).
- A `Result` is not a value class (no `(T, error)` conversion; that is S5-07 / S6).
- `Result.failure(IllegalStateException("x"))` with a constructor call as the argument is fine (the companion receiver is no argument of the intrinsic, Q146).

### Stack traces (S4-06)

A `Throwable` records the stack of its construction (`runtime.Callers`), and `printStackTrace()` / `stackTraceToString()` / an uncaught exception print it with the `.kt` file and line of each frame (the `//line` directives of the generated Go):

```
Exception in thread "main" Boom: too deep 3
	at main.Level3 (stacktrace.kt:5)
	at main.Level2 (stacktrace.kt:9)
	at main.Rethrowing (stacktrace.kt:37)
	at main.main (stacktrace.kt:47)
```

- Only the frames of the program are printed: a function `f` is `main.F`, a method `(*C).m` is `main.(*C).m`. The runtime and `rt` frames are dropped, and so are the constructor frames of the exception itself and of its superclasses (`main.NewDbError` of `DbError`, `main.initAppError` of its superclass `AppError`; Q148).
- The body of a `try` (and of a lambda that Go makes a closure) is shown as its enclosing function: `main.Rethrowing.func1` is `main.Rethrowing`.
- A Go runtime panic that a `try` (or the uncaught handler) converts (an index out of range, a nil dereference, a division by zero; P-299, GK-108) starts at the throw site, as on the JVM: the frames of the deferred recover function and `runtime.gopanic` are dropped. Its closure frames fold: a frame of a closure (a `try` body, a lambda) swallows the frames of its own function that follow it, so every Kotlin function is shown once, at the line of the innermost frame (the line that threw). A plain function that calls itself keeps all its frames. A Kotlin `throw` is not folded: its stack is the one of the construction, and a function with a `try` shows its closure frame and its own frame (golden `panic_trace_order`).
- A cause is printed after the exception as `Caused by: <its text>` with its own frames.
- The file is the one of the `//line` directive: a path relative to the generated Go file (`../../../src/main/kotlin/Main.kt` for `gen/cmd/app/Main.go`), which Go resolves to the real source file (P-298, [debugging.md](debugging.md)). The line of a `try`'s caller frame can be the line after the `try` (Q147, S4-10).
- Not in the trace: column numbers, the `Caused by` chain beyond the text of each cause, and the frames of goroutines other than the one that threw.

## Stage S5 · Using Go libraries

### Interop intrinsics (S5-05)

The Go constructs that have no Kotlin form. They are in the `kotlin` package (no import), and the spec table is [docs/spec/06-go-interop.md](spec/06-go-interop.md#interop-intrinsics-s5-05-s5-06).

| Kotlin | Go |
|---|---|
| `defer { … }` | `defer func() { … }()`; a block that is one call whose receiver and arguments cannot change is deferred as it is (P-543): `defer { cancel() }` is `defer cancel()`, `defer { body.close() }` is `defer body.Close()` |
| `go { … }` | `go func() { … }()` |
| `ptr(x)` | `&x` (a `Ptr<T>`, Go `*T`) |
| `deref(p)` / `p.set(v)` | `*p` / `*p = v` |
| `var v = zeroValue<T>()` | `var v T` (P-289; a Go struct `v := &pkg.T{}`) |
| `WaitGroup()`, `add(n)`, `done()`, `wait()` (package `gokotlin.sync`) | `new(sync.WaitGroup)`, `wg.Add(n)`, `wg.Done()`, `wg.Wait()` |

- `defer` and `go` take a lambda literal written in place; the body becomes a Go func literal called at once. Any other argument is a diagnostic.
- **`defer` runs at the end of the function that contains it, in LIFO order** (Go's rule). A variable that the body reads is read when the deferred block runs, not when `defer` is reached (the lambda captures it); the arguments of a call in the body are evaluated then too. A `defer` in a `try` block is collected in a per-function list so that it too runs at the end of the function, not when the try closure ends (see [`throw`, `try`](#throw-try--catch--finally-s4-02-adr-0008), Q151).
- `defer` and `go` are statements: `println(defer { … })` is a diagnostic.
- `ptr(x)` takes an addressable operand: a variable (a local or a parameter), a field of a class of the program with a default getter (`ptr(p.count)`, `&p.Count`) or an element of a list or an array (`ptr(xs[i])`, `&xs[i]`); `ptr(f())`, `ptr(1 + 2)`, an element of a `Map` and a computed property are a diagnostic (Q152). A Go out-parameter (a `*T`, or an `any` / `vararg dest: Any?` parameter) takes `ptr(x)` on a `var`: `var id = 0L; unmarshal(bytes, ptr(id))` is `json.Unmarshal(bytes, &id)` (P-152, GK-011). The pointer keeps the variable alive and visible: a write through `p.set(v)` is seen by `x`, and `x = 9` is seen by `deref(p)`.
- **`ptr` of a Go struct variable is `&v`, a `**T` (P-399, [ADR-0055](adr/0055-struct-values.md) "Amended in P-399").** Kotlin holds a Go struct by its pointer, so `Ptr<Time>` is `**time.Time` and `ptr(at)` is the address of the variable `at`, as for any other variable: `stamp(ptr(at))` of `fun stamp(p: Ptr<Time>)` replaces the variable's struct, ``go.errors.`as`(err, ptr(pe))`` of a `var pe = PathError()` is `errors.As(err, &pe)` and sets `pe`. A Go destination that fills a struct (`rows.scan`, `json.unmarshal`) takes the struct itself: `time.Time`, `sql.NullString` and other structs with a pointer-receiver method stay the pointer in an `any` (P-270), so `rows.scan(ptr(id), createdAt)` is `r.Scan(&id, createdAt)`, written in place without reflection (one allocation per column; `ptr(createdAt)` costs two more, the variable on the heap and the new struct `database/sql` makes by reflection, and a NULL sets `createdAt` to nil, Q708, where the struct itself gives a `Scan` error). Declare such a struct per row: a struct that a list already holds would be overwritten. A struct with value-receiver methods only (`image.Point`) is a copy in an `any`, so `ptr(p)` stays the way to fill it. Golden `ptr_go_struct_variable`.
- **`ptr` of a parameter of an inline function (P-309)** is the address of the caller's argument, not of the copy that the inliner binds it to: with `inline fun <T> addr(x: T): Ptr<T> = ptr(x)` or `inline val <T> T.ref: Ptr<T> get() = ptr(this)`, `sscan("42", addr(xs[1]))` is `fmt.Sscan("42", &xs[1])`, `s.hits.ref` is `&s.Hits`, `addr(n)` is `&n` (also through a nested inline function or a lambda of the inline function that receives the parameter). The argument must be addressable by the rule above and must denote the same thing when `ptr` runs: its list, index and object are constants, `val`s, parameters, `val` fields of such, or `var`s that nothing assigns during the call (not the call's lambdas, not a pointer). Anything else is an error at the call: `addr(f())`, `addr(5L)`, `addr(m["k"])`, a computed property, `addr(xs[i++])`, `addrAfter(xs[k]) { k = 0 }`. An inline function that reads the parameter as a value as well as taking `ptr` of it reads the caller's variable when the argument is a `val` or a parameter (`scanInto(p, "4")` is `fmt.Sscan("4", &p)`, then `p`); with a `var`, a field or an element as the argument that is an error too (copy the parameter into a local `var` in the function, whose `ptr` is the local's address). An index out of range panics where `ptr` runs, not where the argument is written.
- **`ptr` of a parameter of a function that is not inline** is the address of the function's own copy (Go's `&x` of a parameter). When that pointer leaves the function (returned, stored in a property or in a variable of an enclosing function, also through a local `val`), a write through it never reaches the caller's variable, and the compiler warns (P-309): `fun <T> addrOf(x: T): Ptr<T> = ptr(x)` is `func AddrOf[T any](x T) *T { return &x }`. Take `ptr` at the call site and pass the `Ptr`, or make the function `inline`.
- **A Go struct in a local that is only read is a Go value (P-546).** `val begin = now(); since(begin).seconds()` is `begin := time.Now()`, `time.Since(begin).Seconds()`. It holds where every use goes
  through the reference: a field (read or written), a method, an argument that Go takes by value; also inside a lambda. Where the reference itself is used (passed to a Kotlin function, stored in a list,
  a property or another variable, returned, compared with `null`, a generic argument), and for a `var` that gets another struct, it stays the pointer `rt.Ptr(time.Now())`. Golden `go_struct_values`.
- **A Go struct result allocates (hot paths).** Kotlin holds a Go struct by its pointer (ADR-0055), so a Kotlin function that returns one, `fun writeDeadline(): Time = now().add(timeout)`, is `func WriteDeadline() *time.Time { return rt.Ptr(time.Now().Add(timeout)) }`: the value goes to the heap, one allocation per call, also where the caller only passes it on by value (`conn.setWriteDeadline(writeDeadline())` is `conn.SetWriteDeadline(*t)`). This is by design. In a loop that is called for every message make the function `inline` (the `rt.Ptr` is then local to the caller, and Go's escape analysis keeps it on the stack where the pointer is not stored; check with `go build -gcflags=-m`), or keep the value in a local `val` that the loop reuses. A `value class` or a Go number (`Duration`) has no such cost.
- `deref` of a nil pointer panics with Go's nil-dereference error (not a Kotlin exception yet, S4-03).
- **`zeroValue<T>()` (P-289, [ADR-0050](adr/0050-reified-zero-value.md)) is Go's zero value of `T`**, the target that Go fills in an inline function with a reified `T`. Plain Kotlin has no form for it: a `var v: T` without a value cannot be read, and `lateinit` takes no primitive. After inlining, `T` is the type of the call site:

  ```kotlin
  inline fun <reified T> decode(text: String): T {
      var v = zeroValue<T>()
      unmarshal(text.toByteArray(), ptr(v))   // go.encoding.json.unmarshal
      return v
  }
  val names = decode<List<String>>("""["a","b"]""")
  ```

  is `var names []string; rt.Check(json.Unmarshal([]byte(...), &names))`. The types with a zero value: `Int`, `Long`, `Double`, `Boolean`, `Char`, `String` and the other primitives (`var n int64`, `var s string`); a named Go number type (`Duration`: `var d time.Duration`) or slice type; a Go struct, which Kotlin holds by its pointer, is the zero struct (`v := &image.Point{}`, what `Point()` makes); and every nullable type whose Go form has `nil` as null (`Long?` is `var v *int64`, `Point?` is `var v *image.Point`, `List<Int>?` a nil slice), so JSON `null` leaves it `null`; a non-null array (`IntArray`, `Array<String>`: a nil slice would be the `null` of `IntArray?`), a read-only `List`, `Collection`, `Set` or `Map` (a nil slice or map would be the `null` of `List<Int>?`, ADR-0019) and a read-only `Set` or `Map` of hash-stored keys (`Set<Double>`, `*rt.HashSet`) are the empty value (`v := []int{}`, `map[string]int{}`, `rt.HashSetOf[float64]()`, P-410 Q710, P-424 Q1076; JSON `null` leaves it empty). JSON `null` into a non-null Go struct sets the pointer to nil, as for `ptr` of any class variable (Q708): use `Point?` when the input may be `null`. A variable initialised with `zeroValue` is Go's `var v T`. Where the value is stored or returned (`return`, `=`, `:=`, an element of a literal) it is the Go literal of `T` (P-410, Q710): `return 0` / `return nil` when the result's type is `T`, otherwise a literal of exactly that type (`x = int64(0)`, `(*int64)(nil)`, `""`, `false`, `0.0`); as an operand or argument it stays `*new(T)` (or `&pkg.T{}`), a value of run time: a literal there would be a constant that Go checks when it compiles (`n / int64(0)`, `uint(0) - 1` are errors, Kotlin throws or wraps). In a loop each iteration starts from the zero value again.

  **Reported at the call** (the call of the inline function in the program's file, `.kt:line:col`): a class of the program, also nullable (`decode<User>()`, `decode<User?>()`: its Go zero value is a nil pointer, and the object that Go would make, `new(User)`, skips the constructor, its defaults and `init`; pass an instance, `text.decodeJson(User())`, spec 08 section 0.5), an interface, enum class or object of the program; a mutable collection (`MutableList`, `MutableMap`, `MutableSet`: Go's zero value is a nil `*[]E` or a nil map, which a write would hit); a non-null `Any`, function type or named Go map or function type (nil). The elements of a `List<User>` are made by Go as well, so their Kotlin defaults do not apply either (Q681). A Go interface is no reified type argument at all (the frontend's `Cannot pass external interface ... for reified type parameter`). `T` must be reified: in a function with a plain `T` the frontend reports `Cannot use 'T' as reified type parameter`, and the Go function of an inline function that a reference `::f` names is reported at the `zeroValue` inside it (golden `reified_zero_value`, `reified_zero_value_class`).
- `gokotlin.sync.WaitGroup` is the only Go type that a Kotlin program names before the Go bindings (S5-04); it is a `*sync.WaitGroup`.

### Channels and `select` (S5-06)

`Chan<T>`, `RecvChan<T>` and `SendChan<T>` are in the `kotlin` package (no import). They are the Go `chan T`, `<-chan T` and `chan<- T`; `Chan<T>` is a subtype of the other two, as a Go channel is assignable to either direction (no variance: `Chan<Dog>` is not a `RecvChan<Animal>`, Q154 decided: invariant). The raw `Chan` blocks without looking at a context; the cancellable, exception-throwing channel of coroutines is `Channel` (see [Coroutines: `Channel`](#coroutines-channel-produce-p-30-adr-0029-section-6), and the comparison in the [overview](#coroutines-overview-s7-adr-0029)) and is the same Go value.

| Kotlin | Go |
|---|---|
| `Chan<T>()` / `Chan<T>(n)` | `make(chan T)` / `make(chan T, n)` |
| `ch.send(v)` | `ch <- v` |
| `ch.receive()` | `<-ch` |
| `ch.receiveOk()` (a `Pair<T, Boolean>`) | `v, ok := <-ch` |
| `ch.close()` (a `Chan` or `SendChan`) | `close(ch)` |
| `for (x in ch)` | `for x := range ch` |
| `select { onReceive(ch) { v -> … }; onReceiveOk(ch) { v, ok -> … }; onSend(ch, v) { … }; default { … } }` | `select { case v := <-ch: …; case v, ok := <-ch: …; case ch <- v: …; default: … }` |

- **Channels of structs by value (P-137, Q441).** `time.After(d)`, `Timer.C` and `Ticker.C` are `<-chan time.Time`; Kotlin holds a `Time` as a pointer, so the stub types them `RecvValChan<Time>` (non-null when Go's doc does not mention nil, P-140: `after(d)`, `ticker.c`; `ctx.done()` stays nullable). The element is converted when it is received (no bridge goroutine: `time.After` never closes its channel): `ch.receive()` is `rt.Ptr(<-ch)`, `ch.receiveOk()` a `Pair<Time, Boolean>`, and `onReceive(ch) { t -> ... }` / `onReceiveOk` in a `select` are `case _t1 := <-ch:` and `t := &_t1`. `for (t in ch)` works (`for _t1 := range ch { t := &_t1 ...`); sending to such a channel is not available. **Channel results are non-null (P-140, ADR-0009):** a function or method whose only result is a channel and whose doc does not say nil (`time.After`), and a receive-only channel field (`Timer.C`, `Ticker.C`), need no `!!`; `context.Context.Done()` may be nil and stays `RecvChan<Unit>?`.
- Go's channel rules apply unchanged: a send on a closed channel panics, `receive()` of a closed, drained channel returns the zero value of `T` (`receiveOk()` tells it apart), a nil channel blocks forever, and `select` picks a random case when several are ready. Closing a `RecvChan` does not compile (Go's rule too).
- `send` is a statement, like `go`; `println(ch.send(1))` is a diagnostic.
- **`select` has a value (P-541)**: the value of the case that ran, `val v = select { onReceive(a) { it }; onAfter(d) { -1 } }`, `return select { }`, the last expression of a function or lambda, an argument. The Go is a `switch`-like `select` that stores into the variable (`case v = <-a:`), returns from each case, or uses a temporary. All channel operands are evaluated first, as before. Where the type cannot be inferred (`x + select { }`), name it: `select<Int> { }`. A `select` whose value is not used is the plain statement.
- **`trySend` and `tryReceive` (P-541)** never block: `ch.trySend(v)` is a `select` with a `default` and is `false` when nobody is ready or the buffer is full (it panics on a closed channel, as `send` does); `ch.tryReceive()` is a `T?` that is null when nothing is ready **and** when the channel is closed and drained. It differs from `receiveOk()`, which blocks and says `false` for closed, and from kotlinx's `ChannelResult`. Where nothing uses the result (a statement, the last expression of a `Unit` lambda, a loop body), the `select` has no variable: `select { case ch <- v: default: }` and `select { case <-ch: default: }` (P-647).
- A `select` block holds only the calls `onReceive`, `onReceiveOk`, `onSend` and `default` (at most one), each with a lambda literal; anything else in the block is a diagnostic. The arguments of the cases (the channel, the sent value) are any expressions: Go evaluates them once, in source order, when the `select` is reached, so one that needs statements (`onReceive(if (fast) a else b)`, `onSend(out, x ?: fallback())`, a `when`) gets them in a block before the `select`; an argument of an earlier case that is not a plain read is put in a temporary first, so the order stays Kotlin's (P-232, golden `select_hoisted_args`). The lambda parameters are the variables of the Go case (one that is not read is dropped from the `case`).
- The `select` functions are `inline`, so a case block may leave through the usual jumps (P-31, golden `select_jumps`): `return` returns from the function around the `select`, `break` / `continue` / `break@label` act on the loops around it, and `return@onReceive` ends just that case. Go's `break` inside a `select` would leave only the `select`, so the generated loop gets a label (`break loop`) exactly when a case breaks it, and `return@onReceive` is `break _sel1` of a labelled `select`; an unlabelled `break` is never written directly inside a case. Inside a `try` of a case the same jumps work (S4-02).
- A `select` whose every case leaves (`return`, `throw`, a call of a `Nothing` function, `break` / `continue` of a loop around it, also an `if` / `else` of those) and none ends with `return@onReceive` cannot complete, as in Go: the statement that Kotlin asks for after it (`fun nextJob(...): Job? { select { onReceive(urgent) { return it }; default { return null } }; return null }`) is not generated, so `go vet` reports no unreachable code (P-256, golden `select_all_cases_return`).
- A `select` in a `while (true)` loop is the usual way to wait for several channels; end it with `break` in the case that sees the channel close (`onReceiveOk(ch) { v, ok -> if (!ok) break … }`).

### Concurrency (Go-native) (P-99, [ADR-0039](adr/0039-go-native-concurrency-dsl.md))

Goroutines, channels, `select` and `context.Context` are Go itself, so they are the first way to write concurrent gokotlin; [coroutines](#coroutines-overview-s7-adr-0029) are the second track for Kotlin developers and ported kotlinx code. The primitives are in the `kotlin` package and need no import ([`go { }`, `defer { }`](#interop-intrinsics-s5-05), [`Chan` and `select`](#channels-and-select-s5-06)); the stubs of `context`, `sync`, `sync/atomic` and `time` are bound on `import go.<pkg>`. `import gokotlin.concurrent.*` adds a small all-inline layer (a compiler-shipped extension, [ADR-0038](adr/0038-stdlib-ext-sources.md), `stdlib/ext/concurrent/Concurrent.kt`) that compiles to what a Go developer writes by hand. A project without the import is not affected.

```kotlin
import go.context.Context
import go.context.background
import gokotlin.concurrent.*

fun fetchAll(ctx: Context, urls: List<String>): List<String> {
    val results = Chan<String>(urls.size)
    group(ctx) { gctx ->                                     // g := rt.NewGroup(ctx); gctx := g.Context()
        for (u in urls) go { results.send(fetch(gctx, u)) }  // g.Go(func() { ... })
    }                                                        // g.Wait(): waits, then throws the first failure
    results.close()
    val answers = mutableListOf<String>()
    for (r in results) answers.add(r)
    return answers
}

fun main() {
    val (ctx, cancel) = background().withTimeout(2.seconds)  // ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
    defer { cancel() }
    select {
        onDone(ctx) { println("timed out") }                  // case <-ctx.Done():
        onAfter(100.milliseconds) { println("quiet") }        // case <-time.After(100 * time.Millisecond):
    }
}
```

| Kotlin | Go |
|---|---|
| `2.seconds`, `nanoseconds`, `microseconds`, `milliseconds`, `minutes`, `hours`, `days` (`Int`, `Long`; P-449) | `2 * time.Second` (a `go.time.Duration`); `7.days` is `time.Hour * time.Duration(24*7)` (a day is 24 hours, Go has no `time.Day`) |
| `1.5.seconds`, `0.25.milliseconds` (`Double`; P-541) | `rt.DurationOf(1.5, time.Second)`: rounded half up to the nanosecond as `kotlin.time`, NaN throws `IllegalArgumentException`, a value out of the range is the largest or smallest `Duration` (saturates; ADR-0059). A `Duration` prints as Go prints it (`1h30m0s`, `2.5µs`) |
| `background()`, `todo()` of **`go.context`** (the stub; `gokotlin.concurrent` has no copy, P-162) | `context.Background()`, `context.TODO()` (non-null by the built-in `bind.nonNull`, P-160; trusted, not checked since P-320) |
| `val (ctx, cancel) = parent.withCancel()`, `.withTimeout(d)`, `.withDeadline(t)` | `ctx, cancel := context.WithCancel(parent)`, `WithTimeout(parent, d)`, `WithDeadline(parent, t)` |
| `parent.withValue(key, value)` | `context.WithValue(parent, key, value)` |
| `group(ctx) { gctx -> go { } }` | `g := rt.NewGroup(ctx)`, `g.Go(func() { })`, `g.Wait()` |
| `group { go { } }` | the same with `context.Background()` |
| `onDone(ctx) { }`, `onAfter(d) { }`, `onTick(ticker) { }` in a `select` | `case <-ctx.Done():`, `case <-time.After(d):`, `case <-ticker.C:` |
| `ticker(d)` | `time.NewTicker(d)` (stop it with `defer { t.stop() }`) |
| `mu.withLock { }` (`Mutex`, `RWMutex`), `rw.withRLock { }` | `Lock()`, a func literal with `defer mu.Unlock()`; `RLock()` / `RUnlock()` (P-125: no `for { ... break }` wrapper; a `return` from the block leaves the literal with a flag, as in any `try`) |
| `once.doOnce { }` | `once.Do(func() { })` |
| `wg.go { }` (`go.sync.WaitGroup`, the stub's `Go`) | `wg.Go(func() { })` (Go 1.25+) |
| `AtomicLong`, `AtomicBoolean`, `AtomicRef<T>` | `atomic.Int64`, `atomic.Bool`, `atomic.Pointer[T]` |
| `AtomicLong(5)`, `AtomicBoolean(true)` (P-449) | `n := &atomic.Int64{}` and `n.Store(5)`; held by pointer, never copied. There is no `AtomicInt` |

- **`ctx` is explicit.** A function that waits or calls a Go library takes `ctx: Context` first, as in Go. `go.context.Context` is the bound `context.Context`; `group(ctx) { gctx -> }` hands the context of the group to the block, pass `gctx` to the Go calls inside.
- **A bare `go { }` is Go's `go`:** an exception that nothing catches in it ends the process, with every goroutine (a test binary too), as for a lambda that Go calls (a Bubble Tea `Cmd`, a callback). A `GoError` that a Go call in the body throws (`conn.closeNow()` on a closed connection) counts as well, so a `go { }` body that can fail has its own `try` / `catch` (`go { try { ... } catch (e: Exception) { report(e) } }`, P-241, GK-070). `group` is the structured form: every goroutine is recovered, the **first** failure (a Kotlin exception, a Go runtime panic as its Kotlin exception, a Go `error` that a stub call threw as `GoError`) is kept and cancels `gctx`, so the sibling's Go calls that have `gctx` return early (an HTTP request returns with an error, `onDone(gctx)` fires); the group waits for **all** goroutines and then throws the stored exception, the same object, in the caller (`try` / `catch` around `group` sees it). Later failures are dropped. After the end the group's context is cancelled.
- **`go { }` inside `group { }` is the group's goroutine** (a member of the block's receiver `Group`, chosen before the top-level `go`); the raw goroutine, not waited for and not recovered, is `kotlin.go { }`. The one `rt` type of the DSL is `rt.Group` (about 30 lines, `rt/group.go`, errgroup semantics, `-race` tested); nothing else of the DSL emits an `rt` call.
- **`onDone`, `onAfter`, `onTick` are `select` cases** like `onReceive`: they are read in place, and the jump rules of P-31 hold in them (`break`, `continue`, `return`, `return@onDone`). A `select` whose cases all leave (each one `return`s, throws or jumps out of a loop, none `return@onReceive`) cannot complete: the statement Kotlin asks for after it (`return null`) is not generated, as Go's `select` of such cases is a terminating statement (P-256).
- **Every case.** `onReceive(ch) { v -> }`, `onReceiveOk(ch) { v, ok -> }`, `onSend(ch, v) { }` and `default { }` are members of `SelectScope` (no import); `onDone(ctx) { }`, `onAfter(d) { }` and `onTick(ticker) { }` come with `import gokotlin.concurrent.*` (P-241, GK-071).
- **No `onTimeout`.** The timeout case is `onAfter(d) { }` (Go's `case <-time.After(d)`); kotlinx's name `onTimeout` in a `select` is an unresolved reference with the hint `(use onAfter(d) { }, the Go time.After case: import gokotlin.concurrent.onAfter)` (P-240, GK-071).
- **Arguments of a case** are evaluated once when the `select` is reached (Go's rule): a case argument that needs a temporary (`onAfter((n * 10).milliseconds)`, `onAfter((if (left < 1L) 1L else left).milliseconds)`, an elvis) gets it declared in a block before the `select`, in source order (P-232).
- **Errors of a context.** `ctx.err()` of the stub is a value, `GoError?`: `null` while the context is running, `context canceled` / `context deadline exceeded` once it is done (`if (ctx.err() != null) return`, P-131, Q440, ADR-0009). Every parameterless `Err() error` method is read that way (`bufio.Scanner`, `sql.Rows`); any other `error` result still throws. A call of such a function used as a statement (`rows.err()` on its own line) is a compiler warning, because it used to throw and now drops the error: check it with `rows.err()?.let { throw it }`.
- **Names (P-162, GK-021 / GK-030).** No declaration of `gokotlin.concurrent` repeats a name of the Go stubs or of another extension, so `import go.context.*`, `import gokotlin.concurrent.*` and `import gokotlin.http.*` together are not ambiguous. The durations (`5.seconds`) are declared here only; `gokotlin.http` uses them (`import gokotlin.concurrent.seconds` in a program that does not import the whole package). The root context is the stub's `background()` / `todo()` (`import go.context.background` or `go.context.*`); up to 0.4.0-alpha `gokotlin.concurrent` had a copy, which made `background()` ambiguous next to `import go.context.*`. `:stdlib:checkStdlibExt` fails when an extension declares a name of another extension again, or a top-level function of its Go stubs with the same parameter types. A clash that remains, such as two Go packages star-imported that both declare `println` (`go.fmt`, `go.log`), is Kotlin's ambiguity error with every candidate qualified and the imports that choose one (an import by name wins over a star import): `fun println(vararg a: Any?): Int  (go.fmt.println)`, `fun println(vararg v: Any?): Unit  (go.log.println)`, ``Import the one you mean by name: `import go.fmt.println` or `import go.log.println`.`` `withLock` on `go.sync.Mutex` / `RWMutex` is the DSL; `kotlinx.coroutines.sync.Mutex.withLock` is the other track's.
- **Imports by name (P-180, GK-044).** Every public declaration of `gokotlin.concurrent` can be imported by name (`import gokotlin.concurrent.withLock`, `...seconds`, `...Group`; golden `concurrent_named_imports`). `Chan`, `RecvChan`, `SendChan`, `go`, `defer`, `select` and `ptr` are not part of it: they are declared in package `kotlin`, which every file imports, so they need no import. An import of such a name from another package (`import gokotlin.concurrent.Chan`) is unresolved, and the error says so: `Unresolved reference 'Chan'. (Chan is in package kotlin, which every file imports: no import needed)`; with an alias it names the import that works (`import kotlin.go as spawn`). The hint covers every public name of the default-imported packages of the stdlib (`kotlin`, `kotlin.collections`, `kotlin.text`, ...) and is given on import directives only (golden `chan_named_import`).
- **Gate.** Every construct has a golden case run under `-race` (`concurrent_context`, `concurrent_select`, `concurrent_sync`, `concurrent_group`, `concurrent_coroutine_interop`) and the e2e project `concurrent_fanout` (an HTTP fan-out against an `httptest` server: `group`, a deadline, a failing shard cancelling its sibling's request) under `go test -race`.
- **Calling suspend code from a goroutine (P-100).** `runSuspending(gctx) { api.fetchUser(id) }` calls the suspend block with the Go context `gctx`: a block that is one call of your own suspend functions is that call, `FetchUser(gctx, id)` (P-138); a longer block is a func literal that is called with the context, `func(ctx context.Context) User { ...; return FetchUser(ctx, id) }(gctx)`. The block is `suspend () -> T` and scope-less (no `rt.Scope`, no `rt.RunBlocking`; use `coroutineScope { }` inside for `launch` / `async`). The deadline and the first-failure cancellation of the group reach `delay` and the Go calls given `goContext()` in the suspend code, and an exception of it is thrown by the call, so `group` rethrows it. It is the pair of `goContext()` (suspend to Go). `runBlocking` starts a new root from `context.Background()` and loses the caller's cancellation: do not use it from goroutine code. Golden `concurrent_suspend_bridge` (`-race`).
- **Both tracks together.** `ch.asGo()` / `chan.asChannel()` are the identity (a `Channel` is the same Go `chan`), so a coroutine can feed a group of goroutines and the other way round (golden `concurrent_coroutine_interop`).

### Coroutines: overview (S7, [ADR-0029](adr/0029-coroutines-on-goroutines.md))

This is the **Kotlin track**: the Go-native way ([Concurrency (Go-native)](#concurrency-go-native-p-99-adr-0039)) comes first, coroutines are for Kotlin developers and ported kotlinx code. Coroutines are **goroutines with structured scopes**: a `suspend` function is a blocking Go function that takes the `context.Context` first, `launch` / `async` start a goroutine in a scope, cancellation is the cancellation of the context, and the blocking operations (`delay`, `join`, `await`, `Channel.send` / `receive`, `Mutex.lock`'s waiting excepted) wake up when it is cancelled. There is no state machine, no dispatcher and no `Continuation`. The API is the `kotlinx.coroutines` names, written in our own stdlib (`import kotlinx.coroutines.*`, `kotlinx.coroutines.channels.*`, `kotlinx.coroutines.flow.*`, `kotlinx.coroutines.sync.*`).

```kotlin
suspend fun fetch(url: String): String { … goContext() … }

fun main() = runBlocking {
    val answers = listOf("/a", "/b").map { async { fetch(it) } }.awaitAll()  // one goroutine per request
    val slow = withTimeoutOrNull(200) { fetch("/slow") }                      // cancelled with the context: the Go call returns
    println("$answers $slow")
}
```

| You want | Use | Details |
|---|---|---|
| **Go-native first:** goroutines, a deadline that reaches Go libraries, `select` on a context, the first failure of a group | `go { }`, `group(ctx) { }`, `background().withTimeout(d)`, `select { onDone(ctx) { } }`, `Chan<T>` | [Concurrency (Go-native)](#concurrency-go-native-p-99-adr-0039) |
| a function that waits | `suspend fun`, `runBlocking` as the bridge from `main` | [`suspend` and `runBlocking`](#coroutines-suspend-and-runblocking-p-27-adr-0029) |
| concurrent work, a result | `coroutineScope { async { … } }`, `awaitAll`; `launch` for no result; `supervisorScope` when a failure must not cancel the siblings | [scopes](#coroutines-scopes-launch-async-exceptions-p-28-adr-0029) |
| give up, wait | `delay`, `withTimeout` / `withTimeoutOrNull`, `job.cancel()`, `isActive` / `ensureActive()` in a loop | [cancellation](#coroutines-cancellation-delay-timeouts-p-29-adr-0029) |
| mutual exclusion | `Mutex().withLock { }` | [`Mutex`](#coroutines-mutex-and-withlock-p-32-adr-0029-section-8) |
| talk between coroutines | `Channel<E>`, `produce`, `for (x in ch)`; the Go `Chan<T>` + `select` when no cancellation is wanted | [`Channel`](#coroutines-channel-produce-p-30-adr-0029-section-6), [`Chan` and `select`](#channels-and-select-s5-06) |
| a stream | `flow { emit(x) }` with `map` / `filter` / `take` / `collect` | [`Flow`](#coroutines-minimal-cold-flow-p-33-adr-0029-section-9) |
| a Go call that blocks | `goContext()` passed to the Go function | [the context in Go calls](#coroutines-the-context-in-go-library-calls-p-34-adr-0029-section-4-open-decision-4a) |

**`Chan` or `Channel`.** Both are the same Go `chan T`. `Chan<T>` (S5-06) is the raw channel: `send` / `receive` block without looking at a context, a closed channel gives the zero value, `select` is the Go `select`. `Channel<E>` (P-30) is what coroutine code wants: `send` / `receive` are suspend functions that end with the cancellation, a closed channel throws `ClosedReceiveChannelException` / `ClosedSendChannelException`, `produce` closes it. `ch.asGo()` and `chan.asChannel()` convert for free, so a program mixes both and hands the channel to Go libraries.

**Gate and diagnostics (P-35).**
- Every coroutine golden case runs under `go run -race` (the `.race` marker), the `rt` tests under `go test -race`, and the e2e project `coroutine_fanout` (an HTTP fan-out against an `httptest` server: `async` / `awaitAll`, `withTimeoutOrNull`, a failing shard cancelling its sibling's request) under `go test -race`. A program that races is a bug in the program or in `rt`; there is no virtual time, so a test synchronises with `join` / `await` / channels and never asserts the order of two timers that are close to each other.
- **Traces.** An exception is stamped where it is made, so a failure of a child that is rethrown in the parent shows the child's frames (`at Step (x.kt:9)`, `at Worker (x.kt:13)`, `at main (x.kt:20)`): the goroutine boundary and the `rt` scope frames are not in the trace (golden `coroutine_trace`). The traces of parent and child are not stitched.
- **Debugger.** The frames view hides the synthetic `ctx` parameter of suspend frames, shows the scope of a coroutine lambda as `this`, and lists every goroutine that is in Kotlin code as a thread. Step Into on `launch { }` / `runBlocking { }` goes into the body (the `rt` builder is glue). See [debugging](debugging.md).
- **Not provided:** `GlobalScope`, `CoroutineScope(...)`, free `Job()`, dispatchers other than ignored markers, `SharedFlow` / `StateFlow`, virtual time. Unstructured work is a plain `go { }`.

### Coroutines: `suspend` and `runBlocking` (P-27, [ADR-0029](adr/0029-coroutines-on-goroutines.md))

A `suspend` function is an ordinary blocking Go function that takes the context first (D18: no state machine, no `Continuation`; a coroutine is a goroutine). Scopes and `launch` / `async` follow in the next section, cancellation after it, channels and `Flow` in P-30 to P-33; this section is the representation only. The names are those of `kotlinx.coroutines` (`import kotlinx.coroutines.runBlocking`), written in our own stdlib.

```kotlin
suspend fun fetch(id: Int): String = "item$id"
suspend fun load(ids: List<Int>, each: suspend (String) -> Unit) { for (id in ids) each(fetch(id)) }
fun main() = runBlocking { load(listOf(1, 2)) { println(it) } }
```
```go
func Fetch(ctx context.Context, id int) string { return "item" + strconv.Itoa(id) }
func Load(ctx context.Context, ids []int, each func(context.Context, string)) { ... each(ctx, Fetch(ctx, id)) ... }
func main() {
	defer rt.Uncaught()
	rt.RunBlockingUnit(func(ctx context.Context, this *rt.Scope) {
		Load(ctx, []int{1, 2}, func(ctx context.Context, it string) { fmt.Println(it) })
	})
}
```

| Kotlin | Go |
|---|---|
| `suspend fun f(a: Int): R`, a suspend method, an interface or abstract `suspend fun`, an override | `func F(ctx context.Context, a int) R`, a method with the same first parameter; Go interfaces and overrides follow the same rule |
| a call of a suspend function in a suspend body | the same call with the innermost `ctx` first: `F(ctx, 1)` |
| `suspend (A) -> R` (a parameter, a variable, a lambda) | `func(context.Context, A) R`; a suspend lambda has a `ctx` parameter of its own, which shadows the outer one |
| `suspend CoroutineScope.() -> R` | `func(context.Context, *rt.Scope) R`: the receiver follows the context. `CoroutineScope` is the Go `*rt.Scope` |
| `suspend inline fun` and a suspend lambda given to an inline function | inlined into the suspend caller, which keeps its `ctx` |
| `runBlocking { }` | `rt.RunBlocking(func(ctx, this *rt.Scope) T)` (`rt.RunBlockingUnit` when the block has no result): runs the block on the calling goroutine in a new root scope and returns its result; an exception of the block is thrown by the call |
| `suspend fun main()` | `func main() { defer rt.Uncaught(); rt.RunMain(func(ctx context.Context) { ... }) }`: an uncaught exception still ends the program with the trace and exit status 2 |
| `fun main() = runBlocking { ... }` whose block ends in a value | Kotlin infers `main`'s type from the block (`Any` for a `try` whose body is a `Job` and whose `catch` is `Unit`); Go's `main` has no result, so the call is a statement and its value is dropped (P-256, golden `run_blocking_main_value`). Kotlin/JVM does not take a `main` that returns a value as the entry point; gokotlin does, as written |

- A suspend function that never uses its context has the parameter anyway (a Go parameter may be unused, so `go vet` is quiet).
- The name `ctx` (and `context`, the Go package) is reserved: a parameter, local or lambda parameter of that name in a suspend function is renamed (`ctx_`, `context_`).
- Calling a suspend function from a function that is not suspend is an error of the Kotlin frontend (`Suspend function 'f' can only be called from a coroutine or another suspend function`); `runBlocking` is the bridge from `main`; from goroutine code that has a `Context`, use `runSuspending(ctx) { }` of `gokotlin.concurrent`, which keeps the caller's cancellation ([Concurrency (Go-native)](#concurrency-go-native-p-99-adr-0039)).
- Not supported (a diagnostic at the position, golden `suspend_unsupported`): a callable reference to a suspend function (`::f`; write the lambda `{ f(it) }`), a `suspend operator fun` (`plus`, `invoke`, `iterator`, ...: the conventions call it without a context; the frontend already rejects the delegate operators `getValue` / `setValue` as suspend), and the SAM conversion of a lambda to a `fun interface` whose method is suspend (write an `object : I { override suspend fun ... }`).
- A suspend member of a class that a `Box<*>` star projection reaches is not part of the erased interface (it needs a context), so it cannot be called through the star projection.

### Coroutines: scopes, `launch`, `async`, exceptions (P-28, [ADR-0029](adr/0029-coroutines-on-goroutines.md))

The structured builders of `kotlinx.coroutines` (`import kotlinx.coroutines.*`). A coroutine is a goroutine; a scope waits for the coroutines that were launched in it, and the exceptions of the children come back to the code that made the scope.

```kotlin
suspend fun both(): Int = coroutineScope {
    val a = async { work(1) }
    val b = async { work(2) }
    a.await() + b.await()
}
```
```go
func Both(ctx context.Context) int {
	return rt.CoroutineScope(ctx, func(ctx context.Context, this *rt.Scope) int {
		a := rt.Async(this, func(ctx context.Context, _this1 *rt.Scope) int { return Work(ctx, 1) })
		b := rt.Async(this, func(ctx context.Context, _this1 *rt.Scope) int { return Work(ctx, 2) })
		return a.Await(ctx) + b.Await(ctx)
	})
}
```

| Kotlin | Go |
|---|---|
| `runBlocking { }`, `coroutineScope { }`, `supervisorScope { }` | `rt.RunBlocking`, `rt.CoroutineScope(ctx, …)`, `rt.SupervisorScope(ctx, …)` (and `…Unit` for a block without a result): they return when the block and every coroutine launched in them have ended |
| `scope.launch { }` | `scope.Launch(func(ctx context.Context, this *rt.Scope) { … })`, a `rt.Job` |
| `scope.async { }`, `d.await()` | `rt.Async(scope, …)` (`rt.AsyncUnit` for `Deferred<Unit>`), a `*rt.Deferred[T]`; `d.Await(ctx)` |
| `job.join()`, `cancel()`, `cancelAndJoin()`, `isActive`, `isCompleted`, `isCancelled` | `j.Join(ctx)`, `j.Cancel()`, `j.CancelAndJoin(ctx)`, `j.IsActive()`, `j.IsCompleted()`, `j.IsCancelled()` |
| `awaitAll(a, b)`, `list.awaitAll()`, `joinAll(a, b)` | `rt.AwaitAll`, `rt.AwaitAllList`, `rt.JoinAll` |
| `list.joinAll()` (also of a `List<Deferred<T>>`) | inline: a `for` loop of `j.Join(ctx)` (P-135, Q259); `joinAll(*array)` is not supported, `list.joinAll()` instead |
| `awaitCancellation()` | `rt.AwaitCancellation(ctx)`: suspends until the coroutine is cancelled, then throws |
| `CancellationException` (also imported as `kotlin.coroutines.cancellation.CancellationException`, a typealias, P-135, Q261), `TimeoutCancellationException` | the exception classes `rt.CancellationException` (an `IllegalStateException`, as on the JVM) and its subclass |

- **Papercuts closed by P-135.** `async { delay(5); throw Boom() }` is a `Deferred<Nothing>` (`Nothing` as a type argument is `struct{}`, `rt.AsyncUnit`, Q279); a `suspend (Animal) -> Int` value used as `suspend (Dog) -> Any` gets the adapter that forwards `ctx` (Q256); an unexported top-level function or property called `ctx` or `context` is `ctx_` / `context_` in Go (Q254); `rt.Scope` ignores the `CancellationException` of a cancelled sibling as a failure (Q248); every builder with a result has its Unit twin (`unitTarget`, Q253). Golden `coroutines_papercuts`. **Dropped (documented, not fixed):** the real `kotlinx-coroutines` artifact cannot be on a gokotlin program's classpath, there is none (Q251); no `kotlin.time.Duration` overloads (Q263); `Mutex.lock()` stays non-cancellable (Q269).
- **Structured only.** `GlobalScope`, `CoroutineScope(context)`, a free `Job()`, `CoroutineName`, `CoroutineExceptionHandler`, `CoroutineStart` and `+` on contexts are not declared (an unresolved reference). Unstructured work is a plain `go { }`.
- **The first failure wins.** A coroutine that throws (an exception, or a Go panic, which is converted as a `catch` converts it) cancels its scope: its siblings stop at their next suspension point, the scope waits for them, and `coroutineScope` / `runBlocking` throw **the same exception object** in the calling goroutine. The stack of that exception is the child's (where it was made), so a trace shows the real origin. Later failures are in its `suppressed`; the exception of the scope's own block is a failure like any other. A failing `async` also fails the scope, even when its `await()` is caught.
- **A `CancellationException` is not a failure.** A child that ends because it was cancelled does not cancel its parent, and the cancellation exception that it throws is never reported as the scope's exception. A coroutine that throws a `CancellationException` itself ends only itself. A coroutine that is launched into a scope that is cancelled already never runs.
- **`supervisorScope`:** a failing child does not cancel the scope or its siblings. A failing `launch` is printed as an uncaught exception (`Exception in thread "main" …` and the trace, on the standard error) and everything else goes on; a failing `async` only throws at its `await()`. An exception of the supervisor's own block fails the scope normally.
- **`await()` and `join()`** throw a `CancellationException` when the *caller* is cancelled while it waits; `join` does not throw the failure of the coroutine it waits for (the scope does), `await` does. When the caller is cancelled because the awaited coroutine itself failed, `await` throws that failure.
- **`catch (e: Exception)` catches the cancellation.** As on the JVM, `CancellationException` is an `IllegalStateException`, so a `catch (e: Exception)` (or `catch (e: IllegalStateException)`, `RuntimeException`) around a suspension point swallows the cancellation of the coroutine; a `catch` that is not meant to end the coroutine must rethrow it (`catch (e: CancellationException) { throw e }` before the general one). Golden `cancellation_exception_catch` shows both.
- A scope block whose last statement is `throw` (`coroutineScope { …; throw e }`, `withTimeout(1) { throw e }`) has the result type `Nothing`, which is no Go result, like `Unit`: no type argument is needed. A function that returns `Nothing` is a Go function without a result; a body that ends in a call of one gets `panic(rt.Unreachable())`.

### Coroutines: cancellation, `delay`, timeouts (P-29, [ADR-0029](adr/0029-coroutines-on-goroutines.md))

Cancellation is **cooperative**: it is the `context.Context` that every suspend function passes on, and only a suspension point looks at it. `delay`, `yield`, `join`, `await`, `ensureActive()` and every other `rt` primitive that blocks throw a `CancellationException` when the context is cancelled; **Go cannot interrupt a CPU loop**, so a loop that never suspends must poll `isActive` (or call `ensureActive()`), or it never stops.

| Kotlin | Go |
|---|---|
| `delay(ms)` | `rt.Delay(ctx, ms)` (milliseconds as a `Long`: there is no `kotlin.time.Duration`, so no `delay(Duration)` / `withTimeout(Duration)`, P-135, Q263): a timer and a `select` on `ctx.Done()`; the timer is stopped on every way out (no leak). `delay(0)` only checks the cancellation |
| `yield()` | `rt.Yield(ctx)` (`runtime.Gosched` after the cancellation check) |
| `isActive` (in a scope block), `ensureActive()` | `this.IsActive()`, `this.EnsureActive()`; `currentCoroutineContext()` is the plain `ctx`, so `currentCoroutineContext().isActive` / `.ensureActive()` are `rt.IsActive(ctx)`, `rt.EnsureActive(ctx)` (P-135, Q264) |
| `withTimeout(ms) { }` | `rt.WithTimeout(ctx, ms, …)`: a scope like `coroutineScope` that is cancelled after `ms` milliseconds and throws a `TimeoutCancellationException` (`Timed out waiting for 50 ms`) |
| `withTimeoutOrNull(ms) { }` | the same, the result is `null` on a timeout (`rt.WithTimeoutPair`) |
| `withContext(Dispatchers.IO) { }` | `rt.WithContext(ctx, rt.DispatchersIO, …)`: a scope; the dispatcher is ignored |
| `withContext(NonCancellable) { }` | `rt.WithContext(ctx, rt.NonCancellable, …)`: the block gets `context.WithoutCancel(ctx)`, so a `finally` of a cancelled coroutine can still suspend |

- A timeout of an inner `withTimeout` cancels only its own scope, never the outer one. An outer deadline reaches through the inner scopes: the exception that comes out is the outer one. A timeout is only noticed at a suspension point of the block; its children are cancelled and have finished when the exception arrives. `withTimeout(0)` throws at once, without running the block.
- **Dispatchers:** `Dispatchers.Default`, `.IO` and `.Unconfined` exist and are **ignored** (`launch(Dispatchers.IO) { }`, `async(Dispatchers.Default) { }`, `withContext(Dispatchers.IO) { }` compile and run on the goroutine tree as usual); there is no `Dispatchers.Main` and no `newSingleThreadContext`. A `CoroutineContext` is the Go `context.Context` (`coroutineContext` of a scope, `currentCoroutineContext()`); it has no elements.
- In a `finally` block of a cancelled coroutine every plain suspension point throws at once (the context is cancelled); wrap the cleanup in `withContext(NonCancellable) { … }`.
- `delay` and the timeouts take milliseconds as `Long` (no `Duration`, Q263). There is no virtual time: tests synchronise with `join` / `await` / channels and use `delay` only for "much longer than the test".

### Coroutines: `Mutex` and `withLock` (P-32, [ADR-0029](adr/0029-coroutines-on-goroutines.md) section 8)

`import kotlinx.coroutines.sync.*`. A `Mutex` is the Go `*sync.Mutex`; `withLock` is inline, so the lock and the unlock are written around the block (as `use`) and the output has no call to `withLock`.

| Kotlin | Go |
|---|---|
| `Mutex()` | `new(sync.Mutex)` |
| `Mutex(true)` (`Mutex(locked = true)`) | `rt.NewMutexLocked(true)`: held from the start (P-135, Q267). The `owner` parameters of kotlinx are not declared: they only serve its reentrancy check |
| `m.lock()` (suspend) | `m.Lock()`: waits; not cancellable |
| `m.unlock()` | `m.Unlock()` |
| `m.tryLock()` | `m.TryLock()` |
| `m.isLocked` | `rt.MutexIsLocked(m)`: a snapshot, the lock is tried |
| `m.withLock { … }` | `m.Lock()`, the block, `m.Unlock()` in a `defer`: a `return`, `break` or an exception out of the block releases the lock |

- **Not cancellable.** `lock()` does not wake when its coroutine is cancelled, it waits until the lock is free (ADR-0029 Open decision 7, owner: `sync.Mutex`). A `Semaphore` is not declared.
- **Not reentrant**, as in Kotlin: a coroutine that calls `withLock` on a `Mutex` it holds waits forever. `unlock()` is not a suspend function (as in kotlinx, where it is not); the `owner` parameters are not declared.
- Golden `mutex` shows the counter of many coroutines (exact), a `return` and an exception out of the block, and `isLocked`.

### Coroutines: `Channel`, `produce` (P-30, [ADR-0029](adr/0029-coroutines-on-goroutines.md) section 6)

`import kotlinx.coroutines.channels.*`. A `Channel<E>` is the **same Go `chan E`** as the raw `Chan<E>` above (`SendChannel<E>` is `chan<- E`, `ReceiveChannel<E>` is `<-chan E`), so `ch.asGo()` and `chan.asChannel()` are the identity and a program mixes both with Go libraries. What differs is the behaviour: the operations are suspend functions that wake up when their coroutine is cancelled, and a closed channel is an exception, not a zero value.

| Kotlin | Go |
|---|---|
| `Channel<E>()` / `Channel<E>(n)` / `Channel<E>(Channel.BUFFERED)` | `make(chan E)` / `make(chan E, n)` / `make(chan E, 64)` (`RENDEZVOUS` is 0) |
| `ch.send(v)` | `rt.Send(ctx, ch, v)`: `select { case ch <- v: … case <-ctx.Done(): throw }`; a closed channel throws `ClosedSendChannelException` |
| `ch.receive()` | `rt.Receive(ctx, ch)`: the same `select`; a closed, drained channel throws `ClosedReceiveChannelException` (a `NoSuchElementException`) |
| `ch.receiveCatching()`, `ch.tryReceive()`, `ch.trySend(v)` | `rt.ReceiveCatching(ctx, ch)`, `rt.TryReceive(ch)`, `rt.TrySend(ch, v)`: a `ChannelResult` with `isSuccess`, `isFailure`, `isClosed`, `getOrNull()`, `getOrThrow()` |
| `ch.close()` | `rt.CloseChannel(ch)`: true, or false when it was closed already (the Go `close` would panic) |
| `for (x in ch)` | `_t := rt.NewChannelIterator(ch); for _t.HasNext(ctx) { x := _t.Next() … }`: a cancellable loop |
| `ch.consumeEach { }` | the same loop (inline) |
| `produce { send(x) }` / `produce(n) { }` | `rt.Produce(scope, n, func(ctx, this *rt.ProducerScope[E]) { this.Send(ctx, x) })`: a child coroutine of the scope |

- **Cancellation.** A receive or a send that blocks (a loop over an empty channel, a send nobody receives) throws the `CancellationException` when its coroutine is cancelled (`job.cancel()`, a failing sibling, `withTimeout`); no goroutine is left behind.
- **`produce`.** The channel is closed when the block **and its children** have ended, also when the block is cancelled. A block that **fails** fails the scope (its exception is what the scope throws) and leaves the channel open: the consumers are woken by the cancellation of the scope, not by a close (Kotlin closes it with the exception, which would let a consumer see the end first). In the block `this` is a `CoroutineScope` (`launch`, `async`, `isActive`) and a `SendChannel` (`send`, `trySend`, `close`, `channel`; `fill(this)` passes its channel).
- **Invariant (Q154, resolved).** `Channel<Dog>` is **not** a `ReceiveChannel<Animal>` (a Go channel cannot be copied; the compiler reports the type mismatch). `Channel<E>` goes where its two directions are expected, as a Go channel does. A channel of `Unit` is `chan struct{}`.
- **Not supported, with a message:** `Channel.UNLIMITED` and `Channel.CONFLATED` (a Go channel has a fixed buffer: use a size); `is` / `as` to a channel type (`x is ReceiveChannel<*>`: a Go channel carries no direction at run time). `close(cause)`, `cancel()`, `isClosedForSend`, `actor`, broadcast channels and `select` clauses on `Channel` (use `asGo()` and the `select` of the `kotlin` package) are not declared. `consumeEach` does not cancel the channel when its action throws.
- Goldens `channels`, `channel_variance_unsupported`, `channel_direction_unsupported`.

### Coroutines: minimal cold `Flow` (P-33, [ADR-0029](adr/0029-coroutines-on-goroutines.md) section 9)

`import kotlinx.coroutines.flow.*`. A `Flow<T>` is the Go function `rt.Flow[T]` = `func(ctx context.Context, emit func(context.Context, T))`, a `FlowCollector<T>` (the `this` of `flow { }`) is the `emit` function: `emit(x)` is `this(ctx, x)`. It is **cold**: nothing runs before `collect`, and every `collect` runs the body again. The operators are inline Kotlin functions that make a new flow around the upstream one, so a lambda of yours is the body of a plain Go closure (no reflection, no `any`).

| Kotlin | Go |
|---|---|
| `flow { emit(x) }` | `rt.NewFlow(func(ctx, this func(ctx, T)) { … })`; `emit` also checks the cancellation, so an endless flow ends with its collector |
| `f.collect { v -> … }` | `f(ctx, func(ctx context.Context, v T) { … })`; `f.collect()` is `rt.FlowCollect(ctx, f)` |
| `map`, `filter`, `onEach`, `transform` | `rt.NewFlow(func(ctx, this …) { up(ctx, func(ctx, v T) { … }) })` (inline) |
| `take(n)`, `drop(n)`, `first()` | `rt.FlowTake`, `rt.FlowDrop`, `rt.FlowFirst(ctx, f)` |
| `toList()`, `count()` | inline: a `collect` that fills a list / counts |
| `flowOn(ctx)` | the flow itself (there are no dispatchers) |
| `f.launchIn(scope)` | `scope.Launch(func(…) { rt.FlowCollect(ctx, f) })` |
| `list.asFlow()` | a flow that walks the list |

- **`take(n)` / `first()` stop the upstream** with an internal panic that only the operator that raised it recovers (Kotlin's `AbortFlowException`): the `finally` blocks of the flow's body run, the code after the loop does not. As in Kotlin a `catch (e: Exception)` around the `emit` in the body would swallow it: rethrow what you did not mean to handle (`throw e` ends the collection as it should since P-505, also in `use { emit(x) }`). `take(0)` throws `IllegalArgumentException`, `first()` of an empty flow `NoSuchElementException`.
- An exception of the collector comes out of the `emit` in the flow's body and goes on from there, as in Kotlin.
- `Flow` and `FlowCollector` are **invariant** (a Go function type is). Not offered: `SharedFlow`, `StateFlow`, `channelFlow`, `buffer`, `conflate`, `combine`, `zip`, `catch`, `retry`, `flowOf`, `collect(FlowCollector)` and collector objects (`object : FlowCollector<T>`).
- Golden `flow`.

### Coroutines: the context in Go library calls (P-34, [ADR-0029](adr/0029-coroutines-on-goroutines.md) section 4, Open decision 4a)

A Go function that blocks (HTTP, a database) takes a `context.Context`; the bind stubs show it as the interface `go.context.Context` (`newRequestWithContext(ctx: Context?, …)`, `request.context()`). Pass the coroutine's context **explicitly**:

```kotlin
val request = newRequestWithContext(goContext(), "GET", url, null)
val response = defaultClient!!.`do`(request)
```

- `goContext()` (suspend) is the `ctx` of the calling suspend function; `coroutineContext.asGo()` / `currentCoroutineContext().asGo()` are the same value. The type is **inferred from where the value goes** (`go.context.Context`), so the call has no Go counterpart but `ctx` itself: `http.NewRequestWithContext(ctx, "GET", url, nil)`. The function is generic and not checked: use it only where a `context.Context` is expected. A Go function is never given the context by itself (ADR-0029 decision 4a; the automatic variant is not planned).
- When the coroutine is cancelled (`job.cancel()`, a failing sibling, `withTimeout`) the Go call returns an error, which is thrown as a `GoError` like every Go error. net/http reports the **cause of the context** in its text (`Get "http://…": Timed out waiting for 300 ms`). A coroutine that ends with such an error **while it is cancelled** is counted as cancelled, not failed: its scope does not fail, and `withTimeout` throws its `TimeoutCancellationException`. The `GoError` is a plain exception inside the coroutine (`catch (e: GoError)` sees it). The same error of a coroutine that is not cancelled (`http.Client.Timeout`, a refused connection) is an ordinary failure.
- A name that two stub packages share (`newRequestWithContext` of `net/http` and `net/http/httptest`) is ambiguous with two star imports: import the one you mean by name.
- Golden `ctx_http`: an `httptest` server whose handler blocks until the client's request context is done; `withTimeout`, `withTimeoutOrNull` and `cancelAndJoin` interrupt the request and the server sees the client go.

### Go binding stubs (S5-04)

The Go packages of `go.mod` are seen by Kotlin through generated stubs, `build/gokt/bindings/go/<import path>.kt`, one file per package, never edited by hand ([ADR-0009](adr/0009-go-binding-stubs.md)). The Go package `net/http` is the Kotlin package `go.net.http` (`import go.net.http.*`), `github.com/google/uuid` is `go.github.com.google.uuid`; a character that is not valid in a Kotlin name becomes `_`: `github.com/gin-gonic/gin` is `import go.github.com.gin_gonic.gin.*`. A program calls them like Kotlin functions ([Calling Go](#calling-go-s5-07)).

| Go | Kotlin |
|---|---|
| `func ListenAndServe(addr string, h Handler) error` | `fun listenAndServe(addr: String, handler: Handler?)` throws `GoError`; `listenAndServeResult(...)`: `Result<Unit>` |
| `func ReadFile(name string) ([]byte, error)` | `fun readFile(name: String): ByteArray` throws; `readFileResult(name)`: `Result<ByteArray>` |
| `func Cut(...) (a, b string)` / `(A, B, C)` | `Pair<String, String>` / `Triple<A, B, C>`, destructurable; more than three results: not in the stub |
| `func(...) (A, B, error)` | `Pair<A, B>`, throws, plus `fResult` |
| `*T` | `T?` as a parameter of a function or method that Kotlin calls, as a result and as a field (P-19, Q158: `nil` is `null`, a non-null argument needs no check); `T` inside another type (`[]*T` is `List<T>`) and as a parameter of a callback or interface method that Kotlin implements; `*string`, `*int`, `*uint16`, `*int64` are `String?`, `Int?`, `UShort?`, `Long?`, a pointer to a named number, string or slice (`*time.Duration`, `*UserProperties`) is `Duration?`, `UserProperties?` in every position, and `*uint32`, `*int32`, `*uintptr` are `UInt?`, `Int?`, `ULong?` as a field and a result (P-442, below) |
| `type T struct{...}` | `class T` with a zero-value constructor `T()`, its fields as properties, its methods, `copy()` |
| embedded field | its fields and methods are members of the outer class |
| `type I interface{...}` | `interface I`; a type is a subtype of the Go interfaces it satisfies, also when the type is declared by a package that the interface's package imports (P-66: `syscall.Signal` is an `os.Signal`, so `notify(c, interrupt, SIGTERM)` compiles); P-75: a struct counts too when its pointer satisfies the interface (`os.File` is a `net/http.File`, so a file is passed where `http.File` is expected); P-540: also when neither package imports the other (below) |
| `func(A) R` | `(A) -> R` (trailing lambdas work); a named function type (`CancelFunc`) can be called |
| `type Header map[string][]string`, `type StringSlice []string` (with methods) | `class Header` with its methods; `Header()` is the empty `make(http.Header)` (a nil map would panic on the first write), `StringSlice()` the empty `sort.StringSlice{}` (P-158); the map members `x[k]`, `x[k] = v`, `k in x`, `remove`, `size`, `keys`, `for ((k, v) in x)` (a slice type: `x[i]`, `x[i] = v`, `size`, `for (e in x)`) where the name is free (P-316) |
| `type Mode uint32`, `type Duration int64` (named integer types) | `class FileMode`, made by a constructor-like call and read by `toInt()` / `toLong()` (P-64, below) |
| `type HTML string`, `type On bool` (named string and bool types, P-571) | `class HTML`, made by `HTML("<b>")` and read by `toPlainString()`; `class On`, made by `On(true)` and read by `toBoolean()` (below) |
| `...T` | `vararg x: T` |
| `[]T`, `map[K]V` | `List<T>`, `Map<K, V>` (parameters and results); `MutableList`, `MutableMap` for a field or variable |
| `chan T`, `<-chan T`, `chan<- T` | `Chan<T>`, `RecvChan<T>`, `SendChan<T>`; `<-chan time.Time` (a struct by value) is `RecvValChan<Time>` |
| `const`, `var` | `const val` (named types and runes beyond a `Char` literal: `val`), top-level property |
| Go doc comment | KDoc |

- **A pointer to a type alias (P-643)** is a pointer to the type that the alias names: with `type OwnAlias = Own`, `func NewOwn() *OwnAlias` is `newOwn(): Own`, for an alias of the package, of another package, of an alias, and in results, parameters and fields. An alias of a func, map, slice, interface or pointer type stays what a pointer to that type is. A type of an `internal` package or an unexported type that has an exported alias (`type ImageBuf = image.ImageBuf` of gg) is spelled with the alias in Go, `*gg.ImageBuf`; Kotlin sees it as any type of the package (P-660): its exported methods and fields, the constants of its type (`FormatRGBA8`), its kind (struct, interface, named number). Import the alias, `go.github.com.gogpu.gg.ImageBuf`; the internal package has no functions in Kotlin. Without members stay a type that no bound package exports an alias of, and an alias of a generic type (`type Ints = list.List[int]`). E2e case `go_type_aliases`.
- **A name that the binding leaves out says why (P-643)**: `Unresolved reference 'rename'. (the binding leaves out the Go func Rename: pointer to an interface)`, for an import, a call and a member; the reason is the `// omitted: ...` comment of the stub.
- A named function, map or slice type that Kotlin sees as the plain Kotlin type is a `typealias`: `gin.HandlerFunc` is `(Context) -> Unit` (`r.get("/x", { c -> … })`, `cancel()` work; a trailing lambda cannot be a `vararg`, write it in the parentheses), `gin.H` is `Map<String, Any?>` (`val h: H = mapOf("error" to msg)`). The rule (ADR-0013): not generic, the type maps without conversions and has no `error` result, and it has no methods, or only Go-side hooks (`Marshal*`, `Unmarshal*`, `GoString`), which the alias drops (the stub says `// omitted: methods of H ...`). A type with methods Kotlin could call (`http.HandlerFunc`, `http.Header`) is still a class that can be called. **Func types with an `error` (P-287, [ADR-0038](adr/0038-stdlib-ext-sources.md) amendment):** a named func type whose only conversion is an `error` parameter or its single `error` result is an alias too, of the Kotlin function type with `GoError?` in those places: `fs.WalkDirFunc` is `(String, DirEntry, GoError?) -> GoError?`, `filepath.WalkFunc` is `(String, FileInfo, GoError?) -> GoError?`, so `walkDir(fsys, ".") { path, d, err -> ... }` and `walk(root) { path, info, err -> ... }` take a trailing lambda. Such an alias carries no `@GoNamedType` (Kotlin's function value has `rt.GoError` where Go has `error`, so it is not the Go type), and every Go parameter, result and field of the type carries the conversion of the lambda below (*Writing slice and function fields*). **Func types with the results `(T, error)` (P-314, [ADR-0038](adr/0038-stdlib-ext-sources.md) amendment):** such a type is an alias as well, of the function type that returns the `T`; the error is the exception that the function throws, as for every Go call: golang-jwt's `type Keyfunc func(*Token) (interface{}, error)` is `(Token) -> Any?`, `zip.Compressor` is `(Writer) -> WriteCloser?`, so `parseWithClaims(token, claims, { t -> secret })` and `zw.registerCompressor(99u) { w -> MyWriter(w) }` take a lambda (see *A lambda written at the place* below for the error). The `T` must need no conversion (a `[]byte` or struct-by-value `T` keeps the class). A named func type with three or more results (`(A, B, error)`), an `error` result that is not the last, a `[]byte` or struct-by-value parameter, or methods stays a class that can be called (no Go standard type of that kind has an `error` result). **A signature that names an unexported Go type stays a class (P-304, GK-112):** moby's `type Opt func(*clientConfig) error` is the class `Opt` of v0.7.1, not an alias: no Kotlin lambda can be written for it outside its package (Go code there cannot name `*clientConfig`), and the values that Go makes pass through as they are, `new(withHostFromEnv(), withAPIVersionNegotiation())` is `client.New(client.WithHostFromEnv(), client.WithAPIVersionNegotiation())` (each option checked non-null, P-160), also through a `val` and as a spread of a `List<Opt>`. The rule looks at every type in the signature: a parameter or result, also through a pointer, slice, map, type argument or a func / struct / interface literal. **The named type is kept where Go needs it (Q186, ADR-0018):** the alias carries the Go type (`typealias H = @GoNamedType(...) Map<String, Any?>`), and a value whose declared type is the alias (`val h: H = mapOf(...)`, a parameter `h: H`) that is passed to a Go parameter of another type (an `any`: `c.XML(200, h)`) is converted, `c.XML(200, gin.H(h))`, so the Go-side methods are found (`MarshalXML` of `gin.H`, a custom `MarshalJSON` / `MarshalText` of a named slice or map). A value from Go keeps its dynamic named type anyway. **Nested positions (P-137, Q201):** the same conversion applies wherever a value whose declared type is the alias goes where an `Any` is expected: a value of a map literal (`val outer: H = mapOf("meta" to meta)` with `meta: H`, so `encoding/xml` meets `gin.H` and not a plain map), an element of a `listOf<Any>(...)`, the result of a function typed `Any`; a read-only `List<H>` / `Map<K, H>` given as an `Any` is converted element by element (`rt.ConvertAll[gin.H](xs)`). Limit: the conversion is made where the *declared* type is the alias, so a `mapOf(...)` passed directly (`c.xml(200, mapOf(...))`) stays a plain `map[string]any`; write `val h: H = ...` first. A mixed `mapOf("a" to "x", "n" to 1)` or `listOf("a", 1)` (Kotlin infers `Comparable<*>`) is `map[string]any` / `[]any`.
- Names: functions, methods, fields and variables are lowerCamel (`ServeHTTP` is `serveHTTP`, `URL` is `url`), types and constants keep their Go name; a Kotlin keyword is in backticks (`` `in` ``).
- `any` / `interface{}` is `Any?`, `error` is `GoError?`; an interface parameter takes `null` for Go's `nil`.
- **Nullability of a Go result (P-124, Q481).** The stub decides `T` or `T?` from the Go signature and its doc comment only (`stubgen/TypeMapper`, `PackageStub.isConstructor` and `isFluent`); a `!!` on a call is then either needed or reported as unnecessary by the compiler, so read the stub (`build/gokt/bindings/go/<path>.kt`) when in doubt.
  0. **Non-null results, checked at the call (P-160, GK-025, [ADR-0048](adr/0048-non-null-go-results.md)).** Three rules make a result non-null that the rules below would make nullable; each such value is checked where Go returns it (`rt.NonNil(x, "url.Parse")`), so a `nil` that Go returns anyway is a `NullPointerException` at the call (`url.Parse returned nil where its binding declares a non-null result`), never a nil that a later statement dereferences. Not checked (P-320): the built-in symbols below whose Go documentation guarantees the value (next item).
     - **`(T, error)`**: the value of a function or method with one value and an `error` is non-null in the throwing form: `parse(s): URL`, `open(name): File`, `dial(...): Conn`, `newRequest(...): Request`, `listener.accept(): Conn`. The `fResult` twin keeps `Result<T?>` (use it for a Go function that returns `nil, nil`). A doc that says the value can be nil without an error keeps `T?` (`proxyFromEnvironment(req): URL?`: "A nil URL and nil error are returned if ..."); what the doc says about the error ("if err is nil") or a non-nil value does not count, and a method of a Go interface (and one that implements it) is non-null whatever its doc says. Not affected: two or three values with an error (`os.Pipe(): Pair<File?, File?>`), `error` and `any` values (`Decoder.token(): Any?`), a pointer to a basic type (`Int?` is the Go `*int`).
     - **Functional options**: a function of a package whose only result is a defined func type of that package and that takes no value of that type is non-null (doc without `nil`): `progress.withWidth(30): Option`, `lipgloss.lightDark(dark): LightDarkFunc`, `tea.tick(d, fn): Cmd`. `tea.batch(vararg cmds: Cmd?): Cmd?` takes `Cmd`s and stays nullable (it returns nil when all of them are nil).
     - **`bind.nonNull`** in `gokt.yaml` (project layout, below) lists Go symbols, `<import path>.<Func>`, `<import path>.<Var>`, `<import path>.<Type>.<Method>`, `<import path>.<Type>.<Field>`: `charm.land/lipgloss/v2.Color` makes `color(s): Color`, `encoding/base64.StdEncoding` makes `stdEncoding: Encoding`, `net/http.Request.Context` makes `req.context(): Context`, `net/http.Request.URL` makes the field `req.url: URL` (P-236: each read is checked, `rt.NonNil(req.URL, "http.Request.URL")`, and `net/http.Response.Body` (P-451); a promoted field too). A listed function whose result is a slice of interfaces gets non-null elements (P-236: `os.ReadDir(name): List<DirEntry>`, not `List<DirEntry?>`; the call of a function that a project lists checks every element, `x.F returned a nil element where its binding declares non-null elements`). Always listed: the `context` constructors (`background()`, `todo()`, `withCancel`, `withTimeout`, `withDeadline`, the `...Cause` forms, `withValue`, `withoutCancel`), `net/http.Request.Context` and `os/signal.NotifyContext`, so `val (ctx, cancel) = withCancel(background())` needs no `!!` (`ctx, cancel := context.WithCancel(...)`; a function that a project lists is followed by `rt.NonNilResults("pkg.F", a, b)`). Since P-236 (GK-058, GK-063) also: `os.Stdin` / `Stdout` / `Stderr`, the encodings `encoding/base64.StdEncoding` / `URLEncoding` / `RawStdEncoding` / `RawURLEncoding` and `encoding/base32.StdEncoding` / `HexEncoding`, `net/http.MaxBytesReader`, `crypto/hmac.New`, `net/http/httptest.NewRequest` / `NewRecorder` / `NewServer`, `bufio.NewScanner` / `NewReader` / `NewWriter`, `bytes.NewBuffer` / `NewReader`, `strings.NewReader`, since P-451 `net.Pipe` (both ends) and the field `net/http.Response.Body` (`resp.body.close()` needs no `!!`; a field, so each read is checked, `rt.NonNil(resp.Body, "http.Response.Body")`: a `Response()` built in Kotlin has none), since P-278 `log/slog.New` / `NewJSONHandler` / `NewTextHandler` and, in `database/sql`, `DB.BeginTx` / `Conn.BeginTx` (the `Tx`; `Begin` is not listed) and `DB.QueryRow` / `QueryRowContext`, `Tx.QueryRow` / `QueryRowContext`, `Conn.QueryRowContext` (the `Row`, "always returns a non-nil value"): `db.queryRow(sql, id).scan(...)` needs no `!!`; since P-315 (RW-16) `io.Discard` and the interface method `net.Listener.Addr` (`log.new(discard, "", 0)`, `splitHostPort(listener.addr().toString())`; `net.Conn.LocalAddr` / `RemoteAddr` are not listed, their doc says "if known"); `testing.T.Context` is not listed (the stubs declare it on the interface `testing.TB`, Q689), the entries of `os.ReadDir` and `io/fs.ReadDir`, and the field `net/http.Request.URL`: `stdin.name()`, `rawURLEncoding.encodeToString(b)`, `bufio.newScanner(stdin)`, `hmac.new(h, key).sum(null)`, `for (e in readDir(dir)) e.name()`, `r.url.query()` need no `!!` (the reasons are in [ADR-0048](adr/0048-non-null-go-results.md), P-236 amendment). **The built-in symbols are trusted (P-320, RW-15):** a function, package variable or method of a concrete type on this list is the plain Go call or read, without `rt.NonNil` (`context.Background()`, `os.Stdout`, `r.Context()`, `ctx, cancel := context.WithCancel(bg)` without `rt.NonNilResults`, `rt.Must(db.BeginTx(ctx, nil))`): its Go documentation guarantees the value, so the check could only fail if a Go program broke that guarantee itself (a library that sets `os.Stdout = nil`; Kotlin then sees the nil at its first use). The fields `net/http.Request.URL` and `net/http.Response.Body` (a `Request()` or `Response()` built in Kotlin has none) and the interface method `net.Listener.Addr` with the methods that implement it (a Kotlin implementation may return `null`) keep the check, and so does every other symbol of a project's `bind.nonNull` (a built-in symbol that the project lists as well stays trusted). A method of a Go interface can be listed (P-315): the interface's member and the members of the bound types that implement it are non-null and checked at the call, and a Kotlin class that implements it may still return `null` (next item). A symbol that names nothing bound, a constant or a declaration without a nilable result is a warning (`gokt: bind.nonNull: 'x' ... (ignored)`); the lists of the project's gokotlin libraries (`dependencies:`) are added. A symbol whose Go package only the tests import is not warned about by a plain `gokt build` (it does not compile the tests; `gokt build --tests` lists it, P-266), while a misspelt symbol is still a warning.
     - A `!!`, `?.` or `?:` on such a result is now the compiler's "unnecessary non-null assertion" warning: remove it.
     - **A Kotlin class that implements a Go interface may return `null` there (P-315, RW-03, [ADR-0048](adr/0048-non-null-go-results.md) amendment P-315).** Go uses nil for "absent" in an implementation: golang-jwt's `Claims.GetExpirationTime() (*NumericDate, error)` returns `(nil, nil)` for a token without `exp`. A member that implements an interface method whose result rule 0 made non-null may declare that result nullable: `override fun getExpirationTime(): NumericDate? = null`, and Go gets `(nil, nil)`; for several values (a listed method) each checked value of the `Pair` / `Triple` may be nullable (`Pair<NumericDate?, NumericDate>`). `T` stays valid too. A call through the Go interface keeps the non-null result and its check (`claims.getExpirationTime(): NumericDate`; a Kotlin implementation that returned `null` is the `NullPointerException` `jwt.Claims.GetExpirationTime returned nil where its binding declares a non-null result` at the call), a call through the class has the class's `NumericDate?`. Only the checked values: a result that is non-null without a check (a `String`, a channel of P-140) keeps Kotlin's "Return type ... is not a subtype" error, and so does a return type inferred from a bare `= null` (`Nothing?`): write the type. IntelliJ does not know the rule and marks such an override red (the `gokt` build accepts it; Q784). Golden `go_iface_nil_result` (`http.RoundTripper` returning `null`, `http.Client` reports Go's "returned a nil *Response with a nil error"), e2e `go_iface_nil_claims` (a `Claims` of jwt's shape checked with `== nil` by Go).
  1. A result that is a pointer to a bound struct, `*T`, is `T?`, unless rule 0 or 2 applies. A struct by value (`time.Time`) is `T`; a pointer to a basic type is `Int?`, `String?`; an interface result is `T?` (`GoError?`, `Any?`); a function value is `(…)?`; a defined Go func type (`tea.Cmd`, `type Cmd func() Msg`) or an alias of one is `Cmd?` (P-154: the same nil as the function value it is; a `Cmd` result of `tea.Batch` or of a method is `Cmd?`; rule 0 makes functional options and `tea.Tick` non-null); a channel is `Chan<T>?`; a slice or a map, a defined slice or map type included, is never `null` in a result (the defined chan type is not `null` either, a known gap, see Q484). Go may still return a nil slice or map there (`bytes.TrimSpace` of only spaces, `slices.Sorted` of nothing, `maps.Clone` of nil, the field of a zero struct): it reads as empty, and where it may reach a nullable place the read is `rt.OrEmpty(x)` / `rt.OrEmptyMap(m)`, so it is the empty value and never `null` (P-340, *Nullable collections*). A defined slice or map type (`http.Header`) is a class and is not converted.
  2. A single pointer result without `error` is `T` (non-null, trusted: no check) only in these two cases, and only when the doc comment does not mention `nil`: a function of the same package whose **only** result is `*T` of one of its structs (no `error`), whatever its name (`New…`, `Must…`, `Default`, `Command`: P-127 replaced the `New` prefix test of P-111), or a pointer-receiver method with at least one parameter whose only result is its own type `*T` (P-111, the builder steps). A method without parameters gives `T?`; a function with an `error` result is rule 0.
  3. A doc that says `nil` (`os.NewFile`: "The returned value will be nil if fd is not a valid file descriptor") keeps `T?`. A function whose doc does not say so but that returns nil is the risk of the rule (a Go nil pointer panic with the `//line` of the Kotlin call, [ADR-0009](adr/0009-go-binding-stubs.md) amendment P-127).

  | Go | stub | why |
  |---|---|---|
  | `func Open(driverName, dataSourceName string) (*DB, error)` | `database/sql` `open(...): DB`, `openResult(...): Result<DB?>` | `(T, error)`, rule 0 (checked) |
  | `func (db *DB) Query(query string, args ...any) (*Rows, error)` | `query(...): Rows` | `(T, error)`, rule 0 |
  | `func (db *DB) Begin() (*Tx, error)` | `begin(): Tx` | `(T, error)`, rule 0 |
  | `func LoadLocation(name string) (*Location, error)` | `time` `loadLocation(name): Location` | `(T, error)`, rule 0 |
  | `func (c *Client) Get(url string) (*Response, error)` | `net/http` `Client.get(url): Response` | `(T, error)`, rule 0 (the doc's "When err is nil" does not count) |
  | `func ProxyFromEnvironment(req *Request) (*url.URL, error)` | `net/http` `proxyFromEnvironment(req): URL?` | the doc says "A nil URL and nil error" |
  | `func Background() Context` | `context` `background(): Context` | built-in `bind.nonNull` (trusted, not checked: P-320) |
  | `func Color(s string) color.Color` | lipgloss `color(s): Color?` | an interface result; `Color` with `bind.nonNull: [charm.land/lipgloss/v2.Color]` |
  | `func NewServeMux() *ServeMux` | `net/http` `newServeMux(): ServeMux` | one pointer result, no `nil` in the doc (`!!` is reported as unnecessary) |
  | `func NewDecoder(r io.Reader) *Decoder` | `encoding/json` `newDecoder(r): Decoder` | one pointer result, no `error` |
  | `func NewServer(handler Handler) *Server` | `net/http/httptest` `newServer(handler): Server` | one pointer result, no `error` |
  | `func NewReplacer(oldnew ...string) *Replacer` | `strings` `newReplacer(vararg): Replacer` | one pointer result, no `error` |
  | `func NewFile(fd uintptr, name string) *File` | `os` `newFile(...): File?` | the doc says nil for an invalid fd (rule 3) |
  | `func MustCompile(str string) *Regexp` | `regexp` `mustCompile(str): Regexp` | one pointer result, no `error`, no `nil` in the doc (the name does not matter) |
  | `func Compile(expr string) (*Regexp, error)` | `regexp` `compile(expr): Regexp` | `(T, error)`, rule 0 |

  The signature decides, not the name (P-127, Q481): `regexp.MustCompile`, `text/template.Must`, `strings.NewReplacer`, `sync.NewCond` and `bufio.NewReader` are `T` and a `!!` on them is reported as unnecessary; the rule changed the stubs of `exec.Command`, `time.FixedZone`, `log.Default`, `sql.OpenDB` and similar, so an old `!!` on those is now a warning to remove.
- Go unsigned integers are the unsigned Kotlin types (P-07, Q155, [ADR-0009](adr/0009-go-binding-stubs.md) amendment): `uint` and `uint32` are `UInt`, `uint8` and `byte` are `UByte`, `uint16` is `UShort`, `uint64` and `uintptr` are `ULong`; `int32` is `Int` (converted at the call), `int8` / `int16` / `int64` are `Byte` / `Short` / `Long`. A `[]byte` is a `ByteArray` (signed bytes, P-166), not a `UByteArray` or `List<UByte>`. A constant of an unsigned type is an unsigned literal (`const val x: UByte = 255u`; beyond 32 bits a `UInt` constant is a `ULong`).
- An API that has no Kotlin form (`unsafe.Pointer`, complex numbers, more than three results, a struct written in place, a type-set constraint) is left out of the stub with a `// omitted: <reason>` comment, so reading the stub shows why a Go function is missing.
- **One declaration never costs the package (P-441).** A method with type parameters of its own (Go 1.27: `func (r *rand.Rand) N[Int intType](n Int) Int` of `math/rand/v2`) and a type parameter that a declaration does not have are `// omitted: <reason>` too. If a stub still holds a declaration that Kotlin rejects (a bug of the generator), the build leaves that declaration out, reads the rest and warns: `build/gokt/bindings/go/p.kt:12:1: warning: gokt-bind: left out: f: <Kotlin's message>`; code that uses it gets the unresolved reference at its own line. The check is the frontend run of the build itself, so a build with good stubs pays nothing; the file on disk keeps the text of the generator.
- **Transitive packages (P-19, Q156, [ADR-0025](adr/0025-go-generics-transitive-binding.md)).** The packages that the API of an imported package names are bound too, one level deep: with `import go.net.http.*`, `req.url` is a `url.URL` with `path`, `host`, `query()`, although `net/url` is not imported. A Go type two levels away that no bound package declares (`time.Time` of `net`) is an opaque class in its own package: it can be passed on, it has no members. `bind.transitive: false` in `gokt.yaml` (or `GOKT_BIND_TRANSITIVE=0`) switches the transitive binding off; `bind.extra: [crypto/x509]` binds a package that is two levels away completely (project layout, below).
- **Package names that differ from the import path (P-103, Q444).** The generated Go uses the package clause name, not the last path element: `import go.charm.land.bubbletea.v2.*` is written `tea.Model` (the import line stays `"charm.land/bubbletea/v2"`, which Go resolves to `tea`), `gopkg.in/yaml.v3` is `yaml.`, `github.com/charmbracelet/ultraviolet` is `uv.`. `gokt-bind` records the name (`pkgName` of a type reference, `name` of a package); the stubs carry it as `@GoName(pkgName = "tea")` only where it differs from what the path suggests (last element, a `/vN` element skipped), so stubs of ordinary packages are unchanged. An explicit alias is written only when two imports of one file would get the same qualifier (`rand` / `rand2`). E2E project `go_package_names`.
- **Defined Go func types in an implemented interface (P-104, Q445, Q448).** A class that implements a Go interface whose method names a defined type (`tea.Model`: `Init() Cmd`, `Update(Msg) (Model, Cmd)`, `type Cmd func() Msg`) keeps the Kotlin types in its member (`override fun init(): Cmd?`, the alias `Cmd` is `() -> Msg`) and gets the Go method with the type of the interface: `func (a *App) Init() tea.Cmd { return a.Init_() }`, `Update(msg tea.Msg) (tea.Model, tea.Cmd)`. Such a member is always written with a wrapper (the Kotlin member is its twin `Init_`, P-345). A result or `Pair` member typed `Cmd?` returns `null` for the nil Go func; a lambda is the command. A Go function that returns a pointer (`quit(): Msg?`) does not fit `Cmd = () -> Msg`: write `{ quit()!! }`. E2E project `go_package_names`.
  The stub of the defined type is nilable where Go may hold `nil` (P-154, Q448): `init(): Cmd?` and `update(p0: Msg): Pair<Model?, Cmd?>` are the signatures of `tea.Model`, so the override above is plain Kotlin (the IDE reports no error), and a non-null `override fun init(): Cmd` is still a valid override. A parameter or a field is `Cmd?` too. An element is not: `List<Cmd>` keeps non-null elements (`[]*T`, P-154). A Go variadic of a func, interface or pointer element takes `nil` (P-164, GK-026: bubbletea's `Batch` drops nil commands), so the stub is `vararg cmds: Cmd?` and `tea.batch(*cmds)` passes the `nil`s through; a `Cmd?` in a `List` is filtered out first (`listOfNotNull`, `batch(*list.toTypedArray())`). A call that returns `Cmd?` (`batch(a, b)`, `tea.Batch`, a method) needs `!!` or `?.` where a `Cmd` is required; `tea.tick(...)`, `progress.withWidth(30)` and the `CancelFunc` of `context.withCancel` are non-null (rule 0 of the nullability rules, P-160).
- **`is` / `as` on Go structs, named empty interfaces (P-105, Q446, Q447, ADR-0009 amendment).** Go code puts a struct into an interface value by value (`tea.KeyPressMsg`) or as a pointer; Kotlin holds a stub struct class as a pointer. `is T` / `as T` / `as? T` and a `when` branch `is T ->` on an `Any` or a named empty interface match **both** forms (`case tea.KeyPressMsg, *tea.KeyPressMsg:`), and the smart-cast `T` is the pointer or a pointer to a copy of the value. A named empty interface (`type Msg = uv.Event`, `type Event any`) is `Any?`: it takes any value and supports `is` / `when`; a class cannot list it as a supertype (just write the class). A Kotlin class sent to Go is still a pointer, so a Go `switch v.(type) { case Key: }` does not match it. E2E `go_value_structs`.
- **Go structs into empty interfaces (P-119, Q470, Q471, ADR-0009 amendment).** A stub struct class (a pointer in Kotlin) that goes to an `Any` / named empty interface parameter of a Go function, into a field or lambda result of such a type, or in a `listOf(...)` / `List<Key>` for a `[]Msg`, is sent as the **value** `*p`, so a Go `case Key:` matches it (a nullable one is the nil interface for null). A struct with a pointer-receiver method stays the pointer. A Kotlin class stays a pointer. A `Pair` whose list component needs another Go element type is a diagnostic. E2E `go_value_structs`.
- **Go structs wherever they become an `any` (P-270, ADR-0009 amendment).** The same holds for every Go `any`, not only a named empty interface: an element of a Go `...any` (`slog.Info("hello", slog.string("k", "v"))` is `slog.Info("hello", slog.String("k", "v"))`, so slog prints `k=v`, not `!BADKEY`; `fmt.println(attr)` prints `k=v`), a Kotlin `Any` / `Any?` parameter, `attr as Any`, a `val x: Any = attr`, an element of a `List<Any>` / `MutableList<Any>` / `Map<K, Any>` (`listOf<Any>(attr)` is `[]any{attr}`, so `info("m", *attrs.toTypedArray())` works), a `List<Attr>` used as a `List<Any>` and a spread `Array<Attr>` into `...any` (`rt.WidenStructList`), and the result of a `() -> Any`. A nullable struct is the value or the nil interface (`rt.StructValue[any](p)`). The variable itself stays the pointer (`a.key = "k3"` then `info("m", a)` logs `k3`); what goes into the `any` is a **copy**, as in Go: changing `a` afterwards does not change the struct already in the list. `as` / `is` / `when` read the value back as a pointer to a copy (P-105), and `contains` / `indexOf` of a `List<Any>` compare such a struct by its contents (`rt.Equals`; a struct that Go's `==` cannot compare, such as `slog.Attr`, by `reflect.DeepEqual`). A struct with a pointer-receiver method (`bytes.Buffer`, and `time.Time` through its `Unmarshal*` methods) stays the pointer, so `rows.scan(t)` still assigns `t` and `fmt.println(t)` prints the time as Go does; slog's text handler writes a `*time.Time` through `MarshalText` (`at=1970-01-01T00:00:00Z`, a `time.Time` value is `at=1970-01-01T00:00:00.000Z`; `slog.time("at", t)` gives the latter, Q668). Golden `go_struct_value_to_any`.
- **Typed Go constants (P-106, Q450, ADR-0009 amendment).** A constant of a basic type is a Kotlin `const val` (`MaxInt32`, `StatusOK`); a constant of a named Go type is read as the Go identifier, so Go keeps the type: `time.Millisecond`, `lipgloss.Center`, `tea.ModCtrl`, `import go.time.*` then `Second`, `Millisecond * 5`, `2 * Second`, `n * Second` (an `Int` or `Long` times a named integer type; that operator is an extension of the Go package, so a member import needs it too, `import go.time.Second` and `import go.time.times`, or use `import go.time.*`; the compile error names this, P-318), `d > Second`. A named Go float type (`lipgloss.Position`) has `Position(0.25)`, `toDouble()`, `+`, `-`, `* / ` by a number and the comparison; named integer flags (iota) combine with `or` / `and`. The constants keep their Go spelling (`Left`, not `left`). Golden `go_typed_consts`, e2e `go_package_names`. **Rune constants beyond a `Char` literal (P-182, GK-046).** A Go `rune` constant is a `Char` (`const val KeyEnter: Char = '\u000d'`); one that a Kotlin `Char` literal cannot write (above `'\uffff'`, a surrogate, a negative value) is a `val` that reads the Go constant, since a gokotlin `Char` is the Go `rune` (int32) and holds it: Bubble Tea's `KeyUp` (1114113, above `unicode.MaxRune`) is `tea.KeyUp`, so `KeyPressMsg().apply { code = KeyUp }` and `when (msg.code) { KeyUp -> ...; KeyDown -> ... }` work (an `if` / `else if` chain on `==`). Such a constant is not a Kotlin `const val`, so it cannot be an annotation argument or part of another `const val`. E2e `bubbletea_showcase`.

### Calling Go (S5-07)

A call of a stub is the Go call, with the results and the types that Kotlin has for them:

```kotlin
import go.os.*
import go.strconv.*
import go.strings.*

val n = atoi("42")                         // rt.Must(strconv.Atoi("42")): a Go error is a GoError exception
val r = atoiResult("x")                    // rt.ResultOf(strconv.Atoi("x")): a Result, nothing thrown
val (before, after, found) = cut("a=b", "=")   // before, after, found := strings.Cut("a=b", "=")
val (host, port) = splitHostPort(addr)     // host, port, _t1 := net.SplitHostPort(addr); rt.Check(_t1)
val b = Builder()                          // &strings.Builder{}
b.writeString("x")                         // rt.Must(b.WriteString("x"))
```

- **Errors.** The `error` that a Go function returns last is thrown as a `GoError` (`e.message` is its text, `e.err` the Go error itself); the `fResult` twin returns it in a `Result` instead. `errors.Is(e, target)` and `errors.As` work on the original: `` `is`(e, os.errNotExist) `` is `errors.Is`. **`==` of Go errors is Go's `==` of the errors (P-388, Q776):** a sentinel such as `eof` is a `GoError?` and `e.err` the Go error itself (an `Any`), and `e.err == eof`, `eof == e.err`, `e.err != eof`, `e.err.equals(eof)`, `eof!!.equals(e.err)`, `when (e.err) { eof -> ... }`, `e.err in listOf<Any?>(eof)` compare the two as Go's `err == io.EOF` does (also `e == eof`, two `GoError`s): the identity of the error value, not `errors.Is` (a wrapped `*fs.PathError` is not `== errNotExist`; `` `is`(e, errNotExist) `` looks through it). A Kotlin exception is never equal to a Go error. Golden `go_error_sentinel_equality`. A Kotlin exception that a Kotlin class returned through Go (S5-08) is thrown again as it is. The KDoc of a stub whose Go result is a tuple with an error starts with that result, `Go: (int, []byte, error); a non-nil error is thrown as GoError` (P-168, GK-033), so the error that is thrown is visible in the stub.
- **A Go error given to a Go `any` is the Go error (P-404, Q797).** A `GoError` that goes into a Go parameter of type `any` (an element of fmt's `...any`, `log.Printf`, `slog`'s args, `json.Marshal`) is the Go error it wraps, as for a parameter of type `error`: `sprintf("read: %v", eof)` is `read: EOF` (not `read: GoError: EOF`), `errorf("truncated: %w", errUnexpectedEOF)` wraps `io.ErrUnexpectedEOF` itself (its text has no `GoError: `, `errors.Unwrap` gives the sentinel, Go code may compare it with `==`), `sprintf("%T", e)` is the Go type (`*errors.errorString`), `fmt.println(e)` prints `EOF`. The rule looks at the static type of the argument: a `GoError` / `GoError?` (also a smart cast to it) is `rt.ErrorOf(e)` (a Go error read straight from Go, `eof`, is passed as `io.EOF`); a `Throwable` / `Exception` (nullable or not, as in `catch (e: Exception) { fmt.println(e) }`) may hold a GoError and is `rt.ErrorOfThrowable(e)`: the Go error inside a GoError, the exception itself otherwise. Any other Kotlin exception is a Go `error` of its own whose text is Kotlin's `toString`, `sprintf("%v", Broken("disk gone"))` is `Broken: disk gone`, and `%w` wraps that object. `null` stays Go's `nil`. **An `Any` that holds a GoError stays the Kotlin object** (a type parameter, a `GoError` inside a collection (`listOf(e)`) or a spread array too), but the object is a Go error whose `Error()` is the Go text (P-413, Q1015): `val s: Any = e; sprintf("%v", s)` is `EOF` too (`%s`, `%q` the same; `%T` is `*rt.GoErrorBase`, and `%w` needs a static `error` for `go vet`). Kotlin's own text is unchanged: `println(e)`, `"$e"`, `e.toString()`, `Exception(e).message`, `Result.failure` text, `stackTraceToString()` and the uncaught-exception report print `GoError: EOF` (`rt.ThrowableText`); `e.message` is `EOF`. Goldens `go_error_into_any`, `go_error_any_format`.
- **Interface values to Go classes (P-322).** What a Go function, field or method hands out as an interface (`token.claims` is a `Claims?`, a Go `error` the `GoError` whose `e.err` is the Go value, an `any` an `Any?`) is cast to the concrete Go type as in Go: `token.claims as MapClaims` is `token.Claims.(jwt.MapClaims)` with Kotlin's `ClassCastException`, `if (c is MapClaims) c["sub"]` narrows, `(e.err as? PathError)?.path` reads the path of an `*fs.PathError`, `when (x) { is MapFS -> ...; is ReadFileFS -> ... }` tests in order. Struct, defined map / slice / basic types and Go interfaces are targets, generic Go types are not; a `GoError` itself is never a Go type (test `e.err`). See *Casts to a Go class* in Casts (S3-08).
- **Data that comes with `io.EOF` (P-341, Q798, [ADR-0054](adr/0054-go-read-data-with-eof.md)).** A few Go methods may return data and an error from the same call: `Read` (io.Reader: `gzip.Reader` returns `(11, io.EOF)` from its first `Read` of a small member, `iotest.DataErrReader` hands the final error over with the final data), `ReadAt` (io.ReaderAt: fewer bytes than asked at the end of the input), and `ReadString` / `ReadBytes` / `ReadSlice` of `bufio.Reader` and `bytes.Buffer` (the last line without its delimiter). For these, when the call returned data (a count above 0, a non-empty string or array) and the error is `io.EOF` itself, Kotlin gets the data and the `io.EOF` is thrown by the next call, which returns nothing else (the io.Reader contract: "The next Read should return 0, EOF"). So the usual loop sees every byte, as a Go loop that uses `n` before it looks at `err` does:

  ```kotlin
  val out = StringBuilder()
  val buf = ByteArray(4096)
  try {
      while (true) {
          val n = r.read(buf)                      // rt.Must(rt.EOFLater(r.Read(rt.Bytes(buf))))
          out.append(buf.decodeToString(0, n))
      }
  } catch (e: GoError) {
      if (e != eof) throw e                        // the call after the last data throws io.EOF
  }
  ```

  The rule holds for these methods on any receiver (a Go interface such as `io.Reader`, a struct such as `*gzip.Reader` or `*os.File`, a promoted method), in every form: the throwing call, the `fResult` twin (`zr.readResult(buf)` is a success with the count, the next one the failure), a `try` compiled as an error check (`n, err := rt.EOFLater(r.Read(buf))`), a call whose value is not read. It does not change: an error other than `io.EOF` (thrown even when data came with it; the data of that call is in the buffer but its count is not seen, Q800), `Write` (a short write is a failure), `bufio.Reader.peek(n)` (fewer bytes come with the error that explains why), package functions (`io.readFull`, `io.copyN`, `crypto/rand.read`: a short result is reported by its error), and every other `(T, error)` function, which stays value or error. `io.readAll(r)` and `io.copy(w, r)` read to `io.EOF` inside Go and were never affected. Golden `go_read_n_with_error`.
- **A Go package as a qualifier (P-295, GK-028, [ADR-0051](adr/0051-go-package-qualifier.md)).** `import go.crypto.sha256` makes `sha256` name the package, as in Go: its functions, variables and constants are `sha256.new()`, `sha256.sum256(data)`, `sha256.Size`, `crand.reader`, and the Go is the package's own call (`sha256.New()`, `json.Marshal(v)`), with no object and no extra declaration. So clashing names read side by side: `import go.encoding.json` and `import go.gopkg.in.yaml.v3 as yaml`, then `json.marshal(a)` and `yaml.marshal(b)`; a member import of the same name may stand next to them (`import go.encoding.xml.marshal`). An alias (`import go.encoding.json as js`) changes only the Kotlin name; Go writes an import alias only when two packages of one file have the same Go name (`math/rand` and `crypto/rand` as `rand` / `rand2`). The qualifier name is the last name of the import (`v3` for `go.gopkg.in.yaml.v3`): give an alias for the Go package name. Two qualifiers of one name are Kotlin's `Conflicting import`, with the hint `import one with an alias, import go.crypto.rand as <name>`. The forms of before keep working (`import go.crypto.sha256.*`, `import go.crypto.sha256.new`).
  What a qualifier is not:
  - **no value**: `val p = sha256`, `listOf(sha256)`, `with(sha256) { }`, `sha256::class`, `sha256.toString()` and a parameter of its type are errors (`unsupported: the Go package crypto/sha256 used as a value ...`); Go has no package value;
  - **no types**: `json.Decoder` is an unresolved reference with the hint `a type is imported by name: import go.encoding.json.Decoder`;
  - **no qualifier** for a package with types only (`import go.hash`, `import go.encoding`), whose import stays the P-165 error `Go packages are imported with .* or by member: import go.hash.* or import go.hash.<member>` (the unresolved uses of `hash` in the file are not reported as well), nor where it would clash with a declaration of the package above it (a Go package `p` with a function `Sub` and a package `p/sub`), nor for a package whose last name is `go`;
  - a callable reference through the qualifier (`sha256::new`) is what a reference to a Go function is: a lambda, `func() hash.Hash { return sha256.New() }` (P-661).

  The stubs carry it: the package's file ends with an object `` `package` `` that repeats its functions, variables and constants, and `go/crypto/sha256@qualifier.kt` holds ``typealias sha256 = go.crypto.sha256.`package` `` in the package above (IntelliJ completes `sha256.` from it). Goldens `go_package_qualifier`, `go_package_qualifier_unsupported`, `go_package_import_qualifier`, `go_package_import_formatting`.

  **Generated on demand (P-303).** Only a package that a source of the build (its sources, tests, `path:` libraries) imports as a qualifier gets the object and the `@qualifier.kt` file: an `import go.<path>` without `.*`, with or without an alias, in any form of the directive (backticks, several lines, a `;`), whose names are the Kotlin package of the Go package it binds. `import go.crypto.sha256.new` and `import go.crypto.sha256.*` bind `crypto/sha256` without its qualifier, so a project that never writes a package import pays nothing for the form (stubs and build time as before P-295). Consequences: `sha256` is no qualifier through a star import of the package above alone (`import go.crypto.*`, then `sha256.new()` is an unresolved reference): import it (`import go.crypto.sha256`). Adding or removing a qualifier import changes the stubs, so the next `gokt build` writes them again (the build was not up to date anyway: a source changed); in the IDE the import resolves after that build or `gokt bind` / `goktStubs` / `goktSync` (`docs/ide.md`). `build/gokt/bindings/qualifiers.txt` lists the packages the stubs were written for as a qualifier; `gokt doctor` reports an `import go.crypto.sha256` without them as stale stubs (`no stub for go.crypto.sha256 (as a qualifier)`).
- **A dropped error (P-291, spec 08 X8).** An `fResult` twin whose `Result` nobody reads is the Go call with its results dropped: `f.closeResult()` as a statement is `_ = f.Close()`, `readFileResult(p)` is `_, _ = os.ReadFile(p)`. So is a Go call alone in `try { c.close() } catch (_: Throwable) {}` (`_ = c.Close()`). In a `finally` the call is deferred as it is, `defer rows.Close()`, `defer tx.Rollback()`, `defer os.RemoveAll(dir)`, when Go may evaluate its receiver and arguments at the `defer`: a `val` or a parameter that the `try` does not store into, a constant; a method with a pointer receiver on a Go struct, or a method of a Go interface on a local `val` that holds `x!!` or a value that the binding declares non-null and checks (`val body = resp.body`, `rt.NonNil`, P-463). A nil interface would panic at the `defer`, so a parameter and a result that is trusted without a check (P-320, `net.pipe()`) keep the func literal. Anything else (a `var`, a field, a computed argument) is the func literal `defer func() { _ = f.Close() }()`. A panic inside the Go method (not its `error`) goes on in every form, as in Go (golden `readable_go_polish`).
- **`fResult` on a Go interface (P-26, Q157, P-441).** A method of a Go interface that can fail has its twin as an extension function of the interface, so its name is imported (`import go.net.closeResult`, or `import go.net.*`): `conn.closeResult()` of a `net.Conn` is `rt.ResultErr(conn.Close())`, `reader.readResult(buf)` is `rt.ResultOf(...)` (goldens `go_iface_result`, `go_iface_result_twins`), and as a statement the plain Go call with its results dropped, as for the twin of a struct. An unresolved `conn.closeResult()` names the missing import in its message. An interface has the twin of a method that it inherits from an interface of another package in its own package too (`go.net.closeResult` for `net.Conn`, `go.io.closeResult` for any `io.Closer`; both imports together are no ambiguity); inside one package it is the twin of the super-interface. A Kotlin class that implements the interface implements the plain method (`close`); it cannot and need not override the twin, and any exception that the member throws is the failure of the `Result` (not only a `GoError`), as a Go caller gets it. The twin of a generic interface, and one whose value needs a conversion that `rt.ResultOf` does not have, is an inline function around the plain method and holds a `GoError` only.
- **Several results** are a `Pair` / `Triple`; `val (a, b) = f()` assigns the results to the variables directly, no tuple is made. Not for a call whose results need a conversion (below).
- **Structs.** A Go struct is a class that Kotlin holds as a pointer. A Go function that takes or returns one by value gets a copy (`p.add(q)` is `p.Add(*q)`, a result is a pointer to a fresh copy); a struct that a field holds by value is the field itself (`r.min.x = 1` is `r.Min.X = 1`); `copy()` is a Go struct copy. **Defined map and slice types (P-158, GK-019).** A named Go map or slice type with methods that Kotlin calls (`http.Header`, `url.Values`, moby's `client.Filters`, `sort.StringSlice`) is a class that Kotlin holds as the Go value itself; its constructor `Header()` is `make(http.Header)` (the zero value of a map type is nil, and a write to it panics), `StringSlice()` is the empty `sort.StringSlice{}`. The value has its methods (`h.set(k, v)`, `h.get(k)`) and goes where Go expects the type (`req.header = Header()`). Building one from a Kotlin `Map` / `List` (the Go conversion `http.Header(m)`) is not supported (Q504). Golden `go_named_map_slice`.
  **Map and index operations on them (P-316, RW-01).** Such a map type (`jwt.MapClaims`, `type MapClaims map[string]any`) is also read, written and walked like a map, in place on the Go map: `c["user_id"] = 1L` is `c["user_id"] = int64(1)`, `c["sub"]` is Go's `c["sub"]` (`V?`: null for a missing key; for a value type such as `Int` the box of `rt.Lookup`, so `c["n"] ?: 0` works), `"sub" in c` / `containsKey`, `c.remove(k)` is `delete(c, k)` (it returns nothing: read `c[k]` first for the old value), `clear()`, `size` is `len(c)`, `isEmpty()`, `keys` / `values` (new copies; `c.keys.sorted()` for a fixed order), and `for ((k, v) in c)` / `for (k in c.keys)` are Go's `range` over the map (in Go's unspecified order). A defined slice type the same way by index: `s[i]`, `s[i] = v`, `size`, `isEmpty()`, `for (e in s)` (no `add`: Go's `append` makes a new slice). A member is there only where its name is free: a Go method of the type keeps its name, so `http.Header` and `url.Values` keep Go's `get(k)` / `set(k, v)` (the first value, a single value) and have no `h[k]`, and `Header.values(k)` is Go's `Values`. The members come only for a type that is not generic and whose keys and values Kotlin holds as Go does (not `map[string]int32`, `[]byte`, a map of struct values). The value is no Kotlin `Map` / `List`: it is not passed where one is expected and has no `filter`, `map`, `forEach` (walk it with `for`, or copy `keys` / `values`); `iterator()` exists only for the `for` loop. A value that Go hands out as an interface (jwt's `token.Claims`, a `jwt.Claims`) cannot be cast to the map type yet: `token.claims as MapClaims` is reported (Q787). Golden `go_defined_map_type`, e2e `go_map_claims`.
- **Bytes (P-166, GK-036).** `[]byte` is `ByteArray` in every position of a stub (parameter, result, `fResult` twin, field, package variable, function value, `[][]byte` as `List<ByteArray>`, `iter.Seq[[]byte]` as `Sequence<ByteArray>`), the same Go slice `[]int8` that Kotlin's `ByteArray` is, so nothing is copied: `json.unmarshal(line.toByteArray(), v)`, `w.write(s.toByteArray())` (both `[]byte(s)` in Go), `String(json.marshal(x))` and `json.marshal(x).decodeToString()` work as on the JVM: the text of the `[]byte` a Go call returns is `string(rt.ValidUTF8(b))` (P-291, P-403), of any other `ByteArray` `rt.DecodeToString(b)` (one conversion each; malformed UTF-8 is replaced by U+FFFD as on the JVM, one per maximal malformed subpart (`rt.ValidUTF8`, P-403; `FF FF` is two, a truncated `E2 82` one; valid text is returned without a copy), golden `decode_to_string_malformed`). `b.toGoString()`, `b.toGoString(from, to)` and `b.toGoString(from)` are Go's `string(b)` instead: the bytes as they are, malformed UTF-8 kept, no scan (for code ported from Go that relies on it; golden `bytes_to_go_string`). Go reads and writes the array itself: `val buf = ByteArray(512); val n = r.read(buf)` fills `buf`, and a field `m.body` is a view of the Go field (`rt.Int8s(m.Body)`). `for (b in bytes)` is `for _, b := range bytes`. `"text".toByteArray()` is the same as `encodeToByteArray()` (UTF-8, a copy). The `List<Byte>` helpers stay: `s.bytes()` (a `List<Byte>`), `list.decodeToString()`, `bytes.asList()` (the same memory) and `list.toByteArray()` (a copy). A `Charset` argument is not there (Q496). **Migration** from `List<Byte>` (before P-166): pass `s.toByteArray()` where `s.bytes()` went to Go and `buf` where `buf.asList()` did, declare `ByteArray` where a variable, a parameter or an override (`override fun write(p: ByteArray): Int`) said `List<Byte>`, and call `asList()` on a result that you use as a list; the compiler reports each place as a type mismatch ([ADR-0009](adr/0009-go-binding-stubs.md), P-166 amendment).
- **A `[]byte` as text (P-481).** A Go `[]byte` in an `Any`, a list or a `Pair` prints as the `List<UByte>` it stands for, unsigned: `println(listOf<UByte>(200u))` is `[200]` (was `[-56]`). A ByteArray in an `Any` is the same Go type, so its text there is unsigned too (`[1, 200]`; the JVM prints `[B@...`). A `List<UByte>` and a `List<Byte>` of the same bits are not equal.
- **A ByteArray as `any` (P-235, GK-073).** Where a ByteArray becomes an `any`, Go sees the `[]byte` view of the same memory, not Kotlin's `[]int8`. That covers a value of type `Any` / `Any?`, an argument of a Go `any` / `...any` parameter, `bytes as Any`, an element of a `MutableList<Any>`, and a `() -> Any` result. So `sprintf("%T", b)` is `[]uint8`, `json.marshal(bytes)` is `"eA=="` (base64), `tx.exec("INSERT ... VALUES (?)", bytes)` stores a BLOB, and `json.marshal(listOf(a, b))` / `json.marshal(mapOf("k" to bytes))` write base64 strings. A null `ByteArray?` is `null` (the nil interface) there. `ptr(bytes)` of a `var bytes = ByteArray(0)` is the `*[]byte` of the variable: `rows.scan(ptr(bytes))` and `json.unmarshal(data, ptr(bytes))` assign it. The way back works too. `a is ByteArray`, `a as ByteArray`, `a as? ByteArray`, a `when` branch `is ByteArray` and an unchecked `a as T` read a Go `[]byte` in an `Any` (a BLOB scanned into an `Any?`, a value of a `Map<String, Any?>` that Go filled) as the ByteArray, without a copy. `println(a)` and `a == bytes` behave as for the array itself. **A ByteArray property of a class with struct tags is a `[]byte` field (P-419, the Q588 guard).** In a class that has struct tags (`@GoTags` on it, a preset, or a tag annotation on a non-private property), the field of a public `ByteArray` / `ByteArray?` property with default accessors (constructor or body, `val` or `var`, also of a generic class) is Go's `[]byte`, so `encoding/json` reads and writes base64 as for Go: `@GoTags("json") class Msg(val body: ByteArray)` is ``Body []byte `json:"body"` ``, `json.marshal(Msg("x".toByteArray()))` is `{"body":"eA=="}` and `json.unmarshal` of it fills `body` back; a `null` ByteArray? is `null`. Kotlin still sees a ByteArray: a read is the `[]int8` view of the field (`rt.Int8s(m.Body)`), a store the `[]byte` view of the value (`m.Body = rt.Bytes(b)`), so `m.body[0] = 65` writes the field and nothing is copied; `ptr(m.body)` is `rt.Int8sPtr(&m.Body)` (given to Go's `any`: `&m.Body`). The constructor and every function keep their `[]int8` parameters (`NewMsg(body []int8)`); a Go consumer of an exported class sees the field as `[]byte`. Every other ByteArray field stays `[]int8`: a class without tags (Go's `encoding/json` writes `{"Body":[120]}` there), a private property, an open class (its properties are methods), an override, a custom accessor, `lateinit`, a value class. Goldens `bytearray_json_field`, `bytearray_json_field_export`. **Not converted (Q588):** a ByteArray inside another value that Go reads by reflection: a `MutableList<ByteArray>`, an `Array<ByteArray>`, a nested list, a property of a class without tags, or a value of a type parameter `T` inside a generic function. For JSON, give such a class a tag, or give the value the type `String` (for example base64 via `go.encoding.base64`) or pass the ByteArray itself. ([ADR-0009](adr/0009-go-binding-stubs.md), P-235 amendment.)
- **Byte ranges without a copy (P-312, [ADR-0053](adr/0053-bytearray-view.md)).** `b.view(from, to)` and `b.view(from)` are a `ByteArray` over the **same memory**, Go's `b[from:to:to]` (not Kotlin: `copyOfRange` stays the copy). Use them where Go code is written around `b[i:j]`: `r.read(buf.view(keep))` fills the array behind the kept bytes, `bytes.equal(key, buf.view(a, c))` compares a range, `strconv.appendInt(...)`, `utf8.decodeRune(b.view(i))`. A write through the view is seen in the array and the other way round, like `asList()`. The capacity ends at `to`, so a Go `append` to a view allocates instead of overwriting the array behind it. Kotlin's `b.decodeToString(startIndex, endIndex)` and `decodeToString(startIndex)` are `string(rt.ValidUTF8(rt.Bytes(b[from:to])))`, one conversion and no copy of the range first; a map read `m[b.decodeToString(a, c)]` of a map of class values is Go's allocation-free `m[string(...)]`. A range outside the array is a Go slice-bounds panic (`IndexOutOfBoundsException`); `throwOnInvalidSequence` is not offered. Golden `bytearray_view`.
- **Read-only conversions and a byte buffer (P-333, MK-01, MK-02, [ADR-0053](adr/0053-bytearray-view.md) amendment).** `b.unsafeString()` and `b.unsafeString(from, to)` are the bytes as a `String` **without a copy** (Go's `unsafe.String`); `s.unsafeBytes()` is the bytes of a string as a `ByteArray` without a copy (`unsafe.Slice(unsafe.StringData(s), len(s))`, an empty string gives an empty array). Not Kotlin, and named to sound unsafe: the string shares the array, so a write to the array after `unsafeString()` changes a string (Go forbids it: map keys, `==` and hashes then break), and the array of `unsafeBytes()` is the read-only memory of the string, so **never write to it** (a literal's bytes lie in read-only data: a crash). Use them only on bytes that are not written again; `decodeToString()` / `encodeToByteArray()` are the copies, and `m[b.decodeToString(a, c)]` needs no copy. `ByteBuilder` (`ByteBuilder()`, `ByteBuilder(capacity)`; not Kotlin) is a growable byte buffer, the Go `*rt.ByteBuilder` over one `[]int8` and `append`: `append(Byte)`, `append(ByteArray)`, `append(ByteArray, from, to)`, `append(String)` (UTF-8), `length`, `clear()` (keeps the capacity), `bytes()` (a view of the buffer, capacity ending at `length`: a later `append` may move the buffer, `clear()` lets the next appends overwrite what the view shows) and `toByteArray()` (a copy). A `ByteBuilder?` is nullable as any class is (P-365): `null` is `nil`, a null check smart-casts it, `?:` and `?.` work (`buf ?: ByteBuilder().also { buf = it }`). The appends are statements (no chaining, Q63). Goldens `bytes_unsafe_string`, `byte_builder`.
- **Integers.** `uint32`, `uintptr` and `int32` have no Kotlin type of their own width and are converted at the call (`uint32(x)`, `int32(x)`; a `uint32` result is `uint(f())`); the others are the same Go type on both sides (`uint64` is `ULong`, no conversion), so a value above the signed range keeps its value (`crc32.ChecksumIEEE(b)` is a `UInt`, `bits.Add64(ULong.MAX_VALUE, 2uL, 0uL)` is `(1, 1)`).
- **Slices of those integers, maps of structs, generic aliases (P-429).** A Go `[]uint32` is a `List<UInt>` (`[]int32` a `List<Int>`, `[]uintptr` a `List<ULong>`): a result is a copy widened element by element (`rt.ConvertNums[uint](p.Uids())`), a parameter a copy narrowed back (`rt.ConvertNums[uint32](xs)`, a value above the range is truncated as for a scalar `UInt` into a `uint32`); the Go slice is never shared, so a write in Go is not seen by the Kotlin list. `[]byte` stays a `ByteArray`, and `[]uint16` / `[]uint64` are `List<UShort>` / `List<ULong>` as they are the same Go types. A `map[K]Struct` (structs by value, `disk.IOCounters()`) is a `Map<K, Struct>` of pointers like a `[]Struct` is a list of them: `rt.PtrValues` for a result, `rt.DerefValues` for a parameter (a copy each); a field of that type is the Go map itself (P-452, below). An instance of a generic alias (`state.Signal[int]` of `type Signal[T any] = signals.Signal[T]`) is converted as its target with the same type arguments, so `state.newSignal(3)` is callable.
- **Generic Go functions and types (P-19, P-26, Q157, Q159).** `onceValue { 42 }!!` is `sync.OnceValue[int](...)`, `or("", "x")` is `cmp.Or[string](...)`, `Pointer<String>()` is `&atomic.Pointer[string]{}` with `load()` / `store()` / `swap()` on `String?`. A **class** as a type argument is written the way the Go signature uses the type parameter, with no conversion (golden `go_generics_struct`, `go_generics_slices`): where it appears only as `*T` the argument is the struct (`Pointer<Config>()` is `&atomic.Pointer[Config]{}`, and Kotlin's `Config?` is the `*Config` that `Load` returns); where it appears bare the argument is the pointer (`sortFunc(people) { a, b -> ... }` is `slices.SortFunc[[]*Person, *Person]`, a `List<Person>` is a `[]*Person`); where it appears both ways (`weak.Make(ptr *T) Pointer[T]`) the call is reported (golden `go_generics_mixed`). A constraint with a core type is the Kotlin type: `S ~[]E` is `List<E>`, `M ~map[K]V` is `Map<K, V>`, so `sort(list)`, `index(list, x)`, `indexFunc(list) { ... }`, `max(list)` work; `cmp.Ordered` is `Comparable<T>`. Any other type set (`~int | ~string`) stays out of the stubs. A Go iterator (`iter.Seq[V]`) is an external class with `invoke`, and the functions that take or return one (`slices.values`, `maps.keys`) are reported: converting it to a `Sequence` is not done yet.
- **Several results with conversions** (`val (hi, lo) = bits.mul32(a, b)`, `uint32` results) and `[][]byte` (`List<ByteArray>`) convert (P-19, Q160). A Go `error` value read twice is equal to itself (`io.eof == io.eof`, Q162; `===` is reported, see below).
- **Arrays (P-47, Q160).** A Go array `[N]byte` is a `ByteArray` (P-166) and an array of another primitive that needs no conversion (`[4]int64`, `[2]float64`, `[2]string`) a `List<T>`: a result is a copy (`sha256.sum256(data)` is `func() []int8 { _t1 := sha256.Sum256(b); return rt.Int8s(_t1[:]) }()`, the array is bound to a temporary because a result is not addressable), a parameter is the Go conversion `[N]byte(list)` (`netip.addrFrom4(byteArrayOf(10, 0, 0, 1))`). A list shorter than N panics (Go's slice-to-array conversion), a longer one is cut. Arrays of anything else (`[4]int32`, `[2]uint32`, arrays of pointers, structs, arrays) stay `Array<T>` in the stub and a call that needs one is reported. Golden `go_arrays`.
- **Function values with two or three results, or a `[]byte` result (P-47).** `func() (int, string)` is `() -> Pair<Int, String>` (a `Triple` for three): the wrapper of a lambda returns the values of the pair, and a function read from Go builds the pair (`sync.onceValues<Int, String> { Pair(42, "x") }`); a `[]byte` parameter or result is a `ByteArray` (`regexp.replaceAllFunc(src) { word -> word.reversedArray() }`). An `error` among the results of an unnamed func type is a `GoError?` value of the pair; a named func type with the results `(T, error)` is `(...) -> T` and the error is thrown (P-314, see *Func types with the results `(T, error)`*). Golden `go_func_values`.
- **The `fResult` twin of several converted results (P-47).** `r.readLineResult()` (`ReadLine` is `([]byte, bool, error)`) is the `Result<Pair<ByteArray, Boolean>>`: the values are converted one by one as in the throwing form and `rt.ResultFailureOf` holds the `error`. Golden `go_result_tuple`.
- **Optional numbers: pointers to numbers in fields and results (P-442, MQ-010, MQ-014, MQ-015).** A Go field, package variable or result that is a pointer to a number is the nullable Kotlin number; setting it takes the address of a new variable, `null` is `nil`, a read is null for `nil`:
  - `*int`, `*uint16`, `*uint8`, `*int64`, `*bool`, `*string`, `*float32` and pointers to a named Go type whose Kotlin class is the Go value (`*time.Duration` is `Duration?`, `*slog.Level`, a named slice or map type with methods) are the same Go type on both sides, no conversion: `p.timeout = 5 * Second` is `p.Timeout = rt.Ptr(time.Second * 5)`, `fs.duration("every", 1.seconds, "")` is the `*time.Duration` that `parse` writes through later, as for `fs.int`, and `u = u.add("k", "v")!!` of `func (u *UserProperties) Add(k, v string) *UserProperties` works. As a parameter they follow the rule of `*int`: a `var` goes by its address (`fs.durationVar(limit, "limit", limit, "")` is `fs.DurationVar(&limit, ...)`).
  - `*uint32`, `*int32`, `*uintptr` are `UInt?`, `Int?`, `ULong?`, whose Go types are wider (`uint`, `int`, `uint64`), so the number is copied: `p.expiry = 60u` is `p.Expiry = rt.Ptr(uint32(60))`, a nullable variable `rt.ConvertPtr[uint32](x)`, a read `rt.ConvertPtr[uint](p.Expiry)` and `p.expiry != null` just `p.Expiry != nil`. A value above the range is truncated, as for a scalar. The Kotlin value is a snapshot: what Go writes through its pointer later is seen by the next read of the field, not by a value read before (a result has no next read). Their `fResult` twin on a function or a struct is reported.
  - As a **parameter** those three stay reported (P-47, golden `go_unsupported_pointer`): `atomic.addInt32(addr, delta)` takes the address of a variable that Go writes, a write into the copy would be lost. Use the typed values of `sync/atomic` (`atomic.Int32`, `Int64`, ..., a struct with `add` / `load` / `store`) or a Go struct that holds the number.

  A field or variable whose type has no conversion in either direction (`[2][2]uint32`, `map[string]uint32`, a pointer to a map type that is a Kotlin `Map`) is not a property of the stub any more but a comment, `// omitted: field Grid: <reason>`. Golden `go_flag_duration`, e2e `go_optional_numbers`.
- **A type held by value of a package that is not bound (P-47).** `os.FileInfo.modTime()` is a `time.Time` by value: `time` is bound transitively (P-19), so `info.modTime().year()` works (golden `go_opaque_value`) and `bind.extra` is only needed for a package two levels away. The residual case, a type by value that no bound package declares, is reported with the type and the advice to bind its package (`bind.extra: [pkg]` in `gokt.yaml`); for a type of an internal package or one that is not exported the message says that instead, since binding cannot help (P-660).
- **`===` of a Go `error` (P-47, Q162, by design).** A Go error value is wrapped on every read (`rt.WrapError`), so there is no reference identity to compare: `===` on a `GoError?` is reported (golden `go_error_identity_ref`) instead of being false, and `==` compares the errors (`io.eof == io.eof` is true, `GoErrorBase.Equals`).
- **A Go class where a Go interface is expected (P-540, [ADR-0066](adr/0066-structural-go-interfaces-in-stubs.md)).** A class of one Go package is a subtype of every bound Go interface whose methods it has, as in Go, also when neither package imports the other: with `fun read(r: go.compress.flate.Reader)`, `read(newBufferString("abc"))` is `Read(bytes.NewBufferString("abc"))`. A null pointer passed as `Reader?` is `null`. `b as Reader`, `b as? Reader` and `b is Reader` of a Go class are decided at compile time: the value itself when Go agrees, else an error that names the method (`bytes.Buffer does not implement io.Seeker: the method Seek is missing`, or `its method UnmarshalText has a pointer receiver`: Kotlin holds a defined type that is no struct as the value). An impossible `is` is the frontend's error `Check for instance is always 'false'`. Two Go interfaces with the same methods are two types: go from one to the other with `as`. An interface extends one of another package when it has all its methods and more, with the same Kotlin types. Golden `go_class_as_go_iface`, `go_class_as_go_iface_unsupported`, e2e `go_structural_interfaces`.
- **Named Go integer types (P-64).** A value of `os.FileMode`, `time.Duration`, `syscall.Signal` (a named type whose underlying type is an integer) is made from a number by a call that looks like a constructor, which is the Go conversion: `FileMode(0b110100100)` is `fs.FileMode(420)`, `Duration(5L)` is `time.Duration(5)` (an `Int` or a `Long`). Kotlin has no octal literal; a file mode is written `FileMode("644".toInt(8))`, which folds to the Go constant `fs.FileMode(0o644)` (P-181, [ADR-0049](adr/0049-readable-file-modes.md)), and any `FileMode` literal from 1 to `0o777` prints in octal (`FileMode(0b110_100_100)` and `FileMode(420)` are `fs.FileMode(0o644)` too). `x.toInt()` / `x.toLong()` read the number back (`int(x)`, `int64(x)`). Between values of the type `+` and `-` are Go's, and `*` / `/` take a number: `Second * 30` is `time.Second * 30`, `Millisecond * n` with a variable is `time.Millisecond * time.Duration(n)` (Go does not multiply a `Duration` by an `int`). Comparison (`d > Second`, `<`, `<=`, `>=`) and the bit operations of the same type (`mode or ModeDir`, `and`, `xor`, `inv()`, `shl` / `shr` with an `Int` count; P-74) are the plain Go operators. Not there: a conversion between two named types. A Go method of the same name as one of these members keeps its name and the member is left out. Golden `go_named_int`, `go_named_int_ops`. **`==` and `!=` (P-78)** of two values of one named integer type are the Go operators (`mode.perm() == FileMode(493)`, `d != Second`, and `when (d) { Second -> ... }`). Golden `go_named_int_ops`.
- **Named Go string and bool types (P-571).** `HTML("<b>x</b>")` is `template.HTML("<b>x</b>")` and `On(true)` is `level.On(true)`, from a constant or a value. `x.toPlainString()` is the text itself (`string(x)`), `x.toBoolean()` the Boolean (`bool(x)`). `toPlainString()` ignores a `String()` method, which `toString()` calls: for `type Tag string` with `func (t Tag) String() string { return "#" + string(t) }`, `Tag("a").toString()` is `#a` and `Tag("a").toPlainString()` is `a`. A Go method with one of these names keeps it, and the member is left out. As keys, `mapOf(Name("a") to 1, Name("a") to 2)` has one entry, as in Kotlin.
- **The text of a named Go number, string or bool (P-571).** A string template, `+`, `toString()`, `println`, `joinToString` and `StringBuilder.append` give one text: the `String()` of the type when it has one, else the value: `"$name"` is `string(name)`, `"$mode"` is `strconv.Itoa(int(mode))`, a float type prints like a `Double` (`2.0`; `println` printed `2` before). A type with an `Error()` method and no `String()` prints that. Golden `go_defined_text`, e2e `go_defined_scalars`.
- **Writing slice and function fields (P-65).** `cmd.env = list` stores the slice (`cmd.Env = *list`); the list and the field hold the same elements from then on but not the same length, so an `add` to the list after the assignment is not seen by the field (assign when the list is finished; a `List` from `+` is `toMutableList()` first, the field is a `MutableList`). A lambda is assigned to a function field or passed to a function parameter whose Go type has an `error` result, an `error` parameter or a `[]byte` parameter: `client.checkRedirect = { req, via -> errUseLastResponse }` is a Go function literal that converts the arguments and the result (`rt.ErrorOf(f(req, via))`); `null` is `nil`. Golden `go_field_writes`.
  **A lambda written at the place is Go's function literal itself (P-287)** when the conversions are only `error`s (parameters, and a single `error` result): `walkDir(fsys, ".") { path, d, err -> ... }` is `fs.WalkDir(fsys, ".", func(path string, d fs.DirEntry, err error) error { ... })`, `client.checkRedirect = { req, via -> ... }` is `func(req *http.Request, via []*http.Request) error { ... }`, `cmd.cancel = { ... }` (`exec.Cmd.Cancel func() error`) is `func() error { ... }`. Inside, an `error` parameter is read as the `GoError?` it is in Kotlin (`rt.WrapError(err)`, `err != null` is `err != nil`), and the value the lambda returns is the Go `error`: `null` is `nil`, a `GoError?` that came from Go is the Go error itself, so `return@walkDir skipDir` returns `fs.SkipDir` (WalkDir compares with `==`) and `err` returns Go's error unchanged. A function value (`val f: WalkDirFunc = ...; walkDir(fsys, ".", f)`), a lambda with a `try` in its body, and a Go type with a `[]byte` or struct parameter or several results keep the wrapper around the Kotlin function.
  **The results `(T, error)` of a named func type (P-314)** work the same way: `parseWithClaims(token, claims, { t -> secret })` is `jwt.ParseWithClaims(token, claims, func(t *jwt.Token) (any, error) { ... })`, the value the lambda returns is `return v, nil` (a `ByteArray` as `any` is Go's `[]byte`, a `null` is the nil interface), and an exception that it throws is the error, with the value Go's zero value: a thrown `GoError` is the Go error that it wraps (`throw errUnknownKid!!` returns `ErrUnknownKid` itself, which Go may compare with `==`; this is the only way such a lambda has to return a Go error), any other exception is the error as it is (its text is `Kind: message`). Go usually wraps it (jwt: `token is unverifiable: error while executing keyfunc: ...`), and `` `is`(e, errUnknownKid) `` on the `GoError` that the call throws finds it. A function value, a function reference or a lambda with a `try` gets the same through a wrapper; a Keyfunc that Go made (`jwt.Keyfunc` from a Go function or field) goes back to Go as it is, and Kotlin calls it as a function that returns the key or throws. The Keyfunc of `jwt.ParseWithClaims` comes before the `vararg` options, so it is written in the parentheses (Kotlin takes no trailing lambda before a `vararg`); a func-type parameter that is the last one takes a trailing lambda. Golden `go_func_type_value_error`, e2e `go_func_keyfunc`.
  **A function value that Go made goes back to Go as it is (P-304, GK-112).** The result of a Go function or method, or the read of a Go field or package variable, whose type is a Go func type with such a conversion (an alias of P-287 such as `type Option func(*Config) error`, or a field such as `http.Client.CheckRedirect` / `http.Transport.DialContext`) is passed to a Go parameter, a `vararg` element or a Go field of the same function type unchanged: `connect(withHost("h1"), withPort(80))` is `opts.Connect(opts.WithHost("h1"), opts.WithPort(80))`, `second.checkRedirect = first.checkRedirect` is `second.CheckRedirect = first.CheckRedirect`. So is a `val` initialised by such a call whose every read goes back to Go (`val dial = base.dialContext; t.dialContext = dial` is `dial := base.DialContext`). Anything else is Kotlin's function value: a `val` that Kotlin also calls (`local(c)`), one read in a local class, a `var`, a list of them. Such a value goes to Go through the wrapper again, which behaves the same (Go's `error` comes back as the same value) except that a Go runtime error in the Go function becomes the returned error (the `rt.Caught` above). A spread of a `List` of such function values into a Go variadic is reported (`pass the values one by one`): Kotlin's elements need the wrapper each. Two different named Go func types of one signature are one Kotlin function type; passing a value of the one where Go takes the other is a Go build error (Q761). Golden `go_func_pass_through`, e2e `go_func_options`.
  **A thrown exception is the returned error (P-287, the rule of a Kotlin member that implements a Go method, S5-08).** When the Go function has a single `error` result, an exception that the Kotlin lambda throws is not a panic through the Go code that called it but the `error` it returns: `defer rt.Caught(&result)` in the literal (only when the body can throw, by the safety rule of the ADR-0006 error checks: a body of returns, comparisons and reads of locals has none). A Go runtime error in the lambda is the Kotlin exception of its kind (`NullPointerException` ...); any other panic goes on. So `walkDir(fsys, ".") { path, _, _ -> if (path == "x") throw Stop(path); null }` ends the walk, `fs.WalkDir` returns the exception, and the caller's `rt.Check` throws the same object again (`catch (e: Stop)` sees `e === boom`); `walkDirResult` holds it as the failure. A thrown `GoError` is the Go error that it wraps (P-342, Q796, [ADR-0038](adr/0038-stdlib-ext-sources.md) amendment P-342; the rule of a Kotlin member that implements a Go method and of a `(T, error)` lambda, P-329 / P-314): `throw skipDir!!` skips the directory as `return@walkDir skipDir` does, and the walk ends without an error; `throw errUseLastResponse!!` in `client.checkRedirect` stops the redirect. A `GoError` around a `%w` error is that error (`errors.Is` sees through it); back in Kotlin the caller's `GoError` is equal (`==`) to the one thrown, not the same object. Returning the Go error stays the plain form. Before P-287 such an exception went through Go as a panic; for a callback that Go runs on a goroutine of its own (`exec.Cmd.Cancel`) that ended the program. Go code that wraps the error (the `http.Client` puts a `CheckRedirect` error into a `*url.Error`) passes on a `GoError` around it, so `catch (e: GoError)` there, not the class that was thrown. A Go function type with several results (`func() (T, error)`) keeps the panic. Golden `go_func_type_error_result`.
- **Reading function fields (P-76).** `val policy = client.checkRedirect!!` is the Kotlin lambda `(Request, List<Request>) -> GoError?` that calls the Go function: the arguments become what Go takes and an `error` result is returned as a `GoError?` (`null` for nil, it is not thrown: a function field is not a call of a Go function that fails). A nil Go function is `null` (the field has a nullable type). Golden `go_func_field_reads`.
- **Callbacks with struct parameters and results (P-110, Q449).** A lambda goes where Go takes a function whose parameter or result is a struct by value: `tea.Tick(5.minutes) { t: Time -> TickMsg(t) }`. Go passes the struct by value and the lambda gets the pointer Kotlin holds (`func(p0 time.Time) Msg { return <lambda>(&p0) }`), a struct result is dereferenced (`return *<lambda>(&p0)`); the same for a function field that is read (`*p0` / `rt.Ptr(f(*p0))`). The lambda gets a copy, so changing the struct inside it does not reach Go's value. E2E `go_callback_structs`.
- **A `MutableList` field is assigned by copy (P-76, decision of Q383).** `cmd.env = list` stores the slice the list has at that moment; an `add` to `list` afterwards is not seen by Go, and the other way round the list does not follow what Go appends to the field. Reading the field (`cmd.env`) is the `MutableList` of the field itself (a pointer to it), so an `add` through that read is Go's. To change what Go sees, add through `cmd.env` or assign the finished list again. Sharing one slice header between Go and a Kotlin variable would need every `add` on a Kotlin variable to write back to the Go field, which the pointer representation of ADR-0004 cannot do without a conversion on each access.
- **The elements of a Go slice field (P-443, MQ-016, MQ-017).** A Go slice field or package variable takes and gives its elements as a parameter and a result of that type do, also where Go holds them in another form than Kotlin: structs by value, functions with converted parameters or several results, `[]byte`, `error`, `uint32` / `int32` / `uintptr`.
  - *Write.* `s.subscriptions.add(o)` is `s.Subscriptions = append(s.Subscriptions, *o)`, `cfg.onPublishReceived.add { _ -> Pair(true, null) }` appends a `func(PublishReceived) (bool, error)`; the same for `add(i, v)`, `xs[i] = v`, `addAll(list)`, `+=`, also behind a safe call (`doc?.root?.attr?.add(a)`). `t.items = s.items` stores Go's own slice. A struct is copied when it is added: changing `o` afterwards does not change the slice. `clear()`, `removeAt(i)` (a statement), `size`, `isEmpty()`, `indices` work on the slice itself.
  - *Read.* `xs[i]` of a slice of structs by value is **a copy** (`rt.Ptr(s.Subscriptions[i])`), and so is the variable of a `for` over it, the `it` of `forEach` / `map` / `first { }`: a write to it does not reach Go. An element that no variable of the program holds is the element itself: `xs[i].topic = "b"`, `xs[i].qoS++`, `xs.last().topic = "b"`, `doc?.sub?.items?.get(0)?.topic = "b"`, `(xs.getOrNull(3) ?: xs[0]).topic = "b"`, `(if (c) xs[0] else xs[1]).topic = "b"`, `xs[i].apply { topic = "b" }`, `xs.firstOrNull()?.let { it.topic = "b" }`, `with(xs[i]) { ... }`, and as the argument of a function of the program that changes its parameter and does not keep it (`fun mark(o: Opt) { o.topic = "b" }`, `mark(xs[i])`; `fun Opt.named(t: String): Opt { topic = t; return this }`, `xs[i].named("b")`). Do not add to the slice inside of such a block or function: Go may move the elements. To change more, put the copy back: `val x = xs[i]; x.topic = "b"; xs[i] = x`. The compiler warns when a copy is changed that is neither put back nor passed on (`this sets `topic` of a copy ...`, `` `mark` changes a copy here ... ``), also when a safe call, a branch, a list (`xs.filter { }.forEach { it.topic = "b" }`), a pair or a function of the program handed it on. Not seen: a Go method that changes its receiver (`for (x in xs) x.reset()`), and a copy that went into a property, an open member or a Go function before it was changed.
  - *As a list.* Where a read-only `List` is expected (`val l: List<SubscribeOptions> = s.subscriptions`, a parameter, a template) the slice becomes a new list of Kotlin's elements, a snapshot. A local `val subs = s.subscriptions` is the Go slice under another name, an `add` through it is Go's. Any other place of the type `MutableList` (a `var`, a parameter, a property, a result) is reported, since Kotlin's `MutableList` of pointers cannot share a slice of structs, and so is sorting in place (`xs.sortBy { }`; write `s.items = s.items.sortedBy { }.toMutableList()`). A slice whose elements are the same Go type on both sides (`[]string`, `[]*T`, `[]func(string) int`) is an ordinary `MutableList` everywhere.
  - A slice of slices or maps of converted elements (`[][]Struct`, `[]map[string]Struct`) has no conversion yet: only its size can be used.
  - Goldens `go_slice_fields`, `go_slice_fields_unsupported`, `go_slice_copy_warning`, e2e `go_slice_func_fields`; [ADR-0009](adr/0009-go-binding-stubs.md) (P-443 amendment).
- **Comparing the structs of a Go slice or map (P-460).** Kotlin compares a Go struct by identity, and each read of a slice of structs by value gives new copies, so an element is never found in another read of its slice. What can never be the same is reported (`comparing structs by identity that are never the same`), as is `==` of a Go map of structs: `s.attr == s.attr`, `===`, `s.attr.contains(a)` / `a in s.attr`, `indexOf`, `lastIndexOf`, `remove(a)`, `-=`, `containsAll`, `s.attr - a`, `m.values.contains(v)`, `m.containsValue(v)`, `assertEquals(s.attr, t.attr)`, `assertContentEquals`, also where the value came through a local, `let` / `apply`, a `filter` or a function that returns the list. Compare members: `s.attr.any { it.value == "x" }`, `indexOfFirst { }`, `s.attr.map { it.value } == t.attr.map { it.value }`, `s.items = s.items.filter { it.name != "x" }.toMutableList()`.
  - A list that was read once is a snapshot whose elements stay the same: with `val l: List<Attr> = s.attr`, `l.contains(l[0])`, `l.indexOf(l.last())`, `l - l[0]` and `l == l` are right and stay. So do a comparison with an empty list and with `null`, and a list that may hold an element of another origin.
  - A function of the program that compares its parameters (`fun has(xs: List<Attr>, a: Attr) = a in xs`) is right for `has(l, l[0])`; the call `has(s.attr, s.attr[0])` gets a warning.
  - Not seen by the check: a copy that was kept in a property or in a `var` of a loop and is compared with a later read of the same slice (`if (s.attr != last) ...; last = s.attr`), and structs in a `List<Any>`. Such a comparison is false in Go; compare members there too.
  - `distinct()`, `toSet()`, `groupBy { it }` need Go structs as keys of a Go map, which is reported as before (P-18). `[]uint32`, `[][]byte`, `[]error` and slices of pointers (`[]*T`) are not affected.
  - Goldens `go_struct_identity_unsupported`, `go_struct_identity`, `go_struct_set_unsupported`.
- **A Go map field with struct values (P-452).** A Go field or package variable `map[K]Struct` (structs by value) is a `MutableMap<K, Struct>`, and its operations work on the Go map itself: `s.items[k] = v` / `put` is `s.Items[k] = *v` (the struct is copied, a later change of `v` does not change the map), `remove`, `clear`, `getOrPut`, `putIfAbsent`, `size`, `k in s.items`, `keys`, also through a local `val m = s.items`, a safe call (`x?.items?.put(k, v)`) and `t.items = s.items` (Go's own map, shared). A Go function that takes the map gets it, not a copy.
  - *Read.* `s.items[k]` is **a copy** or `null` (`rt.Lookup(s.Items, k)`), and so are `getValue(k)`, the values of a `for`, `values`, `forEach`, `filter`. The value of a Go map has no address, so there is no write in place: `s.items[k]?.count = 1` does not reach Go, and the compiler warns (``this sets `count` of a copy: Go holds the structs of this map by value ...``) wherever a value is changed that is neither put back nor passed on. Put it back: `val x = s.items.getValue(k); x.count = 1; s.items[k] = x`, or `s.items[k] = s.items.getValue(k).apply { count = 1 }`.
  - *As a map.* Where a read-only `Map` is expected it is a snapshot with pointers. Any other place of the type `MutableMap` (a `var`, a parameter, a property, a result) and `==` are reported.
  - *A nil map.* Reading a Go map that is nil finds nothing; a write panics (`GoError`, `assignment to entry in nil map`), as for `map[string]string`: assign a map first, `s.items = mutableMapOf()`. The same for a write through `getOrPut`, `putIfAbsent`, `apply`, `also`, a local or a function parameter (P-455). Read as a nullable (`val q: Map<K, V>? = s.items`) it is an empty map, not `null`; a nullable local or parameter through which it is written (`n!![k] = v`) is `unsupported`, since the entry would go into a new map. Not reported: a write through a nullable property, a nullable function result or a parameter of an open or interface member is lost when the Go map is nil (Q1128); keep those non-null.
  - A field `map[K]V` whose values have another conversion (`map[string][]byte`, `map[string]uint32`, `map[string]error`, functions with several results) is still left out of the stub. The iteration order is Go's (D14).
  - E2e `go_map_struct_fields`, golden `go_map_struct_fields_unsupported`; [ADR-0009](adr/0009-go-binding-stubs.md) (P-452 amendment).
- **A `nil` slice (P-68).** The first parameter of an append-style function, one whose first result continues that slice and that is named `Append...` or that Go documents as appending in the first line or the first sentence of its doc (`hash.Hash.Sum(b []byte) []byte`, `strconv.AppendInt`, `binary.Append`, `cipher.AEAD.Seal` / `Open`: "... and appends the result to dst"), takes `null`: `h.sum(null)` is `h.Sum(nil)`, `appendInt(null, 255L, 16)` is `strconv.AppendInt(nil, 255, 16)`, `gcm.seal(null, nonce, plaintext, aad)` is `gcm.Seal(nil, ...)`. Golden `go_nil_slice`, `go_nonnull_stdlib`.
- **A `[]byte` parameter takes `null` (P-236, GK-075).** A `[]byte` parameter of a Go function, of a method of a struct or named type, and of a call of a Go func type is `ByteArray?`: nil is a valid Go slice (`hex.encodeToString(null)` is `""`, `os.writeFile(path, null, mode)` writes an empty file), and a `ByteArray` argument fits as before. Not nullable: the parameters of a method of a Go interface and of the methods that implement one (`Writer.write(p: ByteArray)`, `Buffer.write(p: ByteArray)`), because a Kotlin class implements them as `override fun write(p: ByteArray)`, which a `ByteArray?` member would not accept, except the append-style destination above; the parameters of a callback that Go calls (`(ByteArray) -> Unit`); a `vararg` of byte slices; a `[N]byte` array (copied, a nil has no length). Other slice parameters (`List<T>`) are not nullable. ([ADR-0009](adr/0009-go-binding-stubs.md), P-236 amendment.)
- **`additionalData` of `cipher.AEAD` takes `null` (P-297, GK-075).** A short curated list (`NIL_PARAM_DEFAULTS`) makes chosen `[]byte` parameters of *interface* methods nullable: `crypto/cipher.AEAD.Seal` and `Open` `additionalData`, so `gcm.seal(null, nonce, pt, null)` and `gcm.open(null, nonce, ct, null)` compile and pass `nil`. A Kotlin class that implements `cipher.AEAD` declares `override fun seal(dst: ByteArray?, nonce: ByteArray, plaintext: ByteArray, additionalData: ByteArray?)` (and the same for `open`). Other interface parameters (`io.Writer.write(p: ByteArray)`) stay `ByteArray`. ([ADR-0009](adr/0009-go-binding-stubs.md), P-297 amendment.)
- **Packages that are reached by an alias or by name only (P-60).** `import go.compress.gzip.newReader as gzipReader` binds `compress/gzip` like a plain import, so two packages that export the same name (`archive/tar.NewReader`, `compress/gzip.NewReader`) are told apart by aliases (Kotlin has no alias of a package, only of a member or a type); a fully qualified name in the code (`go.compress.gzip.newReader(f)`) binds its package without any import. A name whose package is not a package of the standard library or of a module of `go.mod` is `file.kt:line:col: error: the Go package of 'go.compress.nosuch.newReader' is not bound ...`. Goldens `import_alias_go`, `go_import_unbound`. The imports and names are read from the parsed file (P-200), so every form of a directive the frontend accepts binds its package: a trailing comment, a `;`, backticked names (`import go.crypto.`md5`.sum`), a directive or a qualified name over several lines, an indented directive, two directives on one line; a `go.x` in a comment, KDoc or string literal binds nothing. The `gokotlin.<extension>` imports are read the same way. Golden `go_import_formatting`.
- **Untyped Go constants (P-131, Q429).** An untyped integer constant has no type of its own in Go; the stub gives it the sized integer type that its own package converts it to wherever it uses it, if all uses agree (`tls.VersionTLS13` is a `UShort`, as `Config.MinVersion` is; `http.StatusOK` stays `Int`). `cfg.minVersion = VersionTLS13` needs no `.toUShort()`; a constant that the package never uses, or uses as `int` as well, stays `Int`.
- **Go iterators (P-80).** `iter.Seq[V]` is a Kotlin `Sequence<V>` and `iter.Seq2[K, V]` a `Sequence<Pair<K, V>>`, in parameters and results alike: `for (x in slices.values(list))`, `slices.collect(sequenceOf(1, 2, 3).map { it * it })`, `for ((i, v) in slices.all(list))`, `maps.collect(sequenceOf("one" to 1))`. A Kotlin `Sequence` already is a Go `iter.Seq` (ADR-0023), so a `Seq` crosses without a conversion; a `Seq2` goes through `rt.Seq2ToPairs` / `rt.PairsToSeq2`, which allocate one `Pair` per element. Nothing runs before the sequence is consumed, `break` and `take` end the Go iterator early (its `yield` returns false) and a panic in it is the panic of the loop. No goroutine is involved, so nothing can leak. The exception is `iter.pull(seq)` / `iter.pull2(seq)` (a pull-style iterator of two functions): it starts a coroutine that lives until the sequence is exhausted or the returned `stop()` is called, so call `stop()` (a `try { ... } finally { stop() }`). An iterator of structs held by value (`reflect.Value.Seq()`) or of byte slices (`bytes.SplitSeq`) converts each element lazily (`rt.SeqPtrs` / `rt.SeqInt8s` and their inverses, P-131, Q418); an iterator of an array, or a `Seq2` with converted elements, is still reported. `go.iter.Seq` and `go.iter.Seq2` do not exist as classes.
- **A `var` passed to a `*T` parameter (P-107, Q457, [ADR-0009](adr/0009-go-binding-stubs.md) amendment).** `flag.stringVar(name, "n", "x", "usage")` with `var name = ""` is `flag.StringVar(&name, ...)`: the Go function writes into the variable (golden `go_address_of_var`). It works for a local `var` (also one that a closure captures), a `var` property of a class of the program (`&s.Name`) and a field of a Go struct. A non-null `val`, a parameter or a `val` property is reported (`which may write through it`, golden `go_address_of_val`) instead of writing into a copy; a constant or a call result is a pointer to a copy as before (`rt.Ptr(0)`); a nullable value (`String?`) is already the pointer and is passed as it is.
- **`!!` of a `flag` pointer before `parse()` (P-418, Q775).** `flag.int("n", 0, "")` is the Go `*int`, an `Int?`; `val n = flag.int("n", 0, "")!!` dereferences it at once, before `flag.parse()` has run, so the parsed value is silently lost. The compiler warns at the `!!` (`this reads the flag before flag.parse(): keep the Int? and apply !! after parse()`) when `parse()` of the same set (`flag.parse()`, or `fs.parse(args)` on the same `FlagSet` local) follows in the same function body. Keep the `Int?` and apply `!!` after `parse()`, or use `intVar` (it writes through the pointer). Only straight-line code is checked: a `!!` in a branch, a loop or a lambda, or a `parse()` in another function, gets no warning. Golden `flag_deref_before_parse`.
- **Generic Go structs as values (P-108, Q458..Q460).** The builders of a library such as `charm.land/huh` work: `newSelect<String>()!!.title("Flavor")!!.options(newOption("Sweet", "s"))!!.value(name)` is `widgets.NewSelect[string]().Title(...).Options(widgets.NewOption[string]("Sweet", "s")).Value(&name)`, `newSelect<Jdk>()` with a class is `NewSelect[*Jdk]()`, a generic struct is a `Field` where the Go method set says so (`class Select<T> : Field`, so `newForm(select, text)` type checks), and a Kotlin class that implements a generic Go interface (`class Cell : Accessor<String>`) is passed where it is expected (e2e project `go_generic_structs`). Not for a class as the type argument of a member that takes `*T` (`Select<Jdk>.value(j)`: Go would need a `**Jdk`; use an `Accessor<Jdk>`): reported at the call.
- **Fluent builders are non-null (P-111, Q456).** A pointer-receiver Go method that takes arguments and returns its own type (`func (i *Input) Title(s string) *Input`) and a `New...` function that returns a pointer to a struct of its package are bound with a non-null result: `newInput().title("Name").value(name)` is `huh.NewInput().Title("Name").Value(&name)`, no `!!` and no `rt.NotNil`. A doc comment that mentions `nil`, a method without parameters, a promoted or interface method keep the nullable result. E2E `go_fluent_builders`; ADR-0009 amendment.
- **Chains of value-receiver methods (P-112, Q451).** A Go method with a value receiver that is called on the result of another call keeps the Go value: `newStyle().foreground(c).bold(true)` is `rt.Ptr(lipgloss.NewStyle().Foreground(c).Bold(true))`, boxed once where the value is stored (the result of a `val`), not once per link (`rt.Ptr(rt.Ptr(...).Bold(true))`). Go copies a value receiver in either spelling, so a style that a chain started from is unchanged. Golden `go_value_chain`, e2e `go_fluent_builders`.
- **A member that implements a Go method with several results is that method (P-113, Q452).** `override fun update(msg: Msg): Pair<Model?, Cmd?>` of a final class that implements `Update(msg) (Model, Cmd)` (no `error`, no conversion of the values, no `try` in the body, no `@Throws`, not suspend) is `func (a *App) Update(msg Msg) (Model, Cmd)`: `return Pair(a, c)` is `return a, c`, also in the branches of a trailing `if` / `when`; any other pair-valued expression (`a to c`, a helper's result) is unpacked (`_t1 := f(); return _t1.First, _t1.Second`). Kotlin code that calls the member gets the `Pair` back (`rt.MakePair[...](x.Update(m))`). Open classes and members with an `error` result keep the wrapper. A callable reference to such a member (`obj::update`) is a lambda that makes the `Pair` (P-661). E2E `go_package_names`, goldens `go_multi_override` (`fmt.State`), `go_multi_override_reference`.
- **`add(index, element)`, `HashSet`, `computed == nullable` (P-116, Q467).** `list.add(i, x)` is `xs = slices.Insert(xs, i, x)` (an index past the size is a Go panic, Kotlin throws `IndexOutOfBoundsException`). `HashSet<T>()`, `HashSet(collection)` and `hashSetOf(...)` are `mutableSetOf` (a Go map: the order is a map's, sort what you print; `LinkedHashSet` keeps the order, P-506). `f() == n` with a computed non-null value on the left and a nullable value type `n` on the right is `rt.EqVal(n, f())` when `n` cannot change (a `val`), else `func(_v T) bool { return rt.EqVal(n, _v) }(f())` so that `n` is read after `f()` has run, as in Kotlin. Goldens `stdlib_list_add_index`, `stdlib_hash_set`, `eq_computed_nullable`.
- **Go interfaces across packages, generic subclasses, variadics of defined func types (P-120, Q474 to Q476).** A call of a member that implements a Go interface method through a wrapper (`board.update(msg)`, Go `Update`) from *another Kotlin package* compiles (it was the unexported `board.update`); since P-345 the member is the exported twin `Update_`, which Kotlin code of every package calls directly (`board.Update_(msg)`), not through the Go method. A generic class whose Go interface comes only from a non-generic superclass that implements it (`abstract class TuiModel : tea.Model`, `class StateModel<S> : TuiModel()`) compiles, as long as the generic class implements no Go method itself. A spread into a variadic of a defined Go func type (`vararg c: Cmd` handed to `tea.Batch`) is `rt.ConvertAll[tea.Cmd](c)...`. `Array<out T?>.filterNotNull()` exists. Golden `go_iface_packages`, e2e `bubbletea_showcase`.
- **Go structs by value in lists, and a generic class that implements a generic Go interface (P-115, Q464, Q465).** A spread into a Go variadic of structs by value works: `select.options(*list.toTypedArray())` with a `List<Option<T>>` is `Options(rt.DerefAll(slices.Clone(list))...)`, any number of options. A slice of structs by value as a result (`newOptions("a", "b")`, Go `[]Option[T]`) is a `List<Option<T>>` (`rt.PtrAll`), and as the result of a callback (`optionsFunc { list }`, Go `func() []Option[T]`) the lambda's list is converted back (`rt.DerefAll`); a spread mixed with other elements stays reported. `class Answer<T>(var value: T) : Accessor<T>` compiles when the class is final and its members have the Go signatures of the interface (`get(): T`, `set(value: T)`; no `Result` / `@Throws` wrapper): the assertion is `func _[T any]() { var _ widgets.Accessor[T] = (*Answer[T])(nil) }` (a package level variable cannot name `T`). A Go type parameter that is `comparable` is not satisfied by a Kotlin `T` (no bound reaches Go), so `newSelect<T>()` inside a generic class needs a class type argument such as `Choice<T>` (a pointer, always comparable). Other generic classes that implement a Go interface stay reported.
- **`toString()` of a Go type (P-240, GK-091).** `x.toString()` of a Go type that has a `String() string` method is that method, whatever its receiver: `buf.toString()` is `buf.String()` (`*bytes.Buffer`), `d.toString()` is `d.String()` (`time.Duration`, a value receiver), `s.toString()` of a `fmt.Stringer` is `s.String()` (golden `go_stringer_tostring`). A Go type without one is reported: `call to go.bytes.Reader.toString has no Go mapping: the Go type bytes.Reader has no String() method; format it with go.fmt.sprint(x) (Go's default format)`. A `String()` call whose result is dropped is `_ = x.String()` (`go vet`).
- **Go names in Kotlin (P-240, GK-061).** A member of a stub has its Kotlin name (`fileHeader`, `section()`), not the Go one. A Go name on a bound Go type is an unresolved reference with the Kotlin member it means: `Unresolved reference 'FileHeader' on receiver of type 'File'. (the embedded Go field FileHeader is 'fileHeader')`, `(the Go method Section is 'section()')`; the members of the type's Go supertypes count too.
- **Not yet** (a diagnostic with `.kt:line:col`, never wrong Go): a class as a type argument where the Go signature uses the type parameter both as `*T` and bare (`weak.Make`), a type set without a core type as a constraint (`~int | ~string`; `cmp.Ordered` works), a parameter or result type that no conversion handles (an array of anything but a primitive, a function value with a parameter or result that is not an `error`, a `[]byte` or a plain type, `*int32`, `*uint32` and `*uintptr` as a parameter, a type held by value of a package that is not bound), writing a Go slice variable at package level. Q159, Q160.
- Imports: a Go package is imported where, and only where, the generated code names it; two packages of the same name (`math/rand`, `crypto/rand`) get distinct qualifiers (`rand`, `rand2`). A local of the program that is called like the qualifier of a Go package it uses (`val path = ...` next to `path.Base`) is renamed (`path_`), so it does not hide the import (Q161).
- **Pointer receivers.** A method with a pointer receiver of a named non-struct Go type (`slog.Level.UnmarshalText`) called on a value that is not a variable or a field (`f().unmarshalText(b)`) goes through a temporary (`_t1 := f(); _t1.UnmarshalText(b)`), Go needs an addressable receiver (Q163).

### Go packages imported for their side effects: `@GoBlankImport` (P-14)

A Go package that only registers itself in its `init` (a `database/sql` driver) is imported with a file annotation, the Go `import _ "path"`:

```kotlin
@file:GoBlankImport("modernc.org/sqlite")

package app.store

import gokotlin.GoBlankImport
import go.database.sql.*

fun openDb(path: String): DB = open("sqlite", path)   // the driver "sqlite" is registered by the import above
```

- The annotation is repeatable and goes before `package`; `path` is a string literal naming a package of the standard library or of a module in `go.mod` (`go get` it as for any Go code). The Go file generated from this Kotlin file gets `import _ "modernc.org/sqlite"`. Any other path is `file.kt:line:col: error: @GoBlankImport("...") ...` from `gokt build`, nothing generated. The package is not bound: nothing in it can be called. The annotation is read from the parsed file (P-205): `@file:gokotlin.GoBlankImport(...)`, `path = "..."`, a raw string, the `@file:[...]` list form and an aliased import of the annotation are checked too, and the error points at the annotation.
- Example: `tests/e2e/gin_sqlite` (gin + SQLite, several Kotlin packages), golden `blank_import`. ADR-0013.

### Build constraints: `@file:GoBuild` (P-126, [ADR-0042](adr/0042-go-build-constraints.md))

A Go file can be limited to a platform, to cgo or to a custom tag with `//go:build`. The Kotlin file says the same with an annotation; the expression is the Go one (`!`, `&&`, `||`, parentheses):

```kotlin
// DriverPure.kt
@file:GoBuild("!cgo")

import gokotlin.GoBuild

fun driver(): String = "modernc-purego"
```

```kotlin
// DriverCgo.kt
@file:GoBuild("cgo")

import gokotlin.GoBuild

fun driver(): String = "mattn-cgo"
```

- The generated `DriverCgo.go` starts `// Code generated ...`, a blank line, `//go:build cgo`, a blank line, `package ...`. A malformed expression is `file.kt:line:col: error: @GoBuild("..."): ...`. One annotation per file, no per-declaration constraints.
- Two files may declare the same top-level name when their constraints exclude each other (`cgo` / `!cgo`, `linux` / `windows`). The compiler compiles every selection of files that some combination of tags can produce (at most one GOOS and one GOARCH; `unix` follows GOOS; at most 256 combinations) and writes all files, so `gen/` is the same for every tag set. `go build`, `CGO_ENABLED=0 go build`, `go build -tags x`, `GOOS=windows go build` choose, as for handwritten Go. Code that uses such a name is checked against each selection.
- A real example is a `database/sql` driver: `@file:GoBuild("!cgo")` + `@file:GoBlankImport("modernc.org/sqlite")` in one file and `@file:GoBuild("cgo")` + `@file:GoBlankImport("github.com/mattn/go-sqlite3")` in another, each defining `driverName()`.
- **A file has one Go file, whatever is selected (P-483).** What a constrained file needs from another file is made there: the key struct of a data class that only one variant uses as a map key, the erased interface of a generic class that only one variant star-projects, the helper of a default argument (P-230). When the Go of a shared file would differ between two selections (a variant adds an overload that changes its Go name, or two variants have different default values that a shared call takes), the build is an error that names both selections: give the variants the same names (`@GoName`), parameters and defaults, or constrain the shared file too.
- Limits: two constrained files must not produce the same `.go` file name; the Kotlin IDE sees all files at once and flags the repeated name (the compiler does not), see `docs/ide.md` ("Files with excluding `@file:GoBuild`").
- **In a library of `dependencies:` (P-198f).** A library's constrained files work as in the project. The library is compiled alone selection by selection (its Go files keep their `//go:build` lines); the header of each constrained file keeps its `@file:GoBuild`, and the project is compiled against the headers together with its own constrained files, one selection of both at a time, as when the library was compiled with the project. A header's Go names are those of the selection that wrote the file's Go (the first that has the file). A helper the project needs from the library (a map-key struct, a default-argument helper) is made in the selection that has its declaration; one that no selection has is an error. Example: `tests/e2e/library_build_tags` (builds with `CGO_ENABLED=0` and `=1` and for `GOOS=windows`), goldens `header_go_build`, `library_mode_go_build`.
- A library header writes inferred types with their full names. A class named like the first segment of such a name (`class kotlin`, `class go`, a class named as the package) hides the package there: the build of the library is an error that asks to write the type.
- **`--tags a,b` / `build.tags` (P-128).** `gen/` does not depend on tags, but the Go packages that the program imports can: a package whose exported API differs per tag (`//go:build fast` in one file, `!fast` in another) is bound for the tags you give. `gokt build|run|test|debug|bind --tags fast,sqlite_fts5`, or `build:\n  tags: [fast]` in `gokt.yaml`, or `GOKT_TAGS=fast` (precedence: flag, `GOKT_TAGS`, `gokt.yaml`; `--tags ""` means none). The tags go to `gokt-bind` (`go list -tags`), are part of the bind cache key and of the build digest (another tag set rebinds and rebuilds), and are passed to `go run` / `go test` / `go build` of `gokt debug` as `-tags`. A plain `go build -tags fast ./gen/...` is unchanged: pass the same tags there yourself. Example: `tests/e2e/build_tags_binder`.
- Example: `tests/e2e/build_tags` (builds with `CGO_ENABLED=0` and `=1` and for `GOOS=windows`), golden `go_build_constraint`.

### Embedded files: `@GoEmbed` (P-117, [ADR-0041](adr/0041-embedded-resources-go-embed.md))

Files are embedded the Go way, with `//go:embed`. A top-level `val` of type `String`, `ByteArray` or `go.embed.FS` with `@GoEmbed` and the placeholder initializer `embedded()`:

```kotlin
import go.embed.FS
import gokotlin.GoEmbed
import gokotlin.embedded

@GoEmbed("banner.txt")
val banner: String = embedded()          // one file as text

@GoEmbed("data/logo.bin")
val logo: ByteArray = embedded()         // one file as bytes

@GoEmbed("templates", "static/*.css")
val files: FS = embedded()               // any number of files and directories

fun main() {
    print(banner)
    println(files.readFile("templates/index.html").toByteArray().decodeToString())
    for (e in files.readDir("templates")) println(e!!.name())
}
```

- The patterns are Go's: relative, `*`, `?`, `[a-z]`, a directory embeds its whole tree except names that start with `.` or `_` (prefix `all:` keeps them). They are resolved against `src/main/resources/` of the project that declares the property (a convention, no setting): a `@GoEmbed` in a gokotlin library of `dependencies:` uses the library's `src/main/resources/`, for a `path:` and a `module:` library alike, never the consumer's (P-175).
- `gokt build` copies the matched files below the Go package directory of the Kotlin file (`gen/cmd/app/banner.txt`, `gen/assets/templates/...`; a library's into its package in the consumer's `gen/`, `gen/store/migrations/...`; `gokt export` writes them into the exported package), because Go embeds only files below the package directory. The files are inputs of the build digest and of the Gradle task `goktBuild`, a `path:` library's too: a changed, added or removed resource rebuilds (a `module:` library is its version).
- Generated Go: `//go:embed banner.txt` on `var Banner string`; a `ByteArray` is `var _embed_Logo []byte` plus `var Logo = rt.Int8s(_embed_Logo)`, an `FS` is `var _embed_Files embed.FS` plus `var Files = &_embed_Files`; a `String` or `ByteArray` imports `embed` blank.
- Errors with `.kt:line:col`: a pattern that matches no file or is absolute or contains `..`, an empty element, a matched `.go` file (Go would compile it), several files for a `String` or `ByteArray`, a `var`, `lateinit`, `const`, nullable, member or other-typed property, an initializer other than `embedded()`.
- A pattern of a library that matches nothing names the library: `@GoEmbed pattern 'migrations' matches no files: the dependency path: .. has no src/main/resources directory`.
- Not included: `getResource`. Goldens `embed_files`, `embed_errors`, `embed_pattern_errors` (a case directory may hold `resources/`), e2e `embedded_resources`, `library_embed`.

### Kotlin classes that implement Go interfaces (S5-08)

A class names a Go interface of a stub as a supertype and implements its members; Go then sees an ordinary Go type that satisfies the interface.

```kotlin
import go.io.Writer

class Upper(private val out: StringBuilder) : Writer {
    override fun write(p: ByteArray): Int {        // Go: func (u *Upper) Write(p []byte) (int, error)
        out.append(p.decodeToString().uppercase())
        return p.size
    }
}
// fprintf(Upper(out), "hello %s", "go") calls Upper's Write
```

- The Go method has the exact name and signature of the interface (`Write(p []byte) (int, error)`); the Kotlin member keeps its Kotlin form as the **Kotlin twin** of the Go method, `Write_(p []int8) int` (the Go name and `_`, exported so that an implementer in another Go package has it too; P-345), and that is what Kotlin code calls: `upper.write(p)` is `upper.Write_(p)`, from every Kotlin package, with no `rt.Must` and no `rt.TryImpl` in between, and an exception of the member reaches the Kotlin caller as itself. The Go method `Write` calls the twin. **A Go method with several values (P-375, Q868)** has a twin with the Go results of its `Pair` / `Triple`, as P-349 gives a Kotlin function: `override fun readRune(): Pair<Char, Int>` of `io.RuneReader` is `ReadRune_() (rune, int)`, decided by the Go interface method alone (the same in every compilation and every package), and the Go method passes its results on (`ReadRune() (_r1 rune, _r2 int, err error) { defer rt.CatchGo(&err); _t1, _t2 := r.ReadRune_(); return _t1, _t2, nil }`; without an `error` and a conversion `return m.Update_(msg)`). A Kotlin caller reads them as for any function with pair results: `val (c, n) = r.readRune()` is `c, n := r.ReadRune_()`, `return r.readRune()` passes them on, and only a pair that is kept is made (`rt.MakePair(r.ReadRune_())`); no `&rt.Pair` per rune. Up to 0.12.0-alpha the twin returned `*rt.Pair[rune, int]`. Goldens `go_twin_pair_results`, `go_twin_pair_results_kept`. A member whose Kotlin signature already is the Go one (`Len(): Int`, no `error`, no conversion) is the Go method itself and has no twin. A user member that is called like a twin (`fun Write_()`) is renamed (`Write_2`).
- The value of the member is `(value, nil)`; an exception that it throws is the `error` that the Go caller gets, `(zero, exception)`, and nothing panics through Go. A Go function that returns it to Kotlin (`fprintf`) throws the same exception again; `fprintfResult` returns it in a `Result`. An exception of Kotlin is converted, and so is a Go runtime error inside the member (an index out of range, a nil dereference): it is the Kotlin exception of its kind (`IndexOutOfBoundsException`, `NullPointerException`, ...) in the `error` that Go gets (Q166); any other panic goes on.
- **A thrown `GoError` is the Go error that it wraps (P-329, MK-18, [ADR-0038](adr/0038-stdlib-ext-sources.md) amendment P-329).** The member has no other way to return a Go error: `override fun read(p: ByteArray): Int` ends its stream with `throw eof!!`, and Go gets `io.EOF` itself, so `io.ReadAll`, `io.Copy` and `bufio.Scanner` (which compare with `==`) stop cleanly; `throw errClosed!!` in `close()` is `os.ErrClosed`. A member that hands the call on to a Go reader (`override fun read(p: ByteArray): Int = r.read(p)`) passes Go's `io.EOF` on the same way. An error that wraps another (`fmt.Errorf("...: %w", io.ErrUnexpectedEOF)`) is that error, so `errors.Is` still sees through it. Back in Kotlin (a Go function that returns the error, a call through the Go interface) it is a new `GoError` equal (`==`) to the one thrown, not the same object; any other exception is still the same object. The `(T, error)` lambdas of P-314 (`rt.CaughtValue`) and, since P-342, the lambdas with a single `error` result of P-287 (`rt.Caught`: `throw skipDir!!` skips a directory) do the same. The Go method calls the member under `rt.TryImpl` / `rt.TryImplErr` / `rt.TryImpl2` / `rt.TryImpl3`; `rt.Try` (the wrapper of a `@Throws` function, below) keeps the GoError itself. Golden `go_reader_impl_eof`.
- A Go interface extends the Go interfaces with fewer methods that it includes, across bound packages: `http.ResponseWriter` is an `io.Writer`, so `fprintf(w, "hello %s", name)` takes the `w` of a handler (Q168). The bound packages grow by the packages of such interfaces (`io` for a program that imports `net/http`).
- The class is a Go type used through a pointer; the file has `var _ io.Writer = (*Upper)(nil)`, so Go checks the method set at compile time.
- A class that leaves a method of the interface out is an error at the class (`error: unsupported: class Half does not implement Write of the Go interface io.Writer`), also when the member only comes from a Kotlin superclass (Go would not see it: declare it in the class itself, Q165); a generic class is a diagnostic (P-26 follow-up), Q164.
- **Open classes (P-46, Q164).** An `open class` can implement a Go interface: the wrapper `Write` is a method of its struct `SinkBase` and calls the member through `self`, so an override in a subclass is the one that Go runs; the subclass inherits `Write` by embedding and declares nothing (`fprintf(Loud(out), ...)` runs `Loud.write`). The Go interface of the open class embeds `io.Writer`, so a `Sink` value is an `io.Writer`. A subclass that itself names `Writer` in its supertypes also gets the `var _ io.Writer = (*Loud)(nil)` assertion. A member that overrides a member of an open class that already implements the Go method has no wrapper of its own.
- **Kotlin interface that extends a Go interface (P-46).** `interface Logger : Writer { fun name(): String }` is a Go interface that embeds `io.Writer`; every implementer declares the member (`write`) and gets the wrapper and the assertion. A `Logger` value is passed where an `io.Writer` is wanted. **A Kotlin call through the Kotlin interface is the call of the twin (P-345, MK-34):** the Go interface `Logger` declares `Write_(p []int8) int` next to the embedded `io.Writer`, every implementer has it, and `l.write(p)` of an `l: Logger` (also through an interface that extends `Logger`, a `T : Logger`, a `Logger?` with `?.`, the references `l::write` and `Logger::write`) is `l.Write_(p)`: one interface call, where P-334 went through both directions of the Go bridge (`rt.Must(l.Write(rt.Bytes(p)))` and the implementer's `rt.TryImpl`; rt `BenchmarkGoIfaceCall*`: about 12 ns against 3 ns per call on a busy machine, no allocation either way). An exception of the implementer reaches the Kotlin caller as the same object, a thrown `GoError` too (through Go it is the Go error and comes back as an equal `GoError`, above). A Go value is never a `Logger`: it has no `Write_` (`x is Logger` is false for a `bytes.Buffer`), so the twin call needs no fallback; a Go writer is used as a `Logger` through a Kotlin class that hands `write` on (`class GoAdapter(val w: Writer) : Logger { override fun write(p: ByteArray) = w.write(p) }`). A call through the Go interface itself (`val w: Writer`, also `w.write(p)` after `if (w is Logger)`, which Kotlin resolves to `Writer.write`) stays the Go call with its `(n, error)` handling. Goldens `iface_go_writer_direct_call`, `iface_extends_go_writer`.
- **Still reported (P-46).** A member that overrides a Kotlin member and a Go method that needs a wrapper (the Go name `Write` would have two signatures: let the supertype implement the Go interface), a Go method that comes from a Kotlin superclass that does not implement it (Q165), two Go interfaces whose methods of one name differ in the signature, a generic class, and an abstract member that implements a Go method (the subclass that overrides it gets the wrapper).

### `gokt build` / `gokt run` (S8-01)

**Installing `gokt` (P-51, [ADR-0033](adr/0033-native-gokt-launcher.md)).** `go install github.com/CaspianVahagn/gokotlin/gokt@vX.Y.Z` (or a binary of the GitHub release) gives `gokt`, a Go program written in gokotlin: it needs Go and nothing else. `gokt init`, `clean`, `doctor`, `--version` and `--help` run in it; `build`, `run`, `test`, `bind` (`stubs`) and `debug` hand their arguments to the JVM compiler (`java -cp <jars> gokotlin.cli.MainKt`) and return its exit code, with stdio unchanged and signals forwarded. The JDK 25 is one that `gokt` finds (`GOKT_JAVA_HOME`, a project pin, the choice stored in `~/.gokt/config`, `JAVA_HOME`, `java` on `PATH`, SDKMAN, mise, asdf, jenv, `~/.jdks`, Gradle toolchains, the system; with a terminal it asks before using a manager's JDK, `gokt jdk` shows and changes the choice, P-102b, docs/release.md) or Temurin 25, downloaded into `~/.gokt/jdk` with its checksum verified (`--no-download` or `GOKT_NO_DOWNLOAD=1` never downloads); the compiler is the jars of the version that the plugin line `id("io.github.caspianvahagn.gokotlin") version "…"` of the project's `build.gradle.kts` pins (outside a project: the version of this `gokt`), downloaded once into `~/.gokt/jars/<version>` and verified against the sha256 of the release's classpath manifest (`classpath.txt` in `cli-<version>-classpath.jar`); `gokt-bind` is installed with `go install` into `~/.gokt/bind/<version>`. Any number of `gokt` commands may fetch these at the same time (P-646): each puts its download together in a directory of its own (`<name>.part-<number>`, `download.part-<number>`, `install.part-<number>`) and renames the finished one into place, the first one there stays; a command that was killed leaves only its own directory, which a later download removes once it is a day old. `gokt doctor` lists Go, Delve, the JDK, the cached compiler and whether JitPack answers, and never downloads (a missing JDK or compiler is a `--` line, exit 0; `--fix` only refreshes a JDK that gokt downloaded before); a project without a Gradle build has no `warn` for the missing wrapper, and missing stubs (they serve the IDE only) are a `--` line unless the project has a `build.gradle.kts` or an `.idea/` (P-266); `gokt setup` fetches everything without building and makes the compiler's start-up cache in `~/.gokt/aot` (P-250, [below](#gokt-build--gokt-run-s8-01)), otherwise the first build does (P-241, GK-081). The caches are below `HOME` (`~/.gokt`, Go's module cache `~/go/pkg/mod`), so a build under another `HOME` downloads the JDK, the jars and `gokt-bind` again; `GOKT_HOME` and `GOMODCACHE` point at existing caches (GK-094). At the root of a workspace (P-172: no `go.mod`, a `settings.gradle.kts` that includes gokotlin projects or holds the `gokt:projects` markers) `gokt` (the palette), `gokt tasks` and `gokt help <task>` list the Gradle tasks of every project by path (`:app-a:goktRun`, `:core:goktTest`; the plugin task `goktTasks` gives each task the path of its project), a typed path runs through the root's wrapper, `gokt sync` runs `./gradlew goktSync` of all projects (`gokt bind` and `gokt build` in each without a wrapper or plugin line), and `gokt doctor` checks the root's Go, plugin version, wrapper, `gradle.properties` and tool pins and prints one line per project; the commands there use the version that the root pins. `gokt build`, `run` and `test` stay per project. `GOKT_HOME` moves the cache. The JVM distribution (`./gradlew :cli:installDist`) is `cli/build/install/gokt/bin/gokt-jvm`. **Versions (ADR-0037, P-95, from 0.13.0-alpha):** the version in the plugin line of `build.gradle.kts` and the JitPack coordinates is `X.Y.Z` (no `v`: the root git tag), the Go versions (`go install …@vX.Y.Z`, `rt` in `go.mod`, `gokt --version`) have the `v`; `gokt init` and `gokt add` write both. A pin is read with one rule (`mavenVersionOf`): below `0.13.0-alpha` the version has the `v` of its tag (`0.9.0` and `v0.9.0` both mean `v0.9.0`), from there on it has none (`v0.13.0-alpha` and `0.13.0-alpha` both mean `0.13.0-alpha`), so existing projects keep working with either spelling.

`gokt` compiles a Kotlin project that lives in a Go module (`./gradlew :cli:installDist` makes `cli/build/install/gokt/bin/gokt-jvm`):

```
myapp/
  go.mod                  module example.com/myapp; require github.com/CaspianVahagn/gokotlin/rt (+ replace to a local rt), third-party modules
  gokt.yaml               optional: the project settings (below)
  src/main/kotlin/…       the sources (`source` in gokt.yaml)
  gen/                    generated Go (gitignore it; `gokt build` rewrites the whole directory)
  build/gokt/             binding cache (in a workspace: the one of the go.work, below; with the generated stubs of each set of Go packages, P-253), stubs, last-build (the digest of the last build and its program), source-facts (what the parse of each source said, P-206), request.json / response.json (the compile request of the native gokt and the JVM's answer, P-252a)
```

**`gokt.yaml`** (P-03, [ADR-0026](adr/0026-gradle-plugin.md) amendment) is the one place of the project settings, next to `go.mod`. `gokt` reads it, and so do the Gradle tasks (`goktBuild` and the others run `gokt` in the project directory): a build from the shell and from Gradle generate the same `gen/`. The file is optional, every key has a default, `gokt init` writes it with the defaults and comments:

```yaml
source: src/main/kotlin     # the Kotlin sources, relative to this directory (below the project, no ..)
bind:
  transitive: true          # bind the packages that the API of the imported ones names (one level, P-19); false: only the imported ones
  extra: [crypto/x509]      # Go import paths bound completely in addition: a type two levels away is opaque otherwise (Q156, Q220)
  ide: true                 # P-435: the IDE's stubs hold the root and first-level packages of every module that go.mod requires directly, before any import; false: only what the sources import
  nonNull: [charm.land/lipgloss/v2.Color, encoding/base64.StdEncoding]   # Go functions, methods (Type.Method) and package variables whose results are non-null in the stubs (P-160, ADR-0048)
build:
  tags: [fast]              # Go build tags (P-128): the binder, go run and go test get them; `--tags` and `GOKT_TAGS` win
prod:
  pgo: profiles/cpu.pgo     # the Go PGO profile of `gokt build --prod` (P-379 phase 2, ADR-0057), relative to this directory
  devirtualize: true        # the closed world of `gokt build --prod` (P-401, ADR-0057): direct calls for one-implementation types; false turns it off
program: genki              # the directory gen/cmd/genki of the program (P-149, GK-007): a Go identifier; default: the last segment of the package of fun main
dependencies:               # gokotlin libraries whose Kotlin sources are compiled with this project (P-145, ADR-0045)
  - path: ../genki-dsl      # a gokotlin project on disk, relative to this directory, may lie outside it
  - module: github.com/example/genki-sentinel@v0.2.0   # a gokotlin project published as a Go module: fetched with `go mod download`
```

**Stubs of the required modules for the IDE (P-435).** After `go get github.com/x/y` (or a hand-written `require`) the IDE offers completion and auto-import for `y` without an `import go.github.com.x.y...` line: `gokt bind` (`goktStubs`, and the stubs that a build leaves in `build/gokt/bindings`) also writes the stubs of the root package and the first-level packages (`y`, `y/a`, not `y/a/b`) of every module that `go.mod` requires directly. Not stubbed: `// indirect` requirements, `rt`, the modules of `dependencies:` (use their Kotlin API), `internal`, `testdata`, `vendor`, `example` / `examples` and `cmd` directories, `main` packages and packages that `go list` cannot load with the build tags. A module with more than 40 such packages gets its root package only (`gokt: IDE stubs of golang.org/x/tools: 150 packages are over the limit of 40, only the root package is stubbed (bind.extra names more)`; `bind.extra` binds a package completely whatever its size). A module that is not in the Go module cache (offline) is skipped with a note, never an error: `go mod download` it and bind again. These stubs are for the IDE only: the build binds what the sources import, so `gen/` and the build digest are the same bytes with and without them, and the files of the compile are written from the compile's own set. `bind.ide: false` in `gokt.yaml`, or `GOKT_IDE_STUBS=0` for one run, turns them off (the files are removed by the next `gokt bind`). Cost on a project with N direct requirements: one `go list -m all` and one `go list <module>/...` per module on every bind, plus the binding of the packages (cached per module version like any binding).

Only these keys exist (the generated tree is always `gen/`). The file is a small YAML subset (`key: value`, nesting by spaces, lists as `[a, b]` or `- item` lines, `- path: dir` items for `dependencies`, quotes, `#` comments); anything else, an unknown key or a wrong value is an error with the line (`gokt: gokt.yaml:3: unknown key 'bind.xtra'`, exit 1; a Gradle build fails with the same text). `bind.transitive` precedence: `--bind-transitive=<0|1>`, then the environment variable `GOKT_BIND_TRANSITIVE` (`0` or `1`), then `gokt.yaml`, then on. The file is an input of the build digest (P-04) and of the Gradle tasks (P-48). The `gokotlin { }` extension keeps only Gradle values (`version`, `goktHome`, task wiring); `gokotlin { sourceDir }` is a view of `source` and must not differ from it in a project with a `go.mod` (the task fails and says so).

- **Dependencies on other gokotlin projects (P-145, [ADR-0045](adr/0045-gokotlin-library-dependency.md)).** `dependencies:` lists gokotlin libraries; the project gets their *Kotlin* API (receiver lambdas, default arguments, sealed types and exhaustive `when`, `inline` functions), which `gokt export` and a Go import of the exported package could not give it. A library is a gokotlin project (a Go module with `go.mod`) without `fun main`; its sources are the `source` directory of its own `gokt.yaml`, its tests are not compiled. The library's packages are generated as more Kotlin packages of the one program (since P-198e compiled alone, cached and copied, see the next item): the Kotlin package `shop.dsl` is `gen/shop/dsl`, import path `<module>/gen/shop/dsl`. A `path:` entry is a directory (relative to the project, `..` allowed; the symlink or vendoring workaround is not needed any more); a `module: <go module>@<version>` entry is fetched with `go mod download -json` (so `GOPROXY`, `GOPRIVATE`, `GONOSUMDB` and `go.sum` / the checksum database apply, and a module already in the Go module cache needs no network): the module zip of a gokotlin project holds its Kotlin sources. The `module:` entries of the libraries' own `gokt.yaml` are followed, and Go's minimal version selection picks the highest version of each module in the whole graph; a `path:` entry stands in for a module of the same Go module path, like a Go `replace`, and `path:` entries are only honoured in the project that is built (one inside a library is an error). The Go modules that a library requires are added to the project's `go.mod` as `require` lines when they are missing or lower, its `// indirect` requirements included (P-238, GK-059: they are the versions the library was built against; without them the project selected older modules below the library's imports and bound other APIs, `Unresolved reference ...` in the library's sources). A module that is direct in a library goes in with `go mod edit -require`, one that every library marks `// indirect` as an `// indirect` line; `rt` and the project's own higher versions and `replace`s are left alone (`gokt: go.mod now requires a@v1, b@v2 (needed by the dependencies) and 3 modules that they require indirectly`). Then, before any `go.*` name is resolved or a Go package bound, `go mod download <those modules>` writes their checksums to `go.sum` when `go.mod` was just changed or `go.sum` lacks the `go.mod` or code checksum of one of them (GK-080: a `GOFLAGS` without `-mod`, `-buildvcs=false` in a container, makes the binder's `go list` `-mod=readonly`, which needs them); a project whose `go.mod` and `go.sum` are complete runs no go command for this. When the download fails (offline and the modules are not in the Go module cache, a version that does not exist) the build stops with one line and exit 1, before binding and compiling: `gokt: go.mod and go.sum are incomplete for the dependencies: go mod download failed: <go's first error>; build again when the Go proxy can be reached (offline, the modules must be in the Go module cache)`. `go mod tidy` is not the advice: before `gen/` exists it would remove the requirements again. After a successful build of a project with dependencies, or of any project whose `go.sum` lacks the module hash of a direct, not replaced requirement of `go.mod` (`rt` after `rm go.sum`, P-264, GK-099; a project whose `go.sum` is complete runs no go command for this), `go.mod` and `go.sum` are completed for the packages of `gen/` (P-179, GK-041): the indirect requirements of those modules and their checksums, through `go list -mod=mod -deps ./gen/...` (with `-test` for `gokt test`, with the build's tags), so `go build ./gen/cmd/<program>` works right after `gokt build`, without `go mod tidy`; nothing is removed and a complete `go.mod` is not touched (`gokt: go.mod now lists the indirect requirements ...` when it was written, `gokt: go.sum now lists the checksums of the Go modules of the generated packages` when only `go.sum` was). Offline (`GOPROXY=off`) this works when the modules are in the Go module cache; a module that cannot be had is a warning, not an error (`gokt: warning: go.mod and go.sum could not be completed ...`, gen/ is complete, `go build` will ask for `go mod tidy`), and the next `gokt build` tries again. Boundary rules, each an error with the place: a project file that uses an `internal` declaration of a library (a call, constructor, property, enum entry, callable reference, class literal, `is` / `as` check, annotation, or a type wherever one is written, type arguments included: `HiddenMode.FAST`, `List<Hidden>`, P-171; `@PublishedApi internal` reached through the body of a public `inline` function is fine, as in Kotlin; not seen: a library's `internal typealias`, whose uses the IR only knows expanded, and an `internal const val` folded into an annotation argument); a Kotlin package declared in the project and a library or in two libraries; a library with `fun main`; `import go.<module>` (or a qualified `go.<module>...` name in the code) of a Go module that is also a gokotlin dependency (use its Kotlin API: a Go import would be a second copy of its types). A library's `@GoEmbed` resolves against its own `src/main/resources` and the files go next to its package in the project's `gen/` (P-175, see Embedded files). The build digest includes the sources and resources of `path:` libraries and the resolved versions of `module:` ones, so a change in a library rebuilds the project; the IDE model gets the library sources as read-only source roots (`build/gokt/dependencies.txt`, docs/ide.md), and a `path:` library that is a project of the same Gradle build as a module dependency on that project instead (P-189), so its files belong to one IDE module. Not yet: a library's `bind.extra` and `build.tags` (set them in the project), and its Go `//line` paths are absolute for a `module:` library. Examples: `tests/e2e/library_dependency`, `tests/e2e/library_embed`.
- **How a library is built: once, cached, copied into `gen/` (P-198e, [ADR-0045](adr/0045-gokotlin-library-dependency.md) B').** The project does not compile a library's sources with its own: each library is compiled alone (its Kotlin packages, multi-package Go names, `internal` exported) into a **library cache** entry, and the project is analysed against the library's **header** (its API with the Go names the library's compile chose, `inline` bodies and default expressions kept, other bodies dropped). The library's Go is then copied into the project's `gen/` with the project's import paths (`<module>/gen/shop/dsl`) and `//line` paths (relative to the Go file when the library lies below the project, else absolute, as before), so `gen/` keeps its layout and `go build` sees the same packages. The cache is `build/gokt/cache/libs/` of the workspace (the one of `go.work`, shared by its projects, else the project's own) and its root holds a `go.mod` (`module gokt-cache.invalid`, P-420, written again when missing) so that `go test ./...`, `go vet ./...` and `go build ./...` of the project stop at it: the Go of an entry imports the placeholder paths of library mode and does not build where it lies; an entry is keyed by the library's sources, resources and `gokt.yaml`, the compiler, the `gofmt` of the build, the binding stubs the library reaches (its `go.*` imports and what their stubs name), the build tags, the `//line` policy (`--debug` is another entry), the entries of the libraries it uses and the **demand** of the program: the helpers only a program asks for (the key struct of a library data class it uses as a map key, the Go function of a library `inline fun` it names as `::f`, the helper of a default argument it leaves out). A second program of the workspace with the same library and the same demand, or the next build after a change in the program only, runs no compile of the library. A changed demand compiles the library again for it (the project remembers its last demand in `build/gokt/library-demands`, so a build compiles the program once unless its use of a library changed). `gokt build --no-cache` compiles the libraries without reading the cache (the same steps, the same bytes; the entry is written again). A library uses the headers of the libraries it lists in its own `dependencies:` (transitively), so a library that uses a library it does not list is an error now, and so is its use of an `internal` declaration of another library. Warnings of a library are printed on every build with the library's name in front and paths below the library (`path: ../lib: src/main/kotlin/shop/dsl/Cart.kt:4:1: warning: ...`). The copy is done by `gokt-relocate`, a small Go program that the compiler builds with the `go` on the PATH into the cache on first use (once per workspace and Go: a fraction of a second, about 3 s with an empty Go build cache). What it buys: genki's `app/` builds 2.5 s faster cold and 1.6 s faster warm after a change of the program only; after a change of the library the build is about 4 s slower than before, the library and the program being two compiles (Q936). Differences from building the library with the project (before P-198e): a library's Go may have more `rt.OrEmpty` guards and nil prologues (it assumes every reachable class and function may meet Go, not only the ones this program hands to Go), names of the program-only helpers may differ, and a program subclass of a library class does not see the library's `private` member names (Q908). What works as before (P-198f): a library's `@file:GoBuild` files (the header of each keeps its constraint, see Build constraints), its `@GoEmbed` files (also in a test build of the project), a `module:` library read from the read-only Go module cache (nothing is written next to its sources; absolute `//line` paths), and the error for a use of a library's `internal` declaration (the same text at the project's `file.kt:line:col`). A warning in a library's `inline` body or default is printed once, by the library's compile, not again for its header. A library whose constrained files have different `internal` exports lists those of every variant in `gen/.gokt-marks` (before, the last selection's). `gokt export` keeps compiling the library sources with the project: it compiles once per export, and its check of exported names (`--export-check`, ADR-0030) covers the library's packages too, which library mode does not do (Q934).
- A library sees only the libraries its own `gokt.yaml` lists (P-198e, Q932): a use of an unlisted library is an unresolved reference, and when another library of the build declares that name (or a package that starts with it) the build adds `path: ../top uses path: ../base (base.shout) but does not list it: add "path: ../base" to the dependencies of ../top/gokt.yaml` (P-397); a name that no library provides gets no hint.
- `gokt build` finds `go.mod` from the working directory upwards, and stops at the first directory with a `gokt.yaml` (P-178, GK-040): that directory is the project, and without a `go.mod` it is an error (`gokt: app/gokt.yaml found but no go.mod in app/: a gokotlin project is a Go module, run go mod init <module> in ...`, exit 1), never a build of the project of a parent directory. Every command that works on a project (`build`, `run`, `test`, `bind`, `stubs`, `clean`, `export`, `api-dump`, the native `gokt`) searches the same way; when the project directory is not the working directory, or with `--verbose`, the command prints `gokt: project <directory>` first. When a `go.work` that the Go tools would use in the project (the nearest one at the project or above it, or the file `GOWORK` names; `GOWORK=off` none) does not `use` the project directory, every build prints one warning with the line to add (P-239, GK-093): ``gokt: warning: /repo/go.work does not use this project, so go build, go vet and gopls in /repo/examples/demo stop with "main module ... does not contain package"; add the line `use ./examples/demo` to it (gokt builds with GOWORK=off and does not need it)``. gokt does not change the file (`gokt add` writes the line for the projects it creates). It binds the Go packages the sources import (`import go.strings.*`, `import go.github.com.google.uuid.*` for a module in `go.mod`) with `gokt-bind`, generates the stubs, compiles to `gen/` and prints the diagnostics (`src/main/kotlin/Main.kt:2:16: error: ...`, exit 1, nothing generated). Bindings are cached per package; the `gokt: bind cache hit|miss <package>` lines on stderr are shown with `GOKT_VERBOSE=1` only (P-87). The key of a package is the set of Go modules of its import closure (path and version, a local `replace` by the content of its directory), the Go version, the `gokt-bind` binary, the tags and `GOFLAGS` / `GOTOOLCHAIN` / `GOPROXY`, not the project's `go.mod` itself (P-183, GK-042): the projects of a workspace (`go.work` that lists them in `use` lines, as `gokt add` writes it) share one cache, `build/gokt/cache` next to that `go.work`, so the second program that uses a library binds nothing that the first one bound with the same module versions (`gokt: binding cache <dir> (shared by the projects of <go.work>)` with `--verbose`). A project that no `go.work` lists keeps its own `build/gokt/cache`. A package of the project's own module, a project with a `vendor` directory or a `GOFLAGS` with more than `-mod=mod` / `-mod=readonly` are keyed by the project's `go.mod` as before. The library's Kotlin sources are still analysed and generated again for every program that uses it (ADR-0045, A: their Go is generated with each program's import paths).
- `gokt build` does nothing when no input changed since the last successful build (P-04): it keeps a digest of the Kotlin sources, `go.mod`, `go.sum`, the files of every local `replace` target of `go.mod`, the dependencies (P-145), the gokt jars, the Go version, `--debug`, `--bind-transitive`, the Go build tags, the mode, the profile and `prod.devirtualize` of `--prod` / `--pgo`, and the environment variables `GOFLAGS`, `GOTOOLCHAIN`, `GOPROXY` in `build/gokt/last-build`, together with a digest of `gen/`. Equal digests and an untouched `gen/` print `gokt: gen/ is up to date` and exit 0 without running `go` at all (`go build` / `go vet` are not part of `gokt build`); a missing or edited file in `gen/` rebuilds. `--no-cache` builds anyway. The mtime of a file is not an input, its content is. What the layout reads from each source (its package, `fun main`, its `go.*` names) is kept by content in `build/gokt/source-facts` (P-206): a build with nothing to do parses no file (about 0.2 s in a fresh JVM instead of 0.6 s on a 49-file project), an edit parses the edited file; a missing or damaged file, or another gokt, means a parse, never another result. The native `gokt` makes this decision itself and starts no JVM (P-251, [ADR-0033](adr/0033-native-gokt-launcher.md) amendment): it computes the same digest and prints the same lines, in about 10 ms instead of 0.2 to 0.3 s. With a toolchain from P-252a on, the native `gokt` resolves the project itself (the layout, `gokt.yaml`, the dependencies including `module:` ones, `go.mod` and `go.sum`, the go.work warning, the Go version check) and hands the JVM a compile request (`build/gokt/request.json`; the JVM answers in `build/gokt/response.json` with the program and the Go package of every Kotlin package, which need the parse): the JVM only compiles, and the record of the build names the program, so `gokt run` with nothing to compile builds and starts the program without a JVM, and `gokt test` with nothing to compile runs `go test` without one ([ADR-0033](adr/0033-native-gokt-launcher.md) amendment P-252). From P-252b `gokt build --debug`, `gokt debug`, `gokt export`, `gokt api-dump` and `gokt api-check` go the same way: the native `gokt` builds (or skips) through the request, then builds the debug binary and starts Delve, packages the export tree (staging directory, `go.mod`, `api.txt` through `gokt-api`, README, `--check`) or runs `gokt-api` itself, with the same files, lines and exit codes; `api-dump --dir` / `api-check --dir` start no JVM at all. From P-253 the native `gokt` binds the Go packages of the build too (`go list`, `gokt-bind` and the binding cache, with the same keys as before) and writes their Kotlin stubs to `build/gokt/bindings` (or `build/gokt/compile-stubs` when the tests that are not compiled need more packages, P-173); the request names the stub files and the JVM runs no Go tool for the binding. The stubs of each set of Go packages are generated once and kept in the binding cache (`stubs/`), so a build whose packages did not change copies finished files, and only files whose bytes changed are written (P-188). The stubs, the messages (`gokt: bind cache hit|miss` with `GOKT_VERBOSE=1`, `bind.nonNull` warnings, `transitive binding skipped`) and the cache entries are the ones the JVM wrote before. `--no-cache` compiles anyway; a toolchain from before P-252a (it gets the command line as before, and only a build with nothing to do is decided natively) and compiler jars that are not downloaded yet start the JVM as before. A toolchain that reads another request format is refused in one line that names the `gokt` to use. From P-260 the binder and the stub generator exist only in the native `gokt` ([ADR-0033](adr/0033-native-gokt-launcher.md) amendment P-260): a toolchain that reads compile requests compiles only with the stubs of the `gokt` of its own version, so a `gokt` refuses such a toolchain of another version before it starts a JVM (`gokt: this gokt (Y) writes the stubs of gokotlin Y, the compiler is gokotlin X: use gokt X (go install …/gokt@X)`, exit 2; a build with nothing to do still ends without a JVM), and the toolchain refuses a request without stubs (exit 2, one line that names both versions).
- **`gokt build` type-checks the Go it generated (P-426, [ADR-0058](adr/0058-typecheck-generated-go.md)).** After the compile (and the `go.mod` completion) the native `gokt` runs `gokt-bind -check ./gen/...` (`./gen/...` with the `_test.go` files for `gokt test`): `go/types` checks the generated packages from source, their dependencies come from the export data of the Go build cache, so a warm build pays about 0.15 to 0.25 s and a cold one compiles what `go build` compiles next anyway. Generated Go that does not type-check is a compiler bug, not a problem of your sources: `gokt: internal error: the compiler generated Go that does not type-check ...`, then at most 10 lines `gen/cmd/app/Main.go:20:32: <Go message> (Kotlin: src/main/kotlin/app/Main.kt:5)` (the Go position, the Kotlin line of the `//line` directive above it), a request to report it, exit 1; the failed build is not recorded, so the next build compiles and checks again. `GOKT_TYPECHECK=0` skips the check (an emergency: `go build` then reports what it reports). A `go.mod` that could not be completed, or a gokt-bind that cannot run, skips the check with a warning. The packages of the gokotlin libraries are generated into `gen/` with the program and are checked with it; the check never changes `go.mod`.
- **`gokt build --prod`, the release build, and PGO (P-379 phase 2, [ADR-0057](adr/0057-closed-world-prod-build.md)).** `--prod` (also `gokt run --prod` and `gokt test --prod`) compiles the program as a closed world (next item, `prod.devirtualize`, on by default) and copies the project's Go PGO profile, `prod.pgo` of `gokt.yaml` (a file relative to the project; a missing file is `gokt.yaml:<line>: prod.pgo: no profile file '<path>' ...`, exit 1), to `gen/cmd/<app>/default.pgo`, where `go build` (`-pgo=auto`, the default) finds it and inlines and devirtualises the hot calls of the profile. One profile per project: every main package below `gen/cmd` gets the same file. `--pgo=<file|off>` (on `build`, `run` and `test`; a file is relative to the working directory) names the profile of one build, with or without `--prod`; `off` beats `prod.pgo`. There is no top-level `pgo` key and a dev build never reads `prod.pgo`: PGO is opt-in per build. A build without a profile removes `default.pgo` again, so `go build ./gen/cmd/<app>` after a dev build is not silently PGO. The mode and the bytes of the profile are part of the build digest (`build/gokt/last-build`), so prod after dev, dev after prod and an edited profile each build again, and `gen/` is the same bytes every time for the same mode and profile. `--prod` without a profile and with `prod.devirtualize: false` builds as a dev build and says so; `--prod` with `--export-check` is a usage error (exit 2: a library built for export is never a prod build); `--prod --debug` is allowed. A profile is a `go tool pprof -proto` file: collect it from the running program (`-cpuprofile`, `net/http/pprof`), merge several with `go tool pprof -proto a.pgo b.pgo > cpu.pgo`; Go ignores entries that no longer match, so re-collect it per release. Measured (P-379): goktmark about -5 % ns/op, gokt-realworld nothing (SQLite and `net/http` dominate), `go build` +6 to 7 %. Gradle: `goktBuildProd` (the inputs of `goktBuild` plus the profile file). E2e `prod_pgo`.
- **The closed world of `--prod` (P-401, [ADR-0057](adr/0057-closed-world-prod-build.md) kind (b)).** A prod build also compiles the program as a closed world: every Kotlin interface and open / abstract / sealed class is a Go interface (ADR-0002), and a call on a receiver whose static class has exactly **one implementation** `K` in the build is a direct call of `K`'s method, `recv.(*K).M(args)` instead of `recv.M(args)`, which Go can inline. `prod.devirtualize: false` in `gokt.yaml` turns it off (the setting is part of the build digest, like the profile). On by default; `gokt test --prod` closes over the main sources, the tests and the fixtures, so a fake in a test is one more implementation and its interface keeps its calls (the `gen/` of main code then differs from that of `gokt build --prod`).
  - *Implementations* are computed from the lowered IR of the program's compile: every class below the type that can have instances (a concrete class, an object, a companion, an enum, an anonymous object, a local class, a value class), plus the func type of a `fun interface` a lambda is SAM-converted to (also for its superinterfaces). The direct call needs a nameable `K`: a final, non-generic class or a non-companion object of a main source.
  - *Never closed* (the type keeps every interface call): a Go type or Go interface (binding stubs); a generic class or interface; a type of a library (`path:` / `module:`: a library is compiled as in dev, against no closed world, and the program sees it through its header); a subtype of `Throwable`; a type declared or implemented in a `@file:GoBuild` file; an export (`gokt export`, `--export-check`, which `--prod` refuses anyway) and library mode have no closed world at all.
  - *Where the call stays an interface call* although the type is closed: when `K` is in a package other than the caller's and the interface's (naming it there would add an import edge that can close a cycle); when an argument is not inert (a call, an index, a division, a receive...: the interface call panics on a nil receiver after evaluating the arguments, and Go leaves the order of the assertion against the argument calls open, so only arguments without effects allow it). An unexported `K` of the interface's package is named through an exported alias generated next to it, `type BlockReaderImpl_ = blockReaderImpl`.
  - *Same behaviour*: every Go type, signature, struct and name is the same as in dev (only the call expressions change, plus the alias above), `//line` positions are the same, and a nil receiver fails as before: the assertion of a nil interface (`... is nil, not *K`) is converted to the `NullPointerException` of the interface call's nil dereference, with its message (see Runtime panics as exceptions); a value that is not a `K` (which the closed world rules out) would be a `ClassCastException`, never the wrong method. Go code that recovers such a panic itself sees Go's `TypeAssertionError` text instead of the nil-dereference text.
  - A Go interface among the supertypes keeps nothing open (owner 2026-12-20, Q1030): `interface Label : fmt.Stringer` with the one class `Tag` gets direct calls of its Kotlin members; Go code that holds the value as a `fmt.Stringer` calls `String()` through its own interface as before, and a Kotlin call of the Go method (`l.string()`) stays an interface call.
  - *Stated hazard*, the only one (like reflection): hand-written Go in the module that implements a Kotlin interface (its marker method `IsX_()` is exported) and hands such a value to Kotlin code is not seen by the closed world (Q990); such a project sets `prod.devirtualize: false`.
  - `GOKT_VERBOSE=1` prints `gokt: closed world (--prod): N direct calls; skipped: ...`. Measured on goktmark (P-401, paired medians of 14 to 16 interleaved rounds against `--prod` without the closed world, `_data.md` / README `-gfm`): -2.1 / -2.0 % alone (a second run -2.1 / -4.2 %), -3.8 / -3.0 % on top of the same PGO profile, -6.3 / -10.5 % for both against a plain build; 125 direct calls, the hottest those of `text.BlockReader` (ADR-0057 "Amendment: rule 2 dropped"). A first form through a generic `rt` helper gained nothing and lost 1 to 3 % with PGO; the plain assertion is one compare. Golden cases `prod_*`; every golden case is also built prod and compared with its dev run (`./gradlew goldenProdTest`).
- `gokt build --export-check` (P-37) builds as a library whose exported Go names are a promise: an exported overload or a numbered exported name is an error ([Export to Go](#export-to-go-p-37-adr-0030)); the generated files are the same, and the flag is part of the build digest.
- A plain `gokt build` of a library (P-300, GK-110): a project without a top-level `fun main` (tests do not count) warns at an exported overload whose Go names are mangled, with the text of the `--export-check` error (`exported overload `show` has the Go names Show_Int, Show_String: name all but one with @GoName`). The build goes on with the mangled names. A program (the project has `fun main`) is silent, so are overloads that are `private` or `internal` (in a project of one Kotlin package) and an overload after `@GoName` on all but one. `--export-check` keeps the error.
- `gokt api-dump [--out api.txt] [--dir <dir>]` and `gokt api-check [--api api.txt] [--dir <dir>] [--strict]` (P-43) write and check the exported Go surface of a library ([Export to Go: stability](#stability-apitxt-p-43)). Without `--dir` the project is built with `--export-check` first and `gen/` is described; with `--dir` that directory is described as it is (no Kotlin needed).
- `gokt export --out <dir> [--no-line] [--check]` (P-44) writes the library as a self-contained Go module tree for Go developers ([Export to Go: distribution](#distribution-gokt-export-p-44), [export.md](export.md)).
- `gokt run [-- args]` builds and then runs `go run ./gen/cmd/<name>`, forwarding stdout, stderr and the exit code.
- **A failed build leaves `gen/` as it was (P-451).** The compile writes into a staging directory next to `gen/` (`.gen-staging-<n>`, removed afterwards; Go ignores it), and `gen/` gets the new files only when the compile succeeded: after a compile error `gofmt`, `go vet` and the IDE still see the last good packages. An interrupted build leaves `gen/` alone too (its staging directory is removed by a later build). The exception is the internal error of the type check below, which checks the new Go in `gen/`.
- An unresolved `go.` import whose words are those of a module of `go.mod` names the module's Kotlin package (P-451): `import go.github.com.nats_io.nats_go.connect` says `... the Go module github.com/nats-io/nats.go is the Kotlin package go.github.com.nats_io.nats.go`.
- `gokt clean [--all]` (P-03) removes `gen/` and `build/gokt`, but keeps the built `gokt-bind` binary and the binding cache (building `gokt-bind` costs seconds and `go install` may be offline); `--all` removes those too. The shared cache of a workspace (`build/gokt/cache` next to its `go.work`, P-183) belongs to no project and is left alone by `gokt clean` in a project below it; `gokt clean --all` in a root project that is listed in its own `go.work` (`use .`) removes it, as before. Sources, `go.mod` and the rest of `build/` are never touched; `gokt clean` then `gokt build` reproduces `gen/` byte for byte.
- `gokt bind` writes the Go binding stubs to `build/gokt/bindings` without compiling (`gokt stubs` is the older name and stays an alias; the Gradle task `goktStubs` and the IntelliJ plugin call it). The stubs cover the `go.*` imports of the tests (`src/test/kotlin`, `test` of `gokt.yaml`) too, which the IDE analyses with the sources (P-173): a Go package that only a test imports resolves there. `gokt build` still compiles with the stubs of the sources alone (a package of the tests is not needed and cannot change the program), and afterwards writes the stubs of sources and tests to `build/gokt/bindings` again, so a build does not take the tests' stubs away from the IDE. When only the packages of the tests cannot be bound, `gokt bind` writes the stubs of the sources and prints a warning; `gokt test` fails on it. `--bind-transitive=<0|1>` (build, run, debug, bind) switches the binding of the packages that the API of the imported ones names (P-19, Q220); the flag wins over `GOKT_BIND_TRANSITIVE`, which wins over `bind.transitive` of `gokt.yaml`.
  `gokt bind --out <dir>` (P-682, [ADR-0067](adr/0067-ide-model-without-gradle.md)) writes to `<dir>` and nothing into the project, for an IDE model without a Gradle build: `bindings/` (the same stubs), `stdlib/` (the stdlib sources of the toolchain), `dependencies.txt` (the source directories of the `dependencies:`), `sources.txt` (the project's own: `main`, `fixtures` or `test`, a tab, the path) and the binding cache. What the bindings need that `go.mod` or `go.sum` lacks goes into copies of the two in `<dir>/module` (a note says so); the project's files stay as they are. `<dir>` must lie outside the project and be new, empty or from an earlier `--out`. An unchanged second run writes and downloads nothing.
- `gokt --version` prints the gokt version and the Kotlin version it embeds (the native launcher prints its own, and a line when the project pins another release); `gokt --help` and `gokt <command> --help` list every command with its options. Exit codes: 0 ok, 1 project or compile error (no `go.mod`, no sources, diagnostics, a package that cannot be bound), 2 usage error (unknown command or option, missing value) or an internal compiler error; `gokt run` and `gokt debug` return the exit code of the program.
- `gokt build --debug` writes absolute `//line` paths and builds `build/gokt/debug/<name>` with `-gcflags=all=-N -l`; `gokt debug [--listen host:port] [--break File.kt:line]... [-- args]` starts headless Delve on it with those breakpoints set (S8-08, docs/debugging.md, ADR-0011). With the native `gokt` and a toolchain from P-252b on, Ctrl+C (or a termination request) to `gokt debug` reaches Delve, which ends the program, and `gokt debug` exits with Delve's code (130 when Delve itself was ended by a signal).
- Every Kotlin package is a Go package (S8-02): `a.b` is `gen/a/b`, import path `<module>/gen/a/b`, package name `b`. The program is the Kotlin package of the one file with a top-level `fun main` (any modifiers, `suspend fun main` too; read from the parsed file, P-205, so a `fun main` in a comment or string does not count; `gokt add` and the Gradle plugin's `goktRun` / `goktDebug` selection agree, P-206: `gokt add` (also as `gokt-jvm add`, which runs the native `gokt` since P-252d) and the plugin, which have no Kotlin parser, read the tokens `fun main(` at the top level of the file outside comments, strings, character literals and brackets, not right after `=`; the corpus `tests/main-detection` checks them against the parse, they differ only on a named anonymous function inside an expression, `val f = 1 + fun main() {}`, which does not compile): `package main` in `gen/cmd/<last segment of its Kotlin package, or the module name>` (a file without `package` is only allowed there). `program: <name>` in `gokt.yaml` names that directory `gen/cmd/<name>` instead (a Go identifier, so `go build ./gen/cmd/genki` yields a binary `genki`; P-149, GK-007). Other packages are importable libraries: their public declarations are exported (`newMux` is `server.NewMux()`). `internal` is exported when the project has several Kotlin packages (Go has only the package boundary), and so is a `protected` member (P-328: a subclass in another package calls or overrides it; `protected` constructors excepted), `private` is not. Two files with `fun main` (also in different packages), a package that uses the program's `main` package, and packages that use each other in a cycle are errors (Go cannot import `main` and forbids import cycles). A class may extend an open class, or implement an interface with default method bodies, of another package: the pieces of the class model that it needs are exported in such a project (`InitShape`, `SetShapeSelf`, `Shape_Describe`, see [Export to Go](#export-to-go-p-37-adr-0030), P-41, Q174). An `object` of another package can be tested with `is` / `->` in a `when`: in a project with several Kotlin packages the Go type of a public object is exported as `<Name>Type` (`model.MissingType`; the value is `model.Missing`), single-package output is unchanged (ADR-0013).
- `gokt init [dir] [--module <go module path>] [--name <app>] [--force] [--local-rt <checkout>/rt]` (S8-07) writes a minimal project: `go.mod`, `settings.gradle.kts` / `build.gradle.kts` applying the gokotlin Gradle plugin (S8-06, `docs/ide.md`), a Gradle wrapper, `gokt.yaml` (the defaults, commented; `program:` and `dependencies:` are there as commented examples, P-168, GK-037), `src/main/kotlin/Main.kt` (one `go.strings` import), `src/test/kotlin/MainTest.kt` (one `kotlin.test` case, run by `gokt test` and `goktTest`, P-90), `gradle.properties` (the configuration cache on, P-91), `.gitignore`, `.run/` (`goktRun`, `goktDebug`), a README. It ends with the next step, `gokt run` (Go 1.26 on `PATH`; the Gradle alternative `./gradlew goktRun` needs JDK 25, P-90). It refuses a non-empty directory without `--force`; a missing `--module` becomes `example.com/<directory name>` (said in the output). Default setup: the published artifacts (`docs/release.md`; `--gokt-version vX.Y.Z` picks the release, `--maven-local` adds `mavenLocal()` for the release dry run); `--local-rt` depends on a checkout and says so.
- `gokt init <dir> --workspace [--module <prefix>]` (P-169) writes the root of a Gradle build for several gokotlin projects, and no project itself: `settings.gradle.kts` (the plugin's `pluginManagement`, the repositories of every project, and the marker block `// gokt:projects begin` / `// gokt:projects end` that `gokt add` writes `include(...)` lines into), a root `build.gradle.kts` that declares the plugin once with `apply false` (so all projects share one plugin and one warm compiler), the wrapper, `gradle.properties` (configuration cache, and `gokt.modulePrefix`, the `--module` prefix; `example.com/<directory name>` without it), `go.work` (for gopls, and `go vet work` in the root after a build, which vets every project; `go vet ./...` fails there, the root is no module, Q522; gokt and the Gradle tasks build each project on its own with `GOWORK=off`), `.gitignore`, a README. No `go.mod`, `gokt.yaml` or sources.
- `gokt add app <name> [--uses <lib>,<lib>] [--module <path>]`, `gokt add lib <name> [--module <path>]` and `gokt add dep <project> <lib>...` (P-169, P-170) work in the root of a Gradle build or any directory below it (the build is the nearest `settings.gradle.kts` upwards). `app`/`lib` create `<name>/` next to the root: `go.mod` (module `<prefix>/<name>`; the prefix is the root project's module path, else `gokt.modulePrefix`, else `example.com/<root directory>`; the `rt` require and a local `replace` are those of the root), `gokt.yaml` (`program: <name as a Go identifier>` for an app, `app-a` is `app_a`; `dependencies: - path: ../<lib>` per `--uses`), `build.gradle.kts` (the plugin without a version when the root declares it, else with the version and the repositories), `src/main/kotlin/Main.kt` and a test for an app, `src/main/kotlin/<name>/Library.kt` (package `<name>`, one public function) and a test for a library, and `.run/<name>-goktRun` / `-goktDebug` configurations for an app. Then `include("<name>")` goes into the settings' marker block and `use ./<name>` into the one of `go.work`; a file without markers gets them appended once, and `go.work` is created when missing (with `use .` when the root is a project itself). The `go` line of `go.work` is the newest `go` directive of the modules it uses, in Go's version order (`1.26 < 1.26rc1 < 1.26.0 < 1.26.1`; P-186, GK-049: Go refuses a workspace whose line is older than a module's, `module . listed in go.work file requires go >= 1.26.0`): a new `go.work` takes it, an existing one is raised when a project is added (never lowered; one without a `go` line gets one), and the output says so (`go.work: use ./app1, go 1.26.3 (the newest go line of its modules; it was 1.26.0)`). A root project stays as it is (P-170): its `gen/` and build digest do not change, and its sources are `src/main/kotlin`, which the new directories are not part of. `dep` adds `- path:` lines to the `dependencies:` of an app's `gokt.yaml`, after its items, keeping comments and order (`.` names the root project: `gokt add dep . core` writes `- path: ./core`); a listed one is a no-op. Refused, with nothing written (exit 1): an existing directory (use `gokt add dep` for an existing project), a library named by `--uses` or `dep` that is a program (`fun main`), `dep` for a library project (`path:` dependencies count only in the built project, ADR-0045), a `dependencies:` value that is not a block list, markers that are not one begin/end pair (the message prints the lines to add by hand), a Groovy `settings.gradle`, a directory outside any Gradle build, a nested Gradle project that the build's settings do not include. A name is letters, digits, `-`, `_`, `.`; `build`, `gen`, `src`, `gradle`, `buildSrc` are reserved, and a library name must be usable as a Kotlin package (no keyword, not `kotlin`, `go`, `main`, ...); exit 2. The native `gokt` writes the same files and text (launcherCheck). To share code of an existing app: `gokt add lib core`, move the shared packages from `src/main/kotlin` into `core/src/main/kotlin` (by hand; gokt moves no code), `gokt add dep . core`. `gokt add app|lib <name> --move-root <dir>` (P-174) first moves the root project into `<dir>/`, so that the root becomes a workspace: `go.mod`, `go.sum`, `gokt.yaml`, `api.txt`, `src/` (and the top directories of `source:` / `test:`), `gen/` and `build/` move (with the file system, not `git mv`; `git add -A` records renames); the root `build.gradle.kts` is split into a root that declares the plugin once (`apply false`, the version of the old line or the catalog alias) and `<dir>/build.gradle.kts` (the old script, applying the plugin without a version, its relative `file("...")` paths rewritten); relative `replace` targets of the moved `go.mod` and `path:` entries of the moved `gokt.yaml` get one `../` more, and the `path:` / `replace` of the other projects that pointed at the root (`..`) point at `<dir>`; `.run/` tasks become `:<dir>:goktRun` (`goktRun.run.xml` is `<dir>-goktRun.run.xml`), anchored `.gitignore` patterns of moved entries get a copy below `/<dir>/`, `gradle.properties` gets `gokt.modulePrefix=<old module path>`, `go.work`'s `use .` is `use ./<dir>`, and `settings.gradle.kts` includes `<dir>`. `--uses <dir>` names the moved root. Refused with nothing written (exit 1): no `go.mod` in the root (a workspace already), `<dir>` exists, a root script that cannot be split (no or several plugin lines, a version that is not a literal, `apply false` there already, other code on that line, `allprojects` / `subprojects`, no `build.gradle.kts`), `source: .`, Go code of the root module outside the moved entries (`tools/gen.go`: move by hand), broken markers; a bad `<dir>` or `<dir>` equal to the new name is exit 2. Other path forms of the build script (`files(...)`, `fileTree(...)`, `"$projectDir/..."`) are not rewritten; IDE state (`.idea/`) is left alone.
- In a build of several projects (P-169), `./gradlew goktRun` (by name) runs the programs one at a time and skips a library (`:core:goktRun skipped: this project is a library`); started in a project's directory, or in a root that is a program itself, it runs that program only (`./gradlew :app1:goktRun` runs another one). `goktTest`, `goktBuild`, `goktSync` run in every project. A project of a workspace takes the plugin version, the wrapper and `gradle.properties` of the root of the build; the native `gokt` finds them there too.
- `gokt run [-- args]` (P-167, GK-032) builds the program, then starts it with the arguments and exits with the program's exit code: `exit(3)` in the program ends `gokt run` with 3, and no `exit status 3` line is printed. The codes that gokt itself returns are 1 (a build that failed, before the program starts) and 127 (`go` is not on `PATH`).
- `gokt-jvm` runs the native `gokt` for every command but `help` and `version` (P-252d for `init`, `add` (also `--move-root`) and `clean`; P-252c for the rest, [ADR-0033](adr/0033-native-gokt-launcher.md) amendment P-252): the project is resolved, bound and checked once, by the native `gokt`, so `gokt-jvm build` writes the same `gen/`, prints the same lines and exits with the same code as `gokt build`. The arguments, the working directory, the environment and the exit code are passed on; for `build`, `run`, `test`, `bind`, `debug`, `export`, `api-dump`, `api-check` and `sync` the native `gokt` hands each compile back to the `gokt-jvm` that started it (a loopback connection with a random token), so the compiler is the one of that `gokt-jvm`, not the version the project pins. `--help` of a command is printed by `gokt-jvm` itself (the same text). The binary is the first of: `GOKT_NATIVE` (its path); when `gokt-jvm` runs from `<checkout>/cli/build/install/gokt`, the checkout's `gokt/` built with `go build` into `<checkout>/build/gokt-native` (Go rebuilds it only after a change); `~/.gokt/bind/<version>/bin/gokt` (`GOKT_HOME`), the directory of this release's Go tools; `gokt` on `PATH` when `gokt --version` names the same version (another release's `gokt` is not used); else `gokt-jvm` installs it there with `go install github.com/CaspianVahagn/gokotlin/gokt@<its version>` (`gokt: installing the native gokt vX.Y.Z ...`), from the Go module cache first (the cache as a `file://` proxy), then through the proxy. When that fails, or without `go`, the command prints one line and exits 1: `gokt: gokt-jvm build runs the native gokt, which is not installed: go install github.com/CaspianVahagn/gokotlin/gokt@vX.Y.Z (or set GOKT_NATIVE to its path)`.
- `gokt-jvm` finds `gokt-bind` itself (P-85): the checkout's `bind/` when it runs from `<checkout>/cli/build/install/gokt`, otherwise `go install github.com/CaspianVahagn/gokotlin/bind@<its version>` into `~/.gokt/bind/<version>/bin` (shared with the native `gokt`); `GOKT_BIND_DIR` names a `bind` module instead. `GOKT_BIND` names a built `gokt-bind` instead (the Gradle plugin sets it), which needs no `bind` sources. Go modules must be reachable (module cache, or the network): set `GOPROXY=off` to stay offline.

**The compiler daemon: `gokt serve` (P-254, [ADR-0032](adr/0032-warm-compiler-and-preanalysed-stdlib.md)).** `gokt build`, `run`, `test`, `debug`, `export` and `api-*` compile in one warm compiler JVM per user and toolchain, which the native `gokt` starts when none runs and which every caller shares: the shell, the Gradle tasks (they run `gokt`) and the IDE sync (`goktSync`). The first compile after a start pays the cold compiler; the next ones skip the JVM start and the JIT warm-up (`gokt build --no-cache` of a hello world: 0.8 s warm, 3.8 s when the build also starts the daemon from the start-up cache, 4.1-5.0 s in a JVM of its own; genki: 6-7 s warm).
- **Where:** `~/.gokt/serve` (`$GOKT_HOME/serve`; `GOKT_SERVE_DIR` names another directory), mode 0700, with per toolchain `<key>.sock` (the unix socket, 0600), `<key>.token` (0600: a secret that every connection names), `<key>.lock` (held by the daemon while it lives) and `<key>.log`. The key is a hash of the names and sizes of the toolchain's jars: the same release in the Gradle cache and in `~/.gokt/jars` is one daemon; another version, or a jar more or less, is another daemon. A daemon's JDK is the one of the `gokt` that started it (the Gradle tasks pass the JDK 25 that Gradle runs on, unless `GOKT_JAVA_HOME` names one).
- **One compile at a time** (the Kotlin frontend is one at a time, Q27): a build that comes while another compiles waits for it. Each compile carries the environment of its `gokt` (`GOKT_BIND`, `GOFLAGS`, `PATH`, ...); the daemon's own environment is never used for a build. Its output reaches the `gokt` that asked, in order.
- **It never fails a build:** when the daemon cannot start, does not answer within 10 s, refuses the request (another request format), is busy longer than `GOKT_SERVE_WAIT` seconds (default 120) or ends during the compile (`gokt: the compiler daemon ended during the compile (...); compiling in a JVM of its own`), that compile runs in a JVM of its own, as before P-254. A daemon that gave a waiting build up never compiles that build afterwards.
- **It ends by itself** after `GOKT_SERVE_IDLE_MINUTES` (default 10) without a compile; after `GOKT_SERVE_RESTART_AFTER` compiles (default 200); when its heap stays above 60 % of its limit after a collection; when its resident size goes above the heap limit plus 1 GiB (Linux; with the default `GOKT_SERVE_HEAP=2g` that is 3 GiB); when a jar of its toolchain changes under it (a rebuilt or re-downloaded toolchain); and when its socket file is deleted. The next build starts a fresh one. Ctrl-C and a closed terminal do not end it, although the `gokt` of that terminal may have started it.
- **Settings:** `GOKT_SERVE_HEAP` (default `2g`), `GOKT_SERVE_IDLE_MINUTES`, `GOKT_SERVE_RESTART_AFTER` and `GOKT_JVM_OPTS` (after gokotlin's options) apply when a `gokt` starts the daemon; a running daemon keeps its own (`gokt serve --stop`, and the next build starts one with the new values). The Gradle properties `gokotlin.worker.maxHeap`, `.idleMinutes` and `.restartAfter` set the same for a daemon that a task starts. `GOKT_SERVE=off` (or `-Pgokotlin.worker=false`) compiles every build in a JVM of its own.
- **`gokt serve`** starts the daemon of the project's toolchain when none runs and prints its status line; **`gokt serve --status`** prints one line per daemon of the user and starts none (`gokt: compiler daemon 4711 (gokotlin v0.7.0, toolchain 3f2a...): up 12 min, 37 builds (fresh one after 200), idle 2 min of 10 min, heap 412 MB used of 1024 MB committed (limit 2048 MB), resident 1395 MB`); **`gokt serve --stop`** stops them all, each after the compile in progress. `GOKT_VERBOSE=1` shows which daemon compiled a build (`gokt: compiling in the compiler daemon (pid 4711, build 38)`), a start (`gokt: started the compiler daemon (pid 4711, log ...)`) and why a build compiled elsewhere.
- **Who does not use it:** `gokt-jvm` compiles in its own JVM (the native `gokt` hands it the compiles, above), and so do the e2e runner and the cli tests. A toolchain from before P-252a (no compile requests) gets its command line in a JVM of its own, as before.
- **Two users** on one machine have two directories and two daemons; the socket and the token are readable by their owner only. **Windows** uses an AF_UNIX socket too (Windows 10 1803 and later), guarded by the token file in the user's profile (the mode bits mean nothing there); not tested on Windows yet (Q651).

**JVM settings and the start-up cache (P-250).** Every compiler JVM that gokotlin starts gets the options of its kind (one list per kind, `CompilerJvm` in `compiler/driver/src/shared`; the native `gokt` has the same lists in `launcher/src/main/kotlin/Aot.kt`, the `gokt-jvm` script in `cli/build.gradle.kts`):

| Process | Started by | Options |
|---|---|---|
| one-shot compile | the native `gokt` when no compiler daemon takes the compile (`GOKT_SERVE=off`, `-Pgokotlin.worker=false`, a daemon that cannot start, is busy too long or ended), `gokt-jvm` (the native `gokt` compiles in it) | `-XX:+UseParallelGC -Xmx1536m -XX:MaxMetaspaceSize=512m`, the start-up cache, then `GOKT_JVM_OPTS` of the user (a `-Xmx` there wins; `gokt-jvm` also reads `JAVA_OPTS`) |
| compiler daemon (`gokt serve`, P-254) | the native `gokt`, for the shell, the Gradle tasks and the IDE sync ([ADR-0032](adr/0032-warm-compiler-and-preanalysed-stdlib.md)) | `-Xmx<GOKT_SERVE_HEAP, default `2g`> -XX:MaxMetaspaceSize=512m` (G1, which gives memory back while the process idles), the start-up cache, then `GOKT_JVM_OPTS` |
| cache trainer | the compiler after a command, `gokt setup` | `-Xmx64m -XX:TieredStopAtLevel=1 -XX:+UseSerialGC`; the training build itself runs with the options of the process that asked for it |
| Gradle daemon | `gradle.properties` (`gokt init` writes it) | `org.gradle.jvmargs=-Xmx2g -XX:MaxMetaspaceSize=1g -XX:-HeapDumpOnOutOfMemoryError`: Gradle's default (`-Xmx512m -XX:MaxMetaspaceSize=384m`) runs out of metaspace with the Kotlin Gradle plugin, and its heap dump on an `OutOfMemoryError` lands in the project directory |

- **The start-up cache** is a JDK 25 AOT cache (JEP 483/514/515: the classes the compiler loads and links, and the method profiles of a training build, so the JIT starts with the right methods): a cold `gokt build` of a hello world took 3.7 to 3.9 s instead of 6.3 to 6.9 s, a genki app 14.2 s instead of 19 s (measured under load, P-250 completion note). It lives in **`~/.gokt/aot`** (`$GOKT_HOME/aot`): one file `gokt-<key>.aot` of about 100 MB per JDK and toolchain (the key is a hash of the Java command and the class path), with `<file>.log` of its training build.
- **When it is made:** `gokt setup` makes it in the foreground (about 15 s: a training build of a small project bundled in the compiler, no network). Otherwise the first compiling command that finds none (from the shell, the native `gokt` or Gradle) runs without it and starts the training in the background, detached from the command; the next command starts from the cache. Two processes that start the training at once make it once (a file lock; the cache is written to a temporary file and renamed).
- **A JDK update, a new toolchain, a damaged or deleted file never fail a build:** the JVM checks the JDK build and the size and time of every jar, and runs without a cache it refuses (silently: gokotlin turns the JVM's cache messages off, they would go to stdout). The compiler then deletes the refused file and makes it again in the background; a cache that is refused again within a day is only deleted. A cache directory that cannot be written means no cache, nothing else. A training that fails (`<file>.failed`) is not tried again for a day. Caches of other toolchains unused for 30 days are removed.
- **Clearing it:** `rm -rf ~/.gokt/aot` (the next command makes it again). **Turning it off:** `GOKT_AOT=off`; it is off by itself when `GOKT_JVM_OPTS`, `JAVA_OPTS` (`gokt-jvm`), `JAVA_TOOL_OPTIONS` or `JDK_JAVA_OPTIONS` hold `-Xshare`, `SharedArchiveFile`, `SharedClassListFile`, `DumpLoadedClassList` or an `AOT…` option (the JVM would not start with both). **Checking it:** `GOKT_VERBOSE=1` (`--verbose`) prints `gokt: start-up cache used|missing|refused: <file>` after a compiling command. The Windows `gokt-jvm.bat` has the options but no cache; the native `gokt` (and through it the Gradle plugin) has both on every OS.

### Struct tags: `@GoTag`, `@GoTags` (S5-09, P-20)

The annotations of gokotlin (`@GoTag`, `@GoTags`, `@GoName`, `@GoEmbed`, `@GoBuild`, `@GoBlankImport`, `@GoOverloads`, `@GoNamedType`) are in package `gokotlin` and need their import (`import gokotlin.GoTags`). Without it the error names the import: `Unresolved reference 'GoTags'. (import gokotlin.GoTags)` (P-148, GK-004). The same hint applies to the public declarations of `gokotlin.concurrent`, `gokotlin.http` and `gokotlin.sync`. A name that moved from a library to a Go binding gets the binding's import: `Unresolved reference 'background'. (import go.context.background)` (P-162; `todo` the same). An extension of these packages called on a receiver of its class gets the hint too: `Unresolved reference 'withCancel' on receiver of type 'Context'. (import gokotlin.concurrent.withCancel)`, `... 'withLock' on receiver of type 'Mutex'. (import gokotlin.concurrent.withLock)` (P-187, GK-030). In a destructuring declaration, `val (ctx, cancel) = background().withCancel()`, that is the only error: the `component1()` / `component2()` errors of the unresolved call's type and the calls `cancel()` of its variables (where the variable is in scope and not shadowed) are its consequences and are not reported. The same holds for a destructuring `for ((i, s) in xs.nosuch())` (P-193).

A Go struct tag is written without any escaping; the compiler builds the tag text and escapes quotes and backslashes of a name (Go `strconv.Quote` rules). Only a public property is an exported field that `encoding/json` sees; a tag annotation on another property is a warning (`warning: @GoTag on 'h' is ignored: ...`) and the tag is not written (`go vet` would reject it); the build goes on. A tag that contains a backtick is written as an interpreted Go string. Order: `key:"value"` pairs separated by one space, in source order. Example: `tests/e2e/json`, goldens `go_tags`, `go_tags_multi`.

```kotlin
@GoTag("json", "id")                          // json:"id"
@GoTag("json", "title", "omitempty")          // json:"title,omitempty"
@GoTag("db", "title") @GoTag("binding", "required")   // repeatable: db:"title" binding:"required"
@GoTag("json")                                // json:"<property name>" (empty name = the Kotlin name as written)
@GoTag.Json("title", omitEmpty = true)        // json:"title,omitempty"; also omitZero, string
@GoTag.Json                                   // json:"<property name>"
@GoTag.Json(skip = true)                      // json:"-"
@GoTag.Xml("item", attr = true)               // xml:"item,attr"; also chardata, innerxml, omitEmpty
@GoTag.Yaml("y", flow = true) @GoTag.Toml("t", omitEmpty = true) @GoTag.Db("created_at") @GoTag.Form("q")
@GoTag.Binding("required", "min=1")           // binding:"required,min=1" (gin); @GoTag.Validate likewise
@GoTagRaw("custom:\"x\"")                     // escape hatch: the text as it is
```

- The same key twice on one property is an error. The old whole-text form `@GoTag("json:\"id\"")` is an error with a hint (use `@GoTag("json", "id")`, a shortcut, or `@GoTagRaw`).
- **Several keys, one name.** `@GoTags("json", "yaml", "toml") val title: String` is `json:"title" yaml:"title" toml:"title"`; `name = "id"` sets the name for every key, `omitEmpty = true` adds `omitempty` to every key, `naming` converts the property name.
- **Class level.** `@GoTags("json", "yaml", naming = GoTagNaming.SnakeCase) class ServerConfig(val listenAddr: String, ...)` tags every public property (`listen_addr`). A tag annotation on a property that names the same key overrides the class default for that key (`@GoTag.Json("port") val portNumber` gives `json:"port" yaml:"port_number"`); `@GoTag.Json(skip = true)` gives `json:"-"` and the other keys keep the class default. A property tag that gives no name keeps the class's name and naming for that key and brings only its options (P-446): `@GoTags("json", naming = GoTagNaming.SnakeCase)` with `@GoTag.Json(omitEmpty = true) var clientId: Long` is `json:"client_id,omitempty"`. Key order: the class keys, then the keys only on the property. A class-level `@GoTags` on a class without a public field is a warning.
- **Presets.** `@GoTags(...) annotation class ConfigTags` and `@ConfigTags class DbConfig(...)`: an annotation class that carries `@GoTags` stands for those tags wherever it is used (class or property).
- `GoTagNaming`: `AsWritten` (`listenAddr`), `SnakeCase` (`listen_addr`), `KebabCase` (`listen-addr`), `PascalCase` (`ListenAddr`), `LowerCase` (`listenaddr`). Words split at a lower-case letter or digit followed by an upper-case letter, at the end of an acronym and at `_` / `-`: `httpURL` is `http_url` (`HttpUrl` in Pascal case), `HTTPServer` is `http_server`.
- Not supported: different naming policies per key on one class (write the key on the property).

A public `ByteArray` property of a tagged class is a `[]byte` field, base64 in JSON as in Go (P-419, see Bytes in the Go interop section).

A data class with tagged `var` properties and defaults can be filled by `json.unmarshal(bytes, obj)` (Kotlin objects are pointers in Go) and written by `json.marshal(obj)`; a nullable property is a pointer (`omitempty` leaves a `null` out). `unmarshal` writes through Go reflection into every exported field, `val` properties included, so declare a decode target with `var` and defaults; fields the JSON does not mention keep their values (Go's rule), so treat the decoded object as built with the values it has before the call (P-152, GK-010).

**Embedded structs: `@GoEmbedded` (P-153, [ADR-0046](adr/0046-go-struct-embedding.md)).** `@GoTags("json") data class Msg(@GoEmbedded var env: Envelope = Envelope(), var payload: String = "")` makes `env` an anonymous Go field (`*Envelope`), so `encoding/json` flattens it: `{"v":2,"type":"greet","ts":99,"payload":"hello"}`, and `json.unmarshal` fills it back (a `null` embedded `Envelope?` is skipped on marshal and allocated on unmarshal). Kotlin reads it as `m.env.v` (no promoted members), the Go field is `m.Envelope.V`; `equals`, `hashCode`, `toString`, `copy` use the property as before. The type is a final class of the program or a Go struct of a binding; the property is public with default accessors and no tag (a tag would stop the flattening). Errors, each with `.kt:line:col`: an open, abstract or sealed class (two Go types), an interface, enum, collection or primitive, a tag annotation, two embedded properties of one type, two embedded types that promote the same field (`V`), a field the embedded type promotes that the outer class also declares, a property or member with the Go name of the type. Not `@GoEmbed` (files, ADR-0041). Golden `go_struct_embedding`, `go_struct_embedding_errors`.

### Go reflection: a known hazard (owner position 2026-12-14, P-311)

Go's `reflect` package inspects and fills values at run time, by their Go shape and not by their Kotlin meaning. gokotlin states it as a **known hazard**: where a Go library uses reflection, the program's behaviour depends on how gokotlin represents a Kotlin value in Go, which the Kotlin source does not show. Generated Go never uses reflection for gokotlin's own features; it uses the Go a person would write.

What a reflection-based Go library sees of a Kotlin value (the details are in the sections cited):

- a class of the program is a pointer to a Go struct with capitalised field names (D22); `private` and `internal` properties are unexported fields, which reflection skips;
- an object that Go allocates by reflection (`json.Unmarshal` into a `List<User>`, `zeroValue<T>()`) skips the constructor, its defaults and `init` (ADR-0050);
- a nullable value is a pointer (`Long?` is `*int64`), a `ByteArray` as `any` is the `[]byte` view (P-235), a public `ByteArray` property of a class with struct tags a `[]byte` field (P-419; of a class without tags an `[]int8` field, which `encoding/json` writes as numbers), a Go struct value as `any` is the value (P-270), a `Pair` is a struct, not a key-value pair (`slog`: P-293);
- a mutable collection is a pointer to a slice (`*[]T`), a read-only one the slice.

Use reflection-based third-party libraries (ORMs, config mappers, validators, generic assertion helpers) with great care: prefer the typed APIs and the stdlib DSLs (`queryValue<T>`, `decodeJson<T>()`, `@GoTag` on explicit properties), test the round trip, and treat a surprising zero value or an ignored field as this hazard first. Kotlin reflection itself is not supported beyond `::class.simpleName` and `is` (D19). A deeper study (what each construct looks like to `reflect`, per-library behaviour, a possible warning at reflection sinks) is P-311.

### net/http DSL (P-98, [ADR-0038](adr/0038-stdlib-ext-sources.md))

A small ktor-style DSL over `net/http`. It is a compiler-shipped extension (`stdlib/ext/http/Http.kt`, package `gokotlin.http`): it is added only when a source says `import gokotlin.http.*`, and every declaration is `inline`, so it emits no Go of its own and no runtime types. The Go it becomes is what a person would write: `&http.Server{...}`, `http.NewServeMux()`, `mux.HandleFunc("GET /x", func(w, r) {...})`, `srv.ListenAndServe()`. A project without the import is not affected (no extra sources, no extra bindings).

```kotlin
import gokotlin.http.*
import gokotlin.concurrent.seconds
import go.crypto.tls.VersionTLS13

fun main() = listenAndServe(":8080") {
    readHeaderTimeout = 2.seconds
    readTimeout = 5.seconds
    maxHeaderBytes = 1 shl 20
    tlsConfig { minVersion = VersionTLS13 }
    routes {
        get("/users/{id}") { w, r -> w.text("user ${r.pathValue("id")}") }
        post("/users") { w, _ -> w.status(201) }
    }
}
```

The block receiver is the bound `go.net.http.Server` itself, so every field of the Go struct is a property you set in the block (`readTimeout`, `writeTimeout`, `idleTimeout`, `maxHeaderBytes`, `connState`, `baseContext`, ..., and fields of later Go versions). The DSL adds blocks only for the pointer-to-struct fields and the routing functions. Note the stub name of the Go field `HTTP2`: the property is `http2` (P-431; it was `httP2`), the block is `http2 { }`.

| API | Go |
|---|---|
| `server(addr = "") { }` | `srv := &http.Server{}`, `srv.Addr = addr`, the block as assignments; returns the `*http.Server`, not started |
| `listenAndServe(addr) { }`, `listenAndServeTLS(addr, certFile, keyFile) { }` | the same, then `srv.ListenAndServe()` / `srv.ListenAndServeTLS(...)`; an error is thrown as `GoError` like any stub call |
| `routes { }` (in the server block) | `http.NewServeMux()` configured by the block, `srv.Handler = mux` |
| `tlsConfig { }`, `http2 { }`, `protocols { }` | `&tls.Config{}` / `&http.HTTP2Config{}` / `&http.Protocols{}` configured by the block and stored in `TLSConfig` / `HTTP2` / `Protocols` |
| `use { w, r, next -> }` (in the server block) | `srv.Handler = http.HandlerFunc(func(w, r) { mw(w, r, previous) })`; `previous` is the handler so far (`http.DefaultServeMux` if none). Write it after `routes { }`; several wrap in order, the last is the outermost; continue with `next.serveHTTP(w, r)` |
| `newServeMux { }` (top level) | `http.NewServeMux()` configured by the block (an overload of the stub's `newServeMux()`) |
| `get`, `post`, `put`, `delete`, `patch`, `head`, `options` `(pattern) { w, r -> }` | `mux.HandleFunc("GET /pattern", func(w http.ResponseWriter, r *http.Request) {...})` (Go 1.22 method patterns, `{id}` wildcards, `r.pathValue("id")`); a literal pattern is one string literal |
| `any(pattern) { w, r -> }`, `handle(pattern, handler)` | `HandleFunc(pattern, ...)` without a method prefix, `Handle(pattern, handler)` (a sub-mux from `newServeMux { }`) |
| `5.seconds`, `milliseconds`, `minutes`, ... of **`gokotlin.concurrent`** (`import gokotlin.concurrent.seconds`; P-162: not declared in `gokotlin.http`) | `time.Second * 5` (a `go.time.Duration`, P-64) |
| `w.status(code)`, `w.text(body, code = 200)`, `w.json(value, code = 200)` | `w.WriteHeader(code)`; `Content-Type: text/plain; charset=utf-8`, `WriteHeader`, `io.WriteString`; `Content-Type: application/json`, `WriteHeader`, `json.NewEncoder(w).Encode(value)` |
| `r.json(target, maxBytes = 1 shl 20)` (P-237) | `json.Unmarshal(io.ReadAll(http.MaxBytesReader(nil, r.Body, maxBytes)), target)`, returns `target`; a body longer than `maxBytes` throws the `GoError` "http: request body too large" (`*http.MaxBytesError`), a body that is not JSON of that shape the `GoError` of `encoding/json` |
| `r.query(name)` (P-237) | `r.URL.Query()`: `Get(name)` when `Has(name)`, else `null`; `""` for `?limit=` and `?limit` |
| `r.pathValue(name)`, `r.url` (the stub) | `r.PathValue(name)` of a `{name}` wildcard; `r.URL`, non-null since P-236 (built-in `bind.nonNull`, checked at the read: a field, P-320) |

The request helpers (P-237, GK-063) are the counterparts of `w.json`:

```kotlin
@GoTags("json")
data class Order(var item: String = "", var count: Int = 1)

post("/orders") { w, r ->
    try {
        val order = r.json(Order(), maxBytes = 64 * 1024)
        w.json(order, 201)
    } catch (e: GoError) {
        w.json(mapOf("error" to e.message), 400)
    }
}
get("/orders") { w, r ->
    val limit = r.query("limit")?.toIntOrNull() ?: 20 // null when the URL has no ?limit
    w.text("limit $limit")
}
```

`Handler.wrap { w, r, next -> ... next.serveHTTP(w, r) }` (P-319) wraps a plain `Handler` (a mux from `newServeMux { }`) in a middleware and returns the wrapped `Handler`, like `Server.use` does for the handler of a server (`HandlerFunc { w, r -> mw(w, r, next) }`); several `wrap` nest, the last one is the outermost (golden `http_handler_wrap`).

`r.json` differs from `json.NewDecoder(r.Body).Decode(target)` in two ways: it reads the whole body first, so an empty body is `unexpected end of JSON input` (the Decoder says `EOF`), and text after the JSON value is an error (the Decoder stops after the first value and leaves the rest unread); use `r.body.jsonDecoder { }.decode(target)` for the Decoder's behaviour. `r.json` decodes into the object you pass (a fresh one: Kotlin cannot construct a `T` from a type parameter) and returns it, so a property that the JSON leaves out keeps its default; declare the properties `var` (`json.unmarshal`, below). `MaxBytesReader` gets no `ResponseWriter`, so after an over-limit body the server does not close the connection by itself; answer with an error status as above.

Notes: `GET /x` also matches `HEAD /x` (Go's rule); another method on a path that only has `GET` is answered `405` by the mux. The handler is a plain `(w, r)` lambda, with no per-request wrapper. A handler that does not set a status writes `200` on its first body write, as in Go. The durations for the timeout fields are the ones of `gokotlin.concurrent` (P-162, GK-030): `gokotlin.http` declared its own copy up to 0.4.0-alpha, which made `5.seconds` ambiguous when both packages were star-imported; a program that imports only `gokotlin.http.*` adds `import gokotlin.concurrent.seconds` (the unresolved-reference error names that import). Importing `go.net.http.*` together with `gokotlin.http.*` is fine (`listenAndServe(addr) { }` and the stub's `listenAndServe(addr, handler)` differ by their last parameter).

### JSON DSL (P-276, [ADR-0038](adr/0038-stdlib-ext-sources.md), spec 08 section 2)

`encoding/json` without the byte-array and pointer noise. A compiler-shipped extension (`stdlib/ext/json/Json.kt`, package `gokotlin.json`), added only when a source says `import gokotlin.json.*`; every declaration is `inline`, so it emits no Go of its own. Go's JSON behaviour is unchanged (unknown fields, numbers, nulls, `MarshalJSON` / `UnmarshalJSON` are Go's); the stubs `marshal`, `unmarshal`, `newEncoder`, `newDecoder` of `import go.encoding.json.*` stay the explicit form.

```kotlin
import gokotlin.json.*

@GoTags("json")
class Order(var id: Int = 0, var item: String = "none", @GoTag.Json(omitEmpty = true) var note: String = "")

val text = Order(1, "pen").toJson()                       // json.Marshal, as a String
val pretty = Order(1, "pen").toJsonIndented()             // json.MarshalIndent(v, "", "  ")
val o = """{"id":7}""".decodeJson(Order())                // json.Unmarshal into the object; o.item is still "none"
val m = text.decodeJson(mapOf<String, String>())          // json.Unmarshal into &m
val l = "[\"a\"]".decodeJson(listOf<String>())              // json.Unmarshal into &l
reader.forEachJson({ Order() }) { println(it.id) }        // NewDecoder, for dec.More() { Decode }
writer.jsonEncoder { setEscapeHTML(false) }.encode(o)     // NewEncoder + configuration
reader.jsonDecoder { disallowUnknownFields() }.decode(o)
try { "{".decodeJson(Order()) } catch (e: GoError) { println(e.jsonSyntaxOffset) }
```

| Function | Go |
|---|---|
| `value.toJson()`, `value.toJsonIndented(indent = "  ")` | `string(json.Marshal(v))`, `json.MarshalIndent(v, "", indent)` |
| `String.decodeJson(target)`, `ByteArray.decodeJson(target)` for a class (`T : Any`), `Map<K, V>`, `List<E>` | `json.Unmarshal([]byte(s), target)` (class: the pointer) or `&m` (map, list); the target is filled and returned |
| `String.isValidJson()`, `ByteArray.isValidJson()` | `json.Valid` |
| `Reader.forEachJson(make) { v -> }` | `dec := json.NewDecoder(r); for dec.More() { v := make(); dec.Decode(v); block(v) }` |
| `Reader.jsonDecoder { }`, `Writer.jsonEncoder { }` | `json.NewDecoder(r)` / `json.NewEncoder(w)` configured by the block; `encode` / `decode` are the stub members |
| `GoError.jsonSyntaxOffset: Long?` | `(*json.SyntaxError).Offset`, null for another error |

Invalid JSON is an error, not an absence: `decodeJson`, `toJson` and the stream functions throw the `GoError` of `encoding/json` (catch it with `try`); there is no `...OrNull`. Field names and options come from `@GoTags("json")` and the per-property `@GoTag.Json(name, omitEmpty, ...)` / `@GoTag("json", "age", "omitempty")` forms (S5-09, ADR-0016).

**JSON `null` into a non-null class property (P-319, RW-09).** A property of a class of the program is a Go pointer, and `encoding/json` sets a pointer to nil for `null`: with `@GoTags("json") class A(var b: B = B())`, `{"b":null}` leaves `a.b` nil behind the non-null type `B`, and `a.b.x` is a nil dereference. Compile-time warning (a decode-time check would need a hook in `encoding/json`'s `Unmarshal`, which the DSL does not own) on every `var` property that has a `json` tag, is of a non-null class of the program and is a pointer in Go: declare it `B?` when the input may hold `null`. Only `var` warns (a decode target has `var` properties, see `r.json`); a `val` of an encode-only response class does not. Golden `json_null_warning`. **Error text reaches clients (P-319, RW-11).** A public class is an exported Go type, and `encoding/json` puts its name and the field path into the error text (`json: cannot unmarshal string into Go struct field UserPostRequestBody.user.username of type int`). When that text is returned to a client, name the request-body classes `private` (an unexported Go type: the error then carries `userPostRequestBody`, or map the error yourself) and do not forward `err.message` as it is.

**Defaults.** A class that is a decode target needs `var` properties with defaults (P-152). `decodeJson(Order())` keeps the defaults of the properties the JSON does not mention. Elements that `encoding/json` makes itself, those of a decoded `List` or `Map` of classes (and a class-typed property the JSON does not mention inside such an element), get Go zero values, not Kotlin defaults: `new(User)` runs no Kotlin constructor, so a `String` is `""`, an `Int` is `0` and a nested class property is a nil pointer. Stream elements (`forEachJson`) do get the defaults, they come from `make`. **`decodeJson<T>()` (P-290).** Without a target: `text.decodeJson<List<String>>()`, `<Map<String, Long>>()`, `<Int>()`, `<Long?>()` (also on `ByteArray`) is `var v []string; json.Unmarshal([]byte(text), &v)` (a reified `T`, `zeroValue<T>()` of P-289). A class `T` is a diagnostic at the call (`decodeJson<User>()`, golden `json_decode_class`): use `decodeJson(User())`, which keeps the defaults. JSON `null` leaves the Go zero value: `0`, `""`, `null` for a nullable `T`, and for a Go struct `T` a nil pointer behind a non-null type (Q708). Not offered: JSON tree helpers (read an object of unknown shape with the stub `unmarshal` into a `Map<String, Any?>`), `encoding/json/v2` and `RawMessage`. The names `toJson` and the others are extensions on `Any?`, `String`, `ByteArray`, `Reader` and `Writer`, so they show in completion only after `import gokotlin.json.*`.

### Testing handlers in-process: `gokotlin.httptest` (P-277, [ADR-0038](adr/0038-stdlib-ext-sources.md), spec 08 §6)

A compiler-shipped extension like `gokotlin.http` (`stdlib/ext/httptest/Httptest.kt`, added by `import gokotlin.httptest.*`, all `inline`, no Go of its own). It calls any `http.Handler` without a socket: `httptest.NewRequest` + `httptest.NewRecorder` + `h.ServeHTTP(rec, req)`. The assertion API stays kotlin.test (ADR-0031); the recorder is the Go `*httptest.ResponseRecorder` (`rec.code`, `rec.header()`).

| Call | Go |
|---|---|
| `h.serve("GET", "/x")`, `h.serve(m, t) { header.set(..) }` | `httptest.NewRequest(m, t, nil)`, the block runs on the `*http.Request` |
| `h.serve(m, t, body)`, `h.serve(m, t, body) { }` | body `strings.NewReader(body)` |
| `h.serveJson(m, t, value)`, `h.serveJson(m, t, value) { }` | `Content-Type: application/json`, body `json.Marshal(value)` (an error throws the `GoError`) |
| `rec.bodyText()` | `rec.Body.String()` |
| `resp.bodyText()` on an `*http.Response` | `body := rt.NonNil(resp.Body, "http.Response.Body")` (P-451), `defer body.Close()` (error dropped), `string(rt.Must(io.ReadAll(body)))` |
| `withTestServer(h) { srv -> }` | `httptest.NewServer(h)`, `defer srv.Close()` around the block, `srv.url` is the address |
| `t.testServer(h)` (P-285, in a test that declares `t: T`) | `srv := httptest.NewServer(h)`, `t.Cleanup(func() { srv.Close() })`: no block, the server lives until the test and its subtests ended |

```kotlin
import gokotlin.http.*
import gokotlin.httptest.*
import kotlin.test.*

val app = newServeMux { get("/hello/{name}") { w, r -> w.text("Hello ${r.pathValue("name")}") } }

@Test
fun greeting() {
    val rec = app.serve("GET", "/hello/Alice")
    assertEquals(200, rec.code)
    assertEquals("Hello Alice", rec.bodyText())
}

// middleware: `use` is on Server, so test the handler of the configured server
val guarded = server {
    routes { get("/ping") { w, _ -> w.text("pong") } }
    use { w, r, next -> if (r.header.get("X-Token") == "") w.status(401) else next.serveHTTP(w, r) }
}.handler!!

@Test
fun middleware() {
    assertEquals(401, guarded.serve("GET", "/ping").code)
    assertEquals("pong", guarded.serve("GET", "/ping") { header.set("X-Token", "t") }.bodyText())
}
```

The forms are overloads, not a default `configure = {}`, so the generated Go has no empty closure. `resp.bodyText()` closes the body on every way out and drops the error of the close (a release, spec 08 0.2; P-291: `defer body.Close()`, a nil body fails at its `rt.NonNil` before the read). Golden `httptest_dsl`, e2e `httptest_dsl` (Kotlin `@Test` run by `go test`). Phase 2 (P-285): `@Test fun x(t: T)` (P-284, see kotlin.test) with `val srv = t.testServer(app)` and `srv.url`; the subtests are `gokotlin.testing` (see kotlin.test, "The Go test's `t`"). Golden `test_subtest`, e2e `kotlin_tests`.

### HTTP client: `gokotlin.http` (P-292, [ADR-0038](adr/0038-stdlib-ext-sources.md), spec 08 OQ2)

The same extension (`import gokotlin.http.*`) has a small client over `net/http`. Its receiver is `HttpClient`, the Go type `httpc.HTTPClient` (a base URL and a timeout): an extension is all `inline` and cannot declare a class of its own (ADR-0038 rule 4), so the one Go type lives in the subpackage `rt/httpc` (so a program without the client does not link `net/http`, P-330). Everything else is `inline`.

| Call | Go |
|---|---|
| `client { baseUrl = "http://h"; timeout = 5.seconds }` | `c := &httpc.HTTPClient{}`, the block sets `c.BaseURL` and `c.Timeout` (`http.Client.Timeout`: the whole exchange, body included; `seconds` is `gokotlin.concurrent`'s) |
| `c.get(path)`, `c.get(ctx, path)` | `GET`, the response body as text |
| `c.get(path, User())` (also a `Map` or `List` target) | `GET`, `json.Unmarshal(body, target)`; the filled target is returned, a property the JSON leaves out keeps its default |
| `c.post(path, body, contentType = "text/plain; charset=utf-8")` | `POST` with `body` as text, the response as text |
| `c.postJson(path, value)`, `c.postJson(path, value, User())` | `POST` of `json.Marshal(value)` with `Content-Type: application/json`, the response as text or into the target |
| `e.httpStatus`, `e.httpBody` on a `GoError` | the status of a failed response (`null` for a transport error, timeout or invalid JSON); the first 4 KiB of its body |

`baseUrl` and the path are joined with exactly one `/` (`"http://h/"` + `"/users"` and `"http://h"` + `"users"` are the same); a path that is itself an `http://` or `https://` URL is used as it is, and without a `baseUrl` the path is the URL. A status outside 200..299 throws a `GoError` (`e.message`: `GET http://h/missing: 404 Not Found: <body start>`; `e.err` is the Go `*httpc.HTTPStatusError`, so `errors.As` works). Every `get`, `post` and `postJson` has a ctx-first twin (`c.get(ctx, "/slow")`): the context is explicit (spec 08 0.4), a timeout of the request as a whole is `timeout` or `ctx.withTimeout(..)`. The body is read and closed in Go (`HTTPClient.Fetch`), so the generated Go has no `defer`/`recover` for it.

```kotlin
@GoTags("json")
data class User(var id: Int = 0, var name: String = "anonymous")

val c = client { baseUrl = "https://api.example.com"; timeout = 5.seconds }
val text = c.get("/health")
val u = c.get("/users/7", User())           // not get<User>(): Go cannot construct a Kotlin class from a type parameter
val users = c.get("/users", listOf<User>()) // elements are made by encoding/json: Go zero values, no Kotlin defaults
try {
    c.get("/missing")
} catch (e: GoError) {
    if (e.httpStatus == 404) println("not there")
}
```

Not offered: `get<List<User>>()` (a reified class is rejected, spec 08 0.5), retries, middleware, `put`/`delete`, headers per request (use the stub's `http.NewRequest` and `defaultClient` for those).

### Database reads: `gokotlin.sql` (P-279, [ADR-0038](adr/0038-stdlib-ext-sources.md), spec 08 section 1)

A compiler-shipped extension like `gokotlin.json` (`stdlib/ext/sql/Sql.kt`, added by `import gokotlin.sql.*`, all `inline`, no Go of its own). A query is one call: it runs `db.Query(sql, args...)`, walks `rows.Next()`, throws `rows.Err()` and closes the rows in a `defer rows.Close()`. The row is mapped by a block with the `Rows` as receiver that calls `scan(ptr(x), ...)`, which is the `rows.Scan(&a, &b)` of Go: no reflection, no by-name column access, no `sql.NullInt64` (a nullable column is a `var agent: Long? = null; scan(ptr(agent))`, which `database/sql` sets to `nil` on NULL). The functions exist on `DB` and `Tx`, and each has a ctx form (`queryAll(ctx, sql, ...)`, the `QueryContext` of Go) that also exists on `Conn`.

| Call | Go |
|---|---|
| `db.queryAll(sql, args...) { scan(..); T }` | `List<T>`: every row |
| `db.queryFirstOrNull(sql, args...) { }` | `T?`: the first row, `null` when there is none; the other rows are not read |
| `db.queryFirst(sql, args...) { }` | `T`: the first row; no row throws the Go `sql.ErrNoRows` |
| `db.forEachRow(sql, args...) { }` | the block runs per row, no list (streaming) |
| `e.isNoRows` on a `GoError` | `errors.Is(err, sql.ErrNoRows)` |

```kotlin
import gokotlin.sql.*

fun runs(db: DB, repoId: Long): List<Run> =
    db.queryAll("SELECT id, agent, status FROM run WHERE repo_id = ?", repoId) {
        var id = 0L
        var agent: Long? = null
        var status = ""
        scan(ptr(id), ptr(agent), ptr(status))
        Run(id, agent, status)
    }

val name = try { db.queryFirst("SELECT name FROM item WHERE id = ?", 99L) { var n = ""; scan(ptr(n)); n } }
           catch (e: GoError) { if (e.isNoRows) "unknown" else throw e }
```

- The query fails as a `GoError` (a bad statement, a `Scan` type error, `rows.Err()`); the rows are closed on every way out. `rows.Err()` is checked as the error of every other Go call is, `rt.Check(rows.Err())` (P-308): a Kotlin exception that a driver written in Kotlin returned as the error is thrown as it is, as for `rows.Scan`. The close error is dropped: `Rows.Close` only releases (spec 08 0.2), as in the `defer rows.Close()` of Go.
- A query call that ends the function is a `defer` of the function; elsewhere the block keeps a func literal around the `defer` (P-248). The `args` are a `vararg` forwarded to Go's `...any`.
- `queryFirst` / `queryFirstOrNull` never `catch` `ErrNoRows` around the block, so a nested query inside the block keeps its own error. 
- **`db.queryValue<T>(sql, args...)` / `queryValueOrNull<T>(...)` (P-290)**, also on `Tx` and (ctx form) `Conn`: one value of the first row, `T` a type `Scan` fills (`Long`, `String`, `Boolean`, `Double`, `ByteArray`, `Time`, ...). `queryValue` is `var v int64; db.QueryRow(sql, args...).Scan(&v)` and throws the Go `sql.ErrNoRows` (`e.isNoRows`) when there is no row; `queryValueOrNull` returns `null` for no row (it reads `Query` + `rows.Next()`, no `catch` of `ErrNoRows`). A SQL `NULL` into a non-null `T` (`queryValue<Long>` or `queryValue<Time>` of a nullable column) is a Go scan error, a `GoError` (P-400: for a Go struct `T` the helper checks the scanned value, `database/sql` leaves it nil): ask for `queryValue<Long?>` (`null` for `NULL`). `queryValueOrNull<Long>` cannot tell no row from `NULL` (the latter is the scan error). A class `T` is a diagnostic, scan with `queryFirst`. Golden/e2e `sql_dsl`.
- Tests of the extension run on `modernc.org/sqlite` (`tests/e2e/sql_dsl`, import the driver with `@file:GoBlankImport("modernc.org/sqlite")`).

**Transactions (P-280).** `transaction { }` is block-scoped: it commits when the block ends normally and rolls back on an exception, a non-local `return` / `break` out of the block and a failed commit.

| Call | Go |
|---|---|
| `db.transaction { exec(..); T }` | `tx := db.Begin()`, the block with `Tx` as receiver, `tx.Commit()` checked; the block's value is the result |
| `db.transaction(ctx) { }` | `db.BeginTx(ctx, nil)`: the ctx is explicit (ADR-0039), there is no implicit one |
| `db.transaction(ctx, opts) { }`, `conn.transaction(ctx, opts) { }` | `BeginTx(ctx, opts)` with a `TxOptions?` (`val opts = TxOptions(); opts.isolation = LevelSerializable`, no `Isolation` enum); `conn.transaction(ctx) { }` is `conn.BeginTx(ctx, nil)` |
| `db.readTransaction { }`, `db.readTransaction(ctx) { }`, `conn.readTransaction(ctx) { }` (P-407) | `opts := &sql.TxOptions{}; opts.ReadOnly = true`, `BeginTx(context.Background() / ctx, opts)`; otherwise as `transaction` (same `Tx` API, commit, rollback, `defer`) |

```kotlin
fun transfer(ctx: Context, db: DB, from: Long, to: Long, cents: Long) = db.transaction(ctx) {
    execContext(ctx, "UPDATE accounts SET balance = balance - ? WHERE id = ?", cents, from)
    execContext(ctx, "UPDATE accounts SET balance = balance + ? WHERE id = ?", cents, to)
}
```

- The rollback sits in a `finally` right after `Begin` and drops its error (`rollbackResult()`): after a commit it is `sql.ErrTxDone`, after a failure the rollback itself is a release (spec 08 0.2). There is no `done` flag. A transaction that ends the function is that `defer` of the function (P-248, the example above); elsewhere the block keeps a func literal around the `defer`.
- A failing statement inside the block is a `GoError` and rolls back; a begin that fails (a cancelled ctx, an unsupported isolation level) throws before the block runs. `Tx` has no `transaction` (no savepoints, no nested transactions).
- Inside the block `exec(..)` and the queries are the `Tx` methods (`tx.queryAll(..)` etc. also work with the `Tx` receiver). A block that ends in a call without a value is `Unit`, also one with a non-local `return` (`if (done) return "x"` as its last statement, P-294): the `return` leaves the function and rolls back, a normal end commits.
- **Read transactions (P-407).** `readTransaction` asks for a read-only transaction: its point is one consistent snapshot for several reads, not a rollback (a transaction that only reads has nothing to roll back). What `ReadOnly` does is the driver's: PostgreSQL and MySQL begin a read-only transaction, so a write inside fails with the driver's error and rolls back; `modernc.org/sqlite` (v1.60.1, tested) ignores the option and a write inside is committed like in any transaction (it only leaves out its `_txlock` begin mode), and `mattn/go-sqlite3` (v1.14.55, by its source: `BeginTx` does not read the options) ignores it too. On SQLite, read-only connections come from the DSN (`?_query_only=1` on a pool used for reads). A pool with one connection (`setMaxOpenConns(1)`, common with SQLite) serialises transactions: a read transaction holds the connection until it ends, so a statement on the `DB` inside the block waits for it forever. E2E `sql_dsl` (a wrapper driver that honours `ReadOnly` shows the write error: `attempt to write a readonly database (8)`).
- **A transaction with a single statement is a warning (P-407).** A `transaction { }` / `readTransaction { }` whose block provably runs exactly one statement gets `warning: this transaction runs a single statement; a single statement is atomic on its own: call it on the DB, or keep the transaction for consistency with the surrounding code` (`Conn` for a connection) at the call; the build goes on and the transaction stays as written (it is never removed or rewritten: whether it may go is the program's decision). "Provably" means: the block is a lambda at the call whose body is one call of `exec` / `execContext` or of a query of `gokotlin.sql` (`queryAll`, `queryFirst`, `queryFirstOrNull`, `forEachRow`, `queryValue`, `queryValueOrNull`) on the block's `Tx`, the `Tx` is read nowhere else in the block (not by an argument, a row lambda, a helper `save(this)` or a wrapper `Queries(this)`), and the SQL is a constant string (a literal or a `const val`) without a `;` before its end. Anything else (two statements, a loop, a branch, a `try`, a computed SQL text, a block passed as a value, Go's `query` / `queryRow`, whose rows outlive the call) gives no warning. Golden `sql_transaction_single_statement`.

### Files and lifetimes: `gokotlin.fs` (P-281, [ADR-0038](adr/0038-stdlib-ext-sources.md), spec 08 section 3)

A compiler-shipped extension (`stdlib/ext/fs/Fs.kt`, added by `import gokotlin.fs.*`, all `inline`, no Go of its own) over `os`, `io/fs` and `path/filepath`. Text files are one call, with Go's default modes `0o644` (files) and `0o755` (directories); the stubs of `go.os.*` stay what they are (`open`, `create`, `openFile`, `rename`, `remove`, `removeAll`, `readDir`), and the DSL never hides a Go type (`File`, `FS`, `DirEntry`, `FileMode`).

| Call | Go |
|---|---|
| `readText(path)` | `string(os.ReadFile(path))`, throws `GoError` |
| `readTextOrNull(path)` | `null` only for `fs.ErrNotExist`; other errors are thrown |
| `fsys.readText(name)` | `fs.ReadFile(fsys, name)` on any `fs.FS` (`dirFS(dir)!!`, an embedded `go.embed.FS` from `@GoEmbed`) |
| `writeText(path, text, perm = 0o644)` | `os.WriteFile` (its close is checked) |
| `appendText(path, text, perm = 0o644)` | `O_WRONLY\|O_CREATE\|O_APPEND`; the close completes a write and is thrown |
| `forEachLine(path) { line -> }` | `os.Open`, `bufio.Scanner`, `rt.Check(scanner.Err())` (P-308); a line over 64 KiB throws `bufio.ErrTooLong` |
| `exists(path)` | `os.Stat`: true for a file or a directory, `ErrNotExist` is false, other errors are thrown |
| `mkdirAll(path)` | `os.MkdirAll(path, 0o755)` (the stub `mkdirAll(path, perm)` stays) |
| `copyFile(src, dst, perm = 0o644)` | open, `io.Copy`, checked close of `dst` |
| `copyTree(src, dst)` | `os.CopyFS(dst, os.DirFS(src))`: never overwrites (`fs.ErrExist`) |
| `writeAtomic(path, perm = 0o644) { writeString(..) }` | `os.CreateTemp` in the same directory, the block (receiver `File`), `Chmod`, `Sync`, `Close` (checked), `Rename`; on a failure the temporary file is closed and removed and `path` is untouched |
| `withTempDir(pattern = "gokt-*") { dir -> }` | `os.MkdirTemp("", pattern)`, `os.RemoveAll(dir)` on every way out |
| `walk(root) { path, entry -> }`, `fsys.walk(root = ".") { path, entry -> }` | `filepath.WalkDir` / `fs.WalkDir`; the block returns `null` (go on), `skipDir`, `skipAll` or another error (thrown by `walk`); an error of Go's walk (a missing root, an unreadable directory) is thrown before the block is called, so `entry` is never null |
| `walkFiles(root)`, `fsys.walkFiles(root = ".")` | every entry that is not a directory, as a `List<String>` in walk order; `walkFiles(dir).filter { it.endsWith(".kt") }` is the filtered form |

```kotlin
import gokotlin.fs.*

fun storeConfig(dir: String, text: String) {
    writeAtomic("$dir/config", FileMode("600".toInt(8))) { writeString(text) }
}

fun main() {
    withTempDir { dir ->
        writeText("$dir/a.txt", "one\ntwo\n")
        appendText("$dir/a.txt", "three\n")
        forEachLine("$dir/a.txt") { println(it) }
    }
}
```

- Cleanup errors follow spec 08 0.2: closing a file that was only read, and removing a temporary file or directory, drop their error (`closeResult()`, as `defer f.Close()` in Go); the close that completes a write is checked and thrown.
- A call that ends a function is a `defer` of the function (P-248), with a block body and with the expression body of a `Unit` call (`fun f(p: String) = forEachLine(p) { }`, P-294).
- Not offered: `move` / `delete` (`rename`, `remove`, `removeAll` say what they do), a `File` or path type, `**` globs. Walks (P-288): lexical order per directory (`a/b` before `a.txt`, sort when the byte order matters), the root itself is the first entry, `skipDir` on a file skips the rest of its directory, the block is one Go func literal (`return@walk skipDir` leaves it, no non-local `return`); see golden `fs_walk`.
- `FileMode("600".toInt(8))` is folded to `fs.FileMode(0o600)` (ADR-0049); the golden `fs_dsl` runs in a temporary directory it makes itself.

### Processes: `gokotlin.exec` (P-282, [ADR-0038](adr/0038-stdlib-ext-sources.md), spec 08 section 5)

A compiler-shipped extension (`stdlib/ext/exec/Exec.kt`, added by `import gokotlin.exec.*`, all `inline`, no Go of its own) over `os/exec`. The receiver of the `command { }` block is the bound `*exec.Cmd`: every Go field is already a property (`dir`, `env`, `stdin`, `stdout`, `stderr`, `waitDelay`) and `run()`, `start()`, `wait()`, `output()` work on it. Arguments never go through a shell; a shell is `command("sh", "-c", script) { }`, written out. Output is not trimmed (`.trimEnd()` for a line).

| Call | Go |
|---|---|
| `command(name, vararg args) { }` | `exec.Command(name, args...)`, then the block; the `Cmd` is returned, not started |
| `command(ctx, name, vararg args) { }` | `exec.CommandContext(ctx, ..)`: the process is killed when `ctx` is done |
| `inheritEnv(vararg kv)`, `inheritEnv(list)` | `c.Env = append(os.Environ(), kv...)` |
| `inheritIO()` | `c.Stdin = os.Stdin; c.Stdout = os.Stdout; c.Stderr = os.Stderr` |
| `stdinText(text)` | `c.Stdin = strings.NewReader(text)` |
| `outputText()`, `combinedText()` | `string(c.Output())`, `string(c.CombinedOutput())`; a non-zero exit throws a `GoError` |
| `runExitCode()` | `c.Run()`, the status of an `*exec.ExitError` (-1 when a signal killed it, also for `exec.ErrWaitDelay`); not found, a start failure, a context that is done and an error of a writer after the process exited are thrown |
| `GoError.exitCode: Int?` | `ExitError.ExitCode()`, null for any other error |
| `GoError.stderrText` | `ExitError.Stderr` as a string (filled by `Output()` when `stderr` is not set), empty otherwise |
| `forEachOutputLine { line -> }` (P-286) | `StdoutPipe`, `Start`, a `bufio.Scanner` loop, `Wait`; stdout only, the line break is not part of the line. A non-zero exit throws after the last line (`GoError.exitCode`). When the block throws, or the scanner fails (`bufio.ErrTooLong`), the process is killed and waited for first (no zombie), then the exception / the scanner error goes on |
| `terminateGracefully(grace)` (P-286) | for `command(ctx, ..)`: `c.Cancel = func() error { return c.Process.Signal(syscall.SIGTERM) }` and `c.WaitDelay = grace`: a done context sends `SIGTERM`, and a process still running after `grace` is killed (the pipes are closed). Without a context Go's `Start` fails |

```kotlin
import gokotlin.exec.*

fun action(dir: String, name: String): String =
    try {
        command("$dir/$name") { this.dir = dir; inheritEnv("MODE=ci") }.combinedText()
    } catch (e: GoError) {
        throw IllegalStateException("$name failed (${e.exitCode}): ${e.stderrText}")
    }

fun goTest(dir: String) = command("go", "test", "./...") { this.dir = dir; inheritIO() }.run()

fun status(script: String): Int = command("sh", "-c", script) {}.runExitCode()
```

```kotlin
val (ctx, cancel) = background().withCancel()
val cmd = command(ctx, "sh", "-c", script) { terminateGracefully(2.seconds) }
cmd.forEachOutputLine { line -> if (line == "ready") cancel() else println(line) }
```

- After a handled `SIGTERM` that exits with status 0, `Wait` still throws the context error (`context canceled`, `exitCode` null; Go's rule for a `Cancel` that ran): read `cmd.processState!!.exitCode()`. A process that ignores `SIGTERM` ends with `signal: killed` (`exitCode` -1) after `grace`. Golden `exec_stream`.
- Not offered: a stderr line callback (set `stderr`), pipelines (later, with pipefail), process groups and `SysProcAttr` (plain interop).
- The vararg call compiles to `exec.Command(name, "-c", script)`, the arguments written at the call when they are constants or `val`s, else `_t1 := []string{..}; exec.Command(name, _t1...)` (Q687, P-291); the golden `exec_dsl` runs `go`, `sh`, `cat`, `pwd` and `sleep` only.

## Logging: gokotlin.slog (P-283, spec 08 section 4)

`import gokotlin.slog.*` adds a small helper package over `log/slog` (compiler-shipped, all-inline, opt-in by import; ADR-0038). It emits the Go a Go developer writes by hand. The raw API (`go.log.slog.*`) stays usable next to it.

| Function | Go |
|---|---|
| `jsonLogger(w) { level = LevelDebug }` | `opts := &slog.HandlerOptions{}; opts.Level = slog.LevelDebug; slog.New(slog.NewJSONHandler(w, opts))` |
| `textLogger(w) { }` | the same with `slog.NewTextHandler` |
| `attr(key, value)` | `slog.String`, `Int`, `Int64`, `Bool`, `Float64`, `Duration`, `Time` for `String`, `Int`, `Long`, `Boolean`, `Double`, `Duration`, `Time`; any other type (and `null`, a `slog.LogValuer`) is `slog.Any` |
| `log.ifEnabled(level) { }` | `if log.Enabled(context.Background(), level) { .. }`; the block has the logger as receiver |
| `log.ifEnabled(ctx, level) { }` | the same with an explicit `ctx` (there is no implicit context) |

The block of `jsonLogger` / `textLogger` has the bound `slog.HandlerOptions` as receiver (`level`, `addSource`, `replaceAttr`); `w` is any `io.Writer` (`stdout`, a file, a buffer). `slog.New` and both handler constructors are non-null (P-278), so no `!!`.

```kotlin
import gokotlin.slog.*
import go.log.slog.*
import go.os.stdout

val log = jsonLogger(stdout) { level = LevelDebug }.with("service", "api")
log.info("run started", attr("repo", repo), attr("run", id))
log.info("run queued", "repo", repo, "run", id)          // Go's key-value form, no DSL needed
log.ifEnabled(LevelDebug) { debug("tree", attr("hash", treeHash(dir))) }
```

- Go's key-value form works unchanged: `log.info("msg", "k", v, "k2", v2)` is `log.Info("msg", "k", v, "k2", v2)`; an `Attr` (`attr(..)`, `slog.String(..)`) may be mixed in (P-270).
- **A Kotlin `Pair` is not a key-value pair.** `log.info("msg", "userId" to 123)` hands Go a `rt.Pair` struct: `go vet` fails (`should be a string or a slog.Attr`) and slog prints `!BADKEY="(userId, 123)"`. Write `log.info("msg", "userId", 123)` or `log.info("msg", attr("userId", 123))`.
  - **The compiler warns (P-293)** at the `Pair`, with `.kt:line:col`, and the build goes on (the Go is what you wrote): `app.kt:7:22: warning: a Kotlin Pair is one value in the ...any of slog.Logger.Info, not a key and a value: slog logs it as !BADKEY and go vet fails; pass the key and the value as two arguments ("k", v) or as attr("k", v) of gokotlin.slog`.
  - **Where:** only the key-value functions of `log/slog`, those that `go vet` checks plus `slog.With`: the package functions `debug`, `info`, `warn`, `error`, their `...Context` forms, `log`, `group`, `with`, the `Logger` methods of the same names (`with` too) and `Record.add`. Any other Go `...any` is no key-value list, so a `Pair` there is no finding: `fmt.println("k" to 1)` prints `(k, 1)`, as Kotlin does. A `vararg` function of the program, a `Pair` inside a list (`listOf("k" to 1)`) and a typed Go parameter are not checked either.
  - **Which argument:** the one slog reads as a key. A `String` is a key and takes the next argument as its value, so `log.info("m", "p", "k" to 1)` (the `Pair` is the value of `p`, logged as `p="(k, 1)"`) is no finding; an `Attr` is a whole attribute; any other value is one `!BADKEY`, a key follows. After a value that may or may not be a string (`Any`, an interface, `String?`, a type parameter) the position is unknown and a `Pair` there is not reported. A spread `*arrayOf(..)` is read element by element; a spread of another array of `Pair`s at a key position is reported too (`fun kv(log: Logger, vararg ps: Pair<String, Any?>) = log.info("m", *ps)`, reported in `kv`; `go vet` does not check a spread). One warning per call, at the first `Pair`; a call in an `inline` function is reported once, at the function. Golden `slog_pair_warning` (warnings, the Go, the `go vet` findings and the `!BADKEY` output).
- `info(msg, vararg Any?)` is a member of the stub and always wins over an extension, so there is no typed `info(msg, vararg Attr)`.
- Not in the package: logger names (`log.with("logger", "app")`), a builder or config object, own levels, `with` / `withGroup` sugar (members of the stub: `log.withGroup("db").run { info(..) }`), custom handlers (`slog.new(handler)` is plain interop).
- To drop the time key in a test, set `replaceAttr = { _, a -> if (a.key == "time") Attr() else a }` in the block (golden `slog_dsl`).
- The generated Go has some noise (a pointer temporary per `attr`): Q701..3, P-291. `context.Background()` is no longer checked (P-320).

## Export to Go (P-37, [ADR-0030](adr/0030-export-to-go.md))

*What a Go consumer of a Kotlin library sees: the names, errors (`@Throws`), default arguments (`@GoOverloads`), types, inheritance across packages, the stability file `api.txt` and the distributable tree of `gokt export`.*

A library is a project without `fun main`; each Kotlin package is a Go package (`gen/<package path>`, import path `<module>/gen/<package path>`), and a Go program imports it with `require` + `replace`, or from a repository that holds the tree of `gokt export` ([distribution](#distribution-gokt-export-p-44)). **The surface is what D22 says:** every `public` declaration is exported, `private` is not. `internal` stays exported when the library has several Kotlin packages (Go has no module-internal visibility, `hidden()` is `core.Hidden()`); it is outside the stability promise and `api.txt` marks it `// internal`.

**Export mode.** A name that a Go consumer types is a promise, so the compiler refuses names that depend on the order of declarations. In export mode the compiler reports as an error, with `file.kt:line:col`:

```
Core.kt:6:1: error: exported overload `show` has the Go names Show_Int, Show_String: name all but one with @GoName
Core.kt:21:1: error: exported `counter` would be `Counter_2` in Go because `Counter` is taken by another declaration: name one of them with @GoName
```

- An **exported overload** (functions, member functions, constructors of one name) needs `@GoName` on all but one; the one without it keeps the plain name (`Show`). An **exported name that got a number** (`Counter_2`: a class `Counter` and a top-level `var counter`, a property and a function of one name in a class) needs `@GoName` on one of the two; the number goes to the declaration that yields (a type keeps its name before a property, a property before a function, ADR-0047).
- **Private and internal overloads are not checked** and keep the mangling, and so does every declaration in a normal `gokt build`: the same source builds with `Show_Int` / `Show_String` / `Counter_2` as always (the golden `export_mangled` pins it), without a new error.
- Export mode is switched on by `gokt build --export-check`, and by the commands that make a library for Go consumers (`gokt export`, `gokt api-dump`, `gokt api-check`, P-43 / P-44). The interop tests (`./gradlew interopTest`, `tests/interop/<project>`: a Kotlin library, a `go.mod`, a Go `_test.go` that imports `<module>/gen/<package>`) build with it and also build twice and require a byte-identical `gen/`.

**Doc comments (P-247).** The KDoc of a declaration is the Go doc comment of what is made of it, so `go doc` and pkg.go.dev show it: a function, a class (its type; an open class's interface), a constructor (`NewPtOnAxis`; the primary constructor has no KDoc of its own, the class's describes it), a member function, a property (its struct field, its accessor method `Name()`, or its package `var` / `const`; a property of the primary constructor takes the KDoc written on its parameter), an interface method, an enum class and each documented entry (`ColorRed`), an object (its value `Registry`), a companion function or constant, and the exported wrapper of a `@Throws` function. The text is kept as written: the first sentence first, `@param` / `@return` as plain lines, Markdown and `[links]` unchanged. The declaration's `//line` directive stands above the comment, separated from it by an empty line (P-320, RW-15: a directive below the comment made gofmt add an empty `//` line to it); it names the line that the declaration lands on, so stack traces and Delve show the `.kt` line of the declaration (its column is not kept). A KDoc that starts on the first lines of a file, and a variable with a `//go:embed` directive, keep the directive below the comment. Not in an application only: the same comments are in a normal `gokt build` (golden `kdoc_comments`).

**Comments in function bodies (P-547).** A `//` or `/* */` comment between the statements of a body, or between the branches of a `when`, stands in the Go function above the first statement that is made of the
statement behind it; a comment at the end of a line stands above the statement of that line. Left out are a comment inside an expression (between arguments, before a `.map { }` of a chain, behind an
`if` without braces), one at the end of a block with no statement behind it, one whose statement is folded away, and the comments of an inline function at its call sites. The text is always written as
`// text`, so `//go:embed` in a Kotlin body is no Go directive. The `//line` mapping is the same with and without comments. Golden `body_comments`.

**Names the compiler keeps** (decision #14): an extension is `String_shout(s)` (`@GoName("Shout")` renames it), a generic member of a class is the package function `Box_map(b, f)`, a companion function is `CounterCreate()` (`<Class><Member>`); constructors are `NewCounter(...)`. `@GoName("Pt")` on a class renames what is made of its name too (`NewPt`, `PtBase`, `PtEntries` of an enum); a `@GoName` on a constructor names that one `NewPtOnAxis`.

```kotlin
@GoName("ShowInt") fun show(n: Int): String = ...   // ShowInt
fun show(s: String): String = ...                    // Show
@GoName("Tally") var counter = 0                     // next to `class Counter`: Tally, not Counter_2
```

### Errors: `@Throws` (P-39, ADR-0030 #5)

A function without `@Throws` panics with its exception like any Kotlin function, and a Go consumer may wrap it with `rt.Try(func() T { return core.Risky(n) })`. A **`@Throws`** function is `(T, error)` for Go:

```kotlin
@Throws(ParseError::class)
fun parseUser(s: String): Int { ... throw ParseError("empty input", 0) ... }
@Throws fun verify(n: Int) { ... }
```

```go
v, err := core.ParseUser("42")        // func ParseUser(s string) (int, error)
err := core.Verify(0)                  // func Verify(n int) error        (a function without a result)
var pe *core.ParseError
errors.As(err, &pe)                    // the error IS the Kotlin exception: the same object, the stack of its throw
errors.Is(err, strconv.ErrSyntax)      // the cause chain (Unwrap) is the Kotlin cause chain
```

- The exported name is the wrapper; the body is the unexported `parseUser`, which panics. A `Unit` function returns just `error`. A function with a `Pair` / `Triple` result has the Go results of its components and the error (P-363, after 0.11.0; it was `(*rt.Pair[A, B], error)` before): `@Throws fun parseRange(s: String): Pair<Int, Int>` is `func ParseRange(s string) (int, int, error)` under `rt.Try2`, a nullable one has its niche or its `ok` flag before the error (`(string, int, bool, error)`, `rt.Try3` / `rt.Try4`), a `suspend` one runs under `rt.TryCtx2` .. `rt.TryCtx4`; when it throws, the values are their zero values. Kotlin code of another package destructures the values, `a, b := rt.MustValues2(core.ParseRange(s))` (`rt.MustCtxValues2` for `suspend`), and makes the pair around them where it keeps one. A success returns a literal `nil` (never a typed nil).
- Kotlin code of **the same package** calls the body directly: the exception passes through as in any Kotlin function (`try` / `catch` behave as always). Kotlin code of **another package** of the project calls the wrapper and throws its error again (`rt.Must(core.ParseUser(s))`, `rt.Check(core.Verify(n))`, `rt.Rethrow` underneath): the same exception object, so the stack still shows the place of the original `throw`.
- Allowed on a **public top-level function** (extensions too) and a **public method of a final class**. Everything else is an error at the declaration: a member of an interface, of an open or abstract class, an override (they cannot add a result), a private or internal function (no Go consumer), an object / companion member, a member function with type parameters of its own (it is a Go function), `inline` functions, `main`. A **generic** top-level function and a member of a generic final class are allowed (P-139): the wrapper repeats the type parameters (`func First[T any](xs []T) (T, error)`, `func (b *Box[T]) Get() (T, error)`) and passes them to the body; a Kotlin caller of another package passes the type arguments (`core.First[int](xs)`). A `suspend` function is allowed (see below).
- `::parseUser` of a `@Throws` function in its own package is the body (with pair results, the adapter that makes the pair of the function type); from another package it is an error (call it in a lambda).
- Stack traces of an exception thrown in a library package (`example.com/app/gen/core`) show its Kotlin frames (`core.parseUser (Core.kt:11)`) like those of `main`: `rt` takes every frame whose `//line` file is a `.kt` file for a Kotlin frame.

### `suspend` functions seen from Go (P-42, ADR-0030 #6)

A `suspend` function is `F(ctx context.Context, ...)` for a Go caller (ADR-0029): the Go caller passes its own context, and cancelling it (`WithCancel`, `WithTimeout`, a deadline) cancels the Kotlin coroutine, so a `delay` or a channel operation inside returns at once. **The consumer must pass a live `ctx`** the first time: `context.Background()` or one derived from it; a `nil` context is a Go bug as everywhere.

```kotlin
@Throws(FetchError::class)
suspend fun fetch(n: Int): Int { delay(5); return n * 2 }
suspend fun plainFetch(n: Int): Int = ...        // no @Throws
interface Source { suspend fun fetch(n: Int): Int }
suspend fun twice(f: suspend (Int) -> Int, n: Int): Int = f(f(n))
```

```go
v, err := core.Fetch(ctx, 21)               // func Fetch(ctx context.Context, n int) (int, error)
errors.Is(err, context.Canceled)            // true when ctx was cancelled during the call; err == ctx.Err()
errors.Is(err, context.DeadlineExceeded)    // ... when its deadline passed
n := core.PlainFetch(ctx, 21)               // no @Throws: a cancelled ctx panics with the CancellationException
core.Twice(ctx, func(ctx context.Context, x int) int { return x + 3 }, 1)
type goSource struct{}
func (goSource) Fetch(ctx context.Context, n int) int { ... }   // a Go type implements a suspend interface method; Kotlin calls it with the context of its caller
func (goSource) IsSource_() {}                                   // and the marker of the Kotlin interface (P-354)
```

- **With `@Throws`** the wrapper is `(T, error)` as in the section above, and a `CancellationException` that ends the call because `ctx` is done is returned as `ctx.Err()` (`context.Canceled` / `context.DeadlineExceeded`). Any other exception is the error itself, as for a function that does not suspend. A `CancellationException` that the function raised while `ctx` is still live (a `withTimeout` inside the body, a cancelled inner job, a thrown `CancellationException`, P-139) is an error that is the exception for `errors.As` / `errors.Unwrap` and the context error for `errors.Is`: `errors.Is(err, context.DeadlineExceeded)` for a `TimeoutCancellationException`, `errors.Is(err, context.Canceled)` for any other.
- **Without `@Throws`** the function panics like any exported function; a cancellation is the panic with the `CancellationException`.
- Kotlin code of another package calls the wrapper as `rt.MustCtx(ctx, func() (int, error) { return core.Fetch(ctx, n) })`: `ctx.Err()` is thrown as the `CancellationException` again, so the calling coroutine ends as cancelled and a `catch (e: CancellationException)` sees it.
- `suspend` extensions (`String_shout(ctx, s)`), members of a final class and `suspend` function-typed parameters (`func(ctx context.Context, x int) int`) follow the same rule. A suspend `operator` function and a suspend `@GoOverloads` function are errors.
- Scope builders (`runBlocking`, `coroutineScope`) are not exported. A `CoroutineScope` receiver or parameter in a public signature is a `*rt.Scope` (`core.CoroutineScope_ticker(s, 3, f)`); a Go caller gets one only inside `rt.CoroutineScope(ctx, func(ctx, s) ...)` / `rt.RunBlocking`, which return when the coroutines launched in it have ended, so a coroutine cannot outlive its `ctx`.

### Default parameters: `@GoOverloads` (P-38, ADR-0030 #9)

A Go function has no default arguments, so a function with defaults is exported with its **full signature only**: `fun parseUser(s: String, strict: Boolean = false)` is `ParseUser(s string, strict bool)`, and an unannotated function never grows variants. `@GoOverloads` adds one variant for every trailing-default prefix, named after the Go name and the number of Go parameters of the variant (an extension receiver counts, the receiver of a method does not):

```kotlin
@GoOverloads
fun configure(name: String, port: Int = 8080, tls: Boolean = false): String = ...
```

```go
core.Configure("a", 9000, true)   // the full function
core.Configure2("a", 9000)        // tls = false
core.Configure1("a")              // port = 8080, tls = false
```

- A variant calls the full function and fills the omitted arguments **like a Kotlin call does** (`DefaultArgsLowering`): the default expressions run once per call, in declaration order, and may read the parameters before them (`retries: Int = port / 1000`). An extension is `String_shout1(s)`, a method `c.Add1(by)` (`c.Add0()` without a parameter). A `@GoName("Render")` on the function names the full one, the variants derive from it (`Render1`). The variants of a `@Throws` function have the `(T, error)` wrapper too. The variants are for Go: Kotlin code calls the function with its defaults. An `internal` function that a multi-package library exports gets no variants (a warning says so): make it `public`.
- The variant names take part in the name check of export mode: another exported declaration with the name of a variant (`fun parseUser1(s: String)` next to the variants of `parseUser`) is the usual error (`name all but one with @GoName`).
- Allowed on a public top-level function and a public method of a final class. A private or internal function, or one without defaults at the end of its parameters, is a **warning** (nothing to export); an interface / open / abstract member, an override, a generic, `suspend` or `inline` function are **errors**.
- **Constructors** (P-81): `class Config @GoOverloads constructor(val name: String, val port: Int = 80)` has `NewConfig(name, port)` and `NewConfig1(name)`; a secondary constructor with the annotation works the same. The variant is a secondary constructor that delegates to the annotated one, and the defaults are filled like a call's (once per call, in order). `@GoName("NewCfg")` on the constructor names the full one and the variants derive from it (`NewCfg1`). Without the annotation only the full constructor exists. The constructor of an open / abstract, generic, enum, inner, object or value class is an error; two constructors of the class that share a Go name still need `@GoName` on all but one (the usual export-check error).

### Types: what a Go consumer sees (P-40, ADR-0030 #7 #12 #15)

Every row is one assertion of `tests/interop/export_types/types_test.go` (a Go program that imports the exported Go of a two-package Kotlin library); the golden `export_types` pins the Go of the same shapes.

| Kotlin | Go |
|---|---|
| `class Point(val x: Int, var y: Int)` | `NewPoint(x, y) *Point`, fields `p.X`, `p.Y`, methods `p.Sum()` |
| property with a custom getter | method `Fahrenheit()` (a field only for a stored property of a final class) |
| `class Meter private constructor(...)` + `companion fun create(v)` | `newMeter` (unexported), `MeterCreate(v)` |
| `class Box<T>(var item: T)` | `Box[T any]`, `NewBox(item)` / `NewBox[string]("s")`, field `b.Item`; a generic member `fun <R> map(...)` is the package function `Box_map(b, f)` |
| `fun <T> firstOr(xs: List<T>, d: T)` | `FirstOr[T any](xs []T, d T) T` |
| `fun String.shout()` | `String_shout(s)` |
| `data class Num(val v: Int, val label: String)` | `NewNum(v, label) *Num`, fields, `Copy(v, label)`, `Equals(other any)`, `HashCode()`, `String()`. `==` on two `*Num` compares the pointers, **not** Kotlin's `==`: use `Equals` (Q291) |
| `enum class Color` | `type Color int`, `ColorRed` .., `ColorEntries`, `ColorValueOf(name)` (an unknown name panics with `IllegalArgumentException`), `String()`, member functions and properties as methods (`ColorBlue.Rgb()`) |
| `object Registry` | the variable `Registry` of type `*RegistryType` (exported when the library has several Kotlin packages, else the unexported `*registry`) |
| `interface Named` (default bodies allowed) | `type Named interface` with the marker method `IsNamed_()`; **a Go type can implement it** (all its methods, also those with a default body, and the empty marker `func (g goNamed) IsNamed_() {}`, P-354) and be passed to Kotlin. The marker is what makes Kotlin's `is Named` nominal: a Go type with the other methods only is no `Named` (a compile error where Go converts it to one). Pass a nil value as the nil interface, not as a typed nil pointer (`var p *goNamed; use(p)`): Go's typed nil in an interface is not nil, so Kotlin's `!!` and `== null` see a value and its methods run on a nil receiver (Q882, by design) |
| `fun interface Handler` | `type Handler interface`, and `HandlerFunc` (a Go func is a `Handler`; exported with several Kotlin packages); `HandlerFunc` has the marker `IsHandler_()` |
| `sealed interface Expr` | a Go interface with an unexported marker: a Go type cannot implement it (a compile error, not tested), the type switch `switch e := e.(type) { case *shapes.Lit: ... }` works |
| `open class Animal` | `type Animal interface`, `AnimalBase`, `NewAnimal(name) Animal`, `NewDog(name) *Dog`; methods only, no fields. Extending it from Go: see [below](#open-classes-and-default-bodies-across-packages-p-41-adr-0030-8) |
| `fun tail(p: String, vararg rest: Int)` / `fun row(vararg tokens: String, block: () -> Unit)` | `Tail(p string, rest ...int)`, a Go variadic; a `vararg` that is not the last parameter is a slice parameter, `Row(tokens []string, block func())` (P-428): a Go caller passes `[]string{"a"}` or nil, which the function reads as an empty array. `api.txt`: `func Tail(string, ...int)`, `func Row([]string, func())`. A `@GoOverloads` variant that leaves out the parameters after the vararg has it last again, so it is variadic there (`Styled1(styles ...string)` next to `Styled(styles []string, width int, height int)`) |
| `MutableList<T>` parameter or result | `*[]T`: `shapes.Total(&xs)`, and the elements Kotlin appends are seen by Go (ADR-0004, Q64). The `List` view of it is a snapshot |
| `List<T>`, `Map<K, V>`, `Set<T>` | `[]T`, `map[K]V`, `map[T]struct{}` |
| `String?`, `Int?` | `*string`, `*int` (`rt.Ptr(5)` makes one) |
| `List<T>?` | `[]T`: nil is `null`, **and** an empty list (Q292); `maybeList(-1)` gives nil |
| `Pair<A, B>` / `Triple<A, B, C>` result of a function or method | Go results `(A, B)` / `(A, B, C)` (P-349; a nullable one has a `nil` niche component or a trailing `ok bool`, see [Pair, Triple and destructuring](#pair-triple-and-destructuring-s2-08)): `name, area := shapes.Largest(list)`; with `@Throws` the error follows them, `(A, B, error)` (P-363). A Go type that implements a Kotlin interface with such a method declares the same results |
| `X?` result of a function or method, `X` a value class with several properties | Go results `(X, bool)` (P-374): `seg, ok := shapes.Find(xs, 5)`; `false` is null (with the zero `X`). A Go type that implements a Kotlin interface with such a method declares the same results. A parameter or property of type `X?` is `rt.Opt[X]` |
| The Kotlin twin of a member that implements a Go method with several values | Go results of its `Pair` / `Triple` (`ReadRune_() (rune, int)`, P-375), next to the Go method itself |
| `Pair<A, B>` elsewhere (parameter, property, element, function type), `Result<T>` | `*rt.Pair[A, B]` (fields `First`, `Second`), `*rt.Result[T]` (`IsFailure()`, `Value()`, `Exception()`): public signatures mention `rt` types, which is accepted (ADR-0030 #12), `rt` is versioned with the compiler (ADR-0022) |
| `class AppError(message: String, val code: Int) : Exception(message)` | `*AppError` is a Go `error`; a thrown one is a panic, `rt.Try` / `errors.As(err, &ae)` reach it and its fields |

- **A `val` of a final class is a field that Go can write** (`n.V = 3`): Kotlin code does not expect it, so a Go consumer must not write a `val` field. Changing `val x = 1` into `val x get() = 1` turns the field `X` into the method `X()`: an API break that Kotlin does not see, which the API listing (P-43) is for (Q285).
- **A public `ByteArray` property of a class with struct tags is a `[]byte` field** (`Body []byte`, P-419), what `encoding/json` and a Go consumer read; its constructor parameter and every other `ByteArray` of the API stay `[]int8` (`NewEnvelope(kind string, body []int8)`). Golden `bytearray_json_field_export`.
- The types of `rt` that appear in public signatures (`rt.Pair`, `rt.Result`, `rt.Throwable` through the exceptions) are part of the API, and a consumer's `go.mod` requires `rt` at the version of the generating compiler (Q290, P-44).

### Open classes and default bodies across packages (P-41, ADR-0030 #8)

A class may extend an open class, or implement an interface with default bodies, **of another Kotlin package** (the S8-02 limit is gone): `zoo.Cat : shapes.Animal`, `zoo.Robot : shapes.Named`. Calls through the interface value reach the override, in Kotlin and in Go (`tests/interop/export_inherit`, golden `export_inherit`). In a project with several Kotlin packages the pieces of the class model (ADR-0002) that such a class needs are exported; single-package output is unchanged:

| In package `shapes` | Go |
|---|---|
| `open class Animal(name)` | `Animal` (interface), `AnimalBase` (struct), `NewAnimal(name)`, and the **protected** pieces `InitAnimal(a *AnimalBase, name)` (the constructor body) and `SetAnimalSelf(a *AnimalBase, self Animal)` (links the base to the most-derived value) |
| `interface Named { fun greet() = ... }` | `Named` (interface) and the **protected** default bodies `Named_Greet(self Named) string` |

A class of another package embeds the base and calls them (`shapes.SetAnimalSelf(&c.AnimalBase, c)` then `shapes.InitAnimal(&c.AnimalBase, name)`; a forwarder `func (r *Robot) Greet() string { return shapes.Named_Greet(r) }`). The compiler writes that code for a Kotlin subclass. The pieces are listed as *protected* (`GoNaming.protectedExports`, like `internalExports` for `internal`; `api.txt` prints `// protected`) and are outside the stability promise.

**Go subclasses are possible but not promised.** The recipe is what the generated code does: embed `shapes.AnimalBase`, define the overriding methods, and link then initialise (`SetAnimalSelf` first, because a constructor body may call virtual members). A Go type may also implement an interface with default bodies by calling the `Named_Greet` functions. It works today (the interop test pins it) but is documented unsupported: it fixes the layout of ADR-0002 (`self`, `Init...`) as public API, which this version does not promise. A Go type that embeds the base and skips the link no longer nil-dereferences: in a project with several Kotlin packages, or built with `--export-check`, every read of `self` is `selfOrPanic()`, which panics with an `IllegalStateException` that names the class (`Animal: the embedded AnimalBase is not initialised ... call SetAnimalSelf(&x.AnimalBase, x) first`; `rt.UninitializedBase`). A plain single-package `gokt build` keeps the bare `a.self` (and the nil dereference of an unlinked base) so that application output stays as it was.

Not supported: a `companion object` that extends a class, and a sealed hierarchy across packages (Kotlin forbids the latter outside the module).

### Stability: `api.txt` (P-43)

The Go surface of a library is a promise, and a Kotlin change can break it without Kotlin noticing (`val x = 1` is the field `X` of a final class, `val x get() = 1` is the method `X()`). `gokt api-dump` writes what a Go consumer can name to `api.txt`; commit it. `gokt api-check` fails when the code no longer matches:

```
$ gokt api-check
gokt: the Go API differs from api.txt (- is in the file, + is in the code; fix the code, or run gokt api-dump to accept):
- geom: field Gauge.Level int
+ geom: method (*Gauge) Level() int
```

- Exit 0: equal, or the surface only **grew** (the additions are printed; `--strict` makes them a failure too, the setting for a library that wants every change reviewed). Exit 1: something is gone or changed (a field turning into a method is a removal and an addition), or the project does not build. Accepting an intended change is `gokt api-dump` and committing the new file.
- Without `--dir` both commands build the project in export mode (`--export-check`, a no-op when `gen/` is up to date) and describe `gen/`. `--dir <dir>` describes a directory of generated Go as it is: a distributed module has no Kotlin, and `gokt api-check --dir . ` on a downloaded tree is the check that the tree still has the promised surface. The file defaults to `api.txt` in the project root (in the working directory with `--dir`).
- The work is done by `gokt-api` (the `bind` module, `go/packages` and `go/types` over the Go files; no Kotlin compiler involved). The JVM CLI finds it as `GOKT_API`, as `gokt-api` next to the `gokt-bind` that `GOKT_BIND` names (the native `gokt` installs both), or builds it from `GOKT_BIND_DIR` (the checkout).

A class that embeds an open base (`Dog` embeds `AnimalBase`) is listed with the methods it gets from the base too (`method (*Dog) Name() string`), so removing or renaming a member of the base shows in the lines of every subclass (Q411). Struct tags, constant values and parameter names are not recorded.

**The line format is an API too** and stays stable from the first release. A file is a header of `#` lines (ignored by the check) and one line per exported thing, sorted by package, then by name (a type, then its fields, interface methods and methods):

```
# gokt api v1
# written by gokt api-dump; checked by gokt api-check; do not edit by hand
# rt github.com/CaspianVahagn/gokotlin/rt v0.2.0
# uses rt = github.com/CaspianVahagn/gokotlin/rt
geom: type Circle struct
geom: field Circle.Radius float64
geom: method (*Circle) Grow(float64) *Circle
geom: func Distance(*Point, *Point) float64
geom: func FirstOr[T any]([]T, T) T
geom: func Pair(int, string) (int, string)
geom: func Pairs([]int) []*rt.Pair[int, string]
geom: type Color int
geom: const ColorRed Color
geom: var ColorEntries []Color
geom: type Shape interface
geom: imethod Shape.Area() float64
geom: type Animal closed interface
geom: type Alias = Circle
geom: method (*Counter) Reset() // internal
geom: func InitAnimal(*AnimalBase, string) // protected
```

| Line | Meaning |
|---|---|
| `<pkg>: func Name[T any](P, ...Q) R` | an exported function; parameter *types* only (names are not part of a Go type and renaming a Kotlin parameter is not a break), results as `R` or `(R, error)`, type parameters with constraints |
| `<pkg>: type Name[T any] <kind>` | `struct`, `interface`, `closed interface` (it has an unexported method: only the package, or a type that embeds its base struct, implements it), `constraint <set>`, `= <type>` for an alias, or the underlying type of a named type (`int`) |
| `<pkg>: field Type.Name T` | an exported struct field (an embedded one is named by its type) |
| `<pkg>: method (*Type) Name(...) R` | a method declared on the type; `(*Type)` or `(Type)` is the receiver kind |
| `<pkg>: imethod Type.Name(...) R` | an exported method of an interface (embedded interfaces are flattened) |
| `<pkg>: const Name T`, `var Name T` | the type of a constant (not its value) or variable |
| `// internal` | an `internal` Kotlin declaration that is exported only because a project with several packages needs it: outside the promise |
| `// protected` | the pieces of an open class or default body that another package needs (`InitX`, `SetXSelf`, `X_Method`), and a `protected` member exported in a project with several packages (P-328): outside the promise |

`<pkg>` is the directory of the Go package relative to the directory that was described (`.` for the directory itself), so a library has the same lines in `gen/` and in an exported tree. Types of other packages are written with the package name (`rt.Pair`, `http.Request`), and the header lists those packages (`# uses`); `# rt` is the `rt` version of the nearest `go.mod`. Packages named `main` have no importable API and are skipped. Methods that a struct gets from an embedded base are not repeated on the embedding type (they are listed on the base). A mark that a type has applies to its members. `internal` and `protected` marks come from `.gokt-marks`, a sidecar that the compiler writes next to the generated packages (and that `gokt export` copies into the tree), so the check also works on a directory without Kotlin sources; without the file nothing is marked.

### Distribution: `gokt export` (P-44)

`gokt export --out <dir>` writes the library as a self-contained Go module that can be committed, tagged and `go get`-ed; the consumer needs Go and nothing else. See [export.md](export.md) for the full workflow (publishing, versions, `rt`, the Go proxy). In short:

- The tree is `go.mod` (the module path and `go` directive of the project, `require github.com/CaspianVahagn/gokotlin/rt` at the version of this `gokt`, and the project's other requirements), `go.sum`, the packages at **`<module>/<Kotlin package path>`** (no `gen/`; the package of `fun main` is not exported), `api.txt`, `.gokt-marks` and a `README.md` that names the compiler version. `gokt build` and `gen/` are unchanged.
- `//line` comments stay by default (a panic from the library shows the `.kt` file and line, which does not exist in the consumer's module but is the information you want); `--no-line` writes none and a panic shows the Go file and line of the tree.
- `--check` writes nothing and fails when the tree is not what an export writes now: the gate "the committed Go is up to date" (it lists what is `missing`, `changed` or `stale`).
- Only generated files are replaced or removed in `--out` (a `.go` file with the generated-code comment, a generated `go.mod` / `README.md`, `api.txt`, `.gokt-marks`), so the directory can be a repository with a licence, CI configuration and hand-written Go.

## Tooling and test conventions (S0-06, S0-07, S5-10, S8-03)

User-visible behaviour of the tools around the dialect; details live in their own documents.

- Generated Go carries `//line file.kt:line:col` directives, so panics, stack traces and Delve show `.kt` positions (S0-07, [debugging.md](debugging.md)). `gokt build --debug` writes absolute paths for IDE sessions.
- Compiler errors have the form `File.kt:line:col: error: message`; an unsupported construct is always a diagnostic, never wrong Go.
- `GOKT_VERBOSE=1`, or `--verbose` on any command (P-132, Q423: before or after the command, not after `--`), shows the diagnostic lines that a normal run keeps quiet: one `gokt: bind cache hit|miss <package>` line per Go package (P-87) and, for the native `gokt`, the full URL of each download (P-88). Errors and the summary lines are always shown. The bind cache key includes the identity (SHA-256) of the `gokt-bind` binary, so an upgrade never reads stubs of the old one (P-132, Q204); a `go.mod` that the bind itself rewrites (`go list -mod=mod`, an unpinned `require`) is reported once (`go.mod was rewritten by the Go tool while binding`) and the next build hits. The native `gokt` reads the project version from the plugin line of `build.gradle.kts` also when it is a variable, a `"$version"` string, a `gradle.properties` entry or a version catalog entry (P-132, Q356), `gokt doctor` says when the Temurin that `gokt` downloaded is not the current build and `gokt setup` / `gokt doctor --fix` refresh it (Q353), and `gokt-bind` is installed from the Go module cache first, so an offline machine that has run `gokt setup` once builds (Q355).
- Generated files start with `// Code generated by gokotlin. DO NOT EDIT.` and are `gofmt`-clean and `go vet`-clean; the same input gives byte-identical output.
- The IDE resolves `.kt` files that import Go packages after `./gradlew ideStubs` (S8-03, [ide.md](ide.md)).
- Test cases: `tests/golden` (Kotlin to expected Go and output, `./gradlew goldenTest`), `tests/debug` (Delve), `tests/e2e` (whole projects via `gokt build`, `./gradlew e2eTest`; S5-10: `http_server`, `third_party`, `io_writer`, `json`), `tests/interop` (Kotlin libraries with a Go consumer, built in export mode, `./gradlew interopTest`, P-37).

**The `rt` of `go.mod` (P-493).** The generated code calls functions of the `rt` of the compiler's own version. `gokt build` / `run` / `test` (also from `gokt-jvm` and the Gradle tasks, which run the native `gokt`) compare the `require` line of `go.mod` with that version before the compile: an older `rt` stops the build (`go.mod requires github.com/CaspianVahagn/gokotlin/rt vA, older than this compiler (gokotlin vB): run `go get github.com/CaspianVahagn/gokotlin/rt@vB``), a newer one is a warning. A `replace` of `rt`, a `go.work` that has it and a `go.mod` without the line are not checked. `go mod tidy` before the first build removes the line that `gokt init` wrote (nothing imports `rt` yet): when the generated Go imports `rt` and `go.mod` does not require it, the build writes `require` of the compiler's version again and says so (P-670; not where a `go.work` has `rt`).

## Testing (P-45, ADR-0031)

**Running tests.** Kotlin tests live in `src/test/kotlin` (`test:` in `gokt.yaml` moves them). `gokt test [options] [-- go test flags]` compiles the sources and the tests, then runs `GOWORK=off go test ./... <flags>` in the project and exits with the exit code of `go test` (1 also when the project does not compile). `gokt test -- -v -run TestCalcTest_addition -race` passes `-v -run -race` on; a package pattern after `--` replaces `./...` (P-239, GK-084): `gokt test -- -count=1 -race ./gen/app/util/` is `go test -count=1 -race ./gen/app/util/`, the tests of that package only. What counts as a package is what `go test` reads as one: an argument that is not a flag and not the value of a `go test` or build flag written apart (`-run X`, `-count 1`, `-tags a,b`, `-timeout 1m`, `-o f`; `-x=y` is one argument), before `--` / `-args` and before a flag `go test` does not know; flags alone keep `./...`, written first (`go test ./... -run X`); the hand-written `_test.go` files of the module run too. The Gradle task `goktTest` does the same (`--args="-run TestX -v"`); the build part runs in the compiler daemon like `goktBuild` (P-254). The tests are Kotlin sources of the Kotlin package they declare, so a test of package `app.util` is generated into `gen/app/util/<File>_test.go`, in the Go package of the code it tests; a test file is never the program (a `fun main` in it is not one). `gokt build` and `gokt run` do not compile the tests (a broken test does not stop `gokt run`): the build digest includes whether the tests are part of it, so a `gokt test` after a `gokt build` rebuilds once and the other way round. `gokt build --tests` compiles them without running.

The generated file of a test source is `<File>_test.go` (`CalcTest.kt` is `CalcTest_test.go`; a name that already ends in `_test` is kept). The IDE model (`./gradlew` import) analyses the test directory together with the sources.

**Test declarations stay in their package (P-159, GK-029).** A declaration of a test source (a file of `src/test/kotlin` or any file with a `@Test` function: a helper, a `const val`, a fixture class) is in a `_test.go` file, which Go compiles only into the tests of its own package. The tests of one package share their helpers; a use from another package (`import app.docker.TEST_IMAGE` in a test of `app`) is an error at each use: `'TEST_IMAGE' is declared in the tests of app.docker; test declarations are not visible to other packages (Go _test.go): move the helper to src/testFixtures/kotlin, which the tests of every package see`. Calls, property reads, constructors, members, enum entries, `object`s, callable references and types (also as a type argument) count; an `import` alone generates nothing and is no error.

**External test packages (P-453).** A test file of package `a` that starts with `@file:GoExternalTest` (`import gokotlin.GoExternalTest`) is Go's external test package: `src/test/kotlin/a/CodecTest.kt` is written as `gen/a/CodecTest_test.go` with `package a_test`, which imports `a` as any other package does. It may therefore use a fixture or another package that imports `a` (a test of `codec` with `testkit`, a test of `auth` with the DSL of `config`), which a test in the package itself cannot: that is an import cycle for Go (`Kotlin packages depend on each other (...)`). In Kotlin the file stays in package `a`: no import of `a` is needed, and the names are the Kotlin ones. Go, however, gives it only what `a` exports, and a use of anything else is an error at the use: an `internal` declaration in a project of one package (with several packages `internal` is exported already, and allowed), an `internal` helper of the tests of `a` (a public helper of them is visible, as with Go's `export_test.go`), and a call that leaves out an argument whose default names a declaration that Go does not export (pass the argument). The other way round, the tests of `a` and of other packages do not see what an external test file declares. Internal and external test files of one directory live side by side, and the same test name may occur in both (`go test` reports both). Adding such a test never changes the Go of the program: the external test package does not count when the compiler decides what `internal` exports. The annotation is allowed in the test sources only, not for the tests of the `main` package (Go cannot import it), and a test file of a Kotlin package whose own name ends in `_test` is an error (Go reads the suffix as an external test package): rename the package.

**Test fixtures: helpers for the tests of several packages (P-296, ADR-0052).** Put a helper that more than one package's tests use (a `const val`, a fake, a builder function) into `src/testFixtures/kotlin`, in the Kotlin package it belongs to (`src/testFixtures/kotlin/q/Fixtures.kt`, `package q`). It becomes an ordinary Go file of Go package `q` (`gen/q/Fixtures.go`, not `_test.go`), so the tests of `q` and of any other package import it as usual (`import q.FakeClock`), and it sees `internal` declarations of `q` and `kotlin.test`. `gokt test` (and the Gradle task `goktTest`) compile the directory with the sources and the tests; `gokt build` and `gokt run` do not, so the program, the generated `gen/` and an exported library have no fixture. A main source that uses a fixture is an error at the use (`'TEST_IMAGE' is declared in the test fixtures of q (src/testFixtures/kotlin), which only gokt test builds; main sources cannot use it: move the declaration to src/main/kotlin, or use it from a test`; in a build without the tests it is an `unresolved reference`, since the fixture is not part of that build), and a fixture cannot use a declaration of a test source (move that to `src/testFixtures/kotlin` too). The directory is fixed, no `gokt.yaml` key. **A `path:` dependency's fixtures (P-307):** `gokt test` of a project also compiles the `src/testFixtures/kotlin` of each `path:` entry of its `gokt.yaml` (as Gradle's `testFixtures(project(..))`), into that library's Go packages; the project's tests import them (`import genki.testkit.gitIn`), and a fixture sees the library's `internal`. Main sources of the project still cannot use them. A `module:` dependency has no fixtures (its fixtures are not part of what a build takes from it), and a library that is only required by another library is not asked. The IDE analyses it with the sources and the tests (the Gradle plugin adds it as a source root).

**Library tasks of the Gradle plugin (P-82).** `goktApiDump`, `goktApiCheck`, `goktExport` and `goktExportCheck` run `gokt api-dump`, `api-check`, `export` and `export --check` ([export.md](export.md)): `gokotlin { apiFile (default api.txt), apiStrict, exportDir (default build/gokt/module), exportNoLine }`; `goktApiCheck` is part of `check` when `api.txt` exists and prints the `-` / `+` lines when the surface differs; the task `goktApiTool` builds `gokt-api` next to `gokt-bind`.

**A child process without `TestMain` (P-241, GK-066).** There is no `TestMain`. A test that needs a second, real process starts the test binary itself, `command(executable(), "-test.run=^TestWorkerChild$")` with `WORKER_CHILD=1` added to `cmd.env`, and the child test returns at once unless `getenv("WORKER_CHILD") == "1"`, then does the child's work and ends with `exit(code)`. The example is in the docs site's testing guide.

**A fixture that imports the package under test** is a Go import cycle (the tests of `a` are compiled into `package a`): `Kotlin packages depend on each other (a -> testkit -> a)`. Until external test packages exist (P-453), keep the helpers that need `a` in the package that uses them, or write that test in a package that already imports `a`.

**Names in a test file.** Go takes every top-level function of a `_test.go` file whose name is `Test`, `Benchmark`, `Example` or `Fuzz` followed by anything but a lower case letter (`TestParse`, `Test_x`, `ExampleInput`, `FuzzCorpus`, `TestMain`) for a test, benchmark, example or fuzz target of a fixed signature, and `go vet` / `go test` reject the package otherwise. The Kotlin names that read like this are common (`@Test fun testParse()` is the usual JUnit style, `fun testData()` a helper), so such a **top-level function of a test file is unexported in Go**: `testParse`, `testData`, `exampleInput`, `benchmarkNumbers` (a clash with another name is numbered as always, `testParse_2`). Only the generated `func Test<Name>(t *testing.T)` are tests: for `@Test fun testParse()` that is `TestTestParse`. Classes (`TestFixture`), methods (`TestInAClass()` of a class) and properties are no test functions to Go and keep their names. A function of a file that is not a test file is not renamed.


`kotlin.test` is a gokotlin stdlib package, written in Kotlin (`stdlib/src/kotlin/test`):

```kotlin
import kotlin.test.*

class CalcTest {
    @BeforeTest fun setUp() { ... }
    @AfterTest fun tearDown() { ... }

    @Test fun addition() { assertEquals(3, add(1, 2)) }
    @Ignore @Test fun later() { ... }
}

@Test fun topLevel() { assertTrue(add(2, 2) == 4) }
```

| Kotlin | Go |
|---|---|
| a file that has a `@Test` function (or a file given as a test source) | `<name>_test.go`: the whole file, so its code is in the Go package of the code under test and sees its `internal` and unexported names |
| such a file with `@file:GoExternalTest` | `<name>_test.go` with `package a_test`, which imports `a` and sees what `a` exports (P-453) |
| `@Test fun x()` (top-level) | `func TestX(t *testing.T)` |
| `@Test fun x(t: T)` (`import go.testing.T`, P-284) | `func X(t *testing.T)`, called as `X(t)` by `func TestX(t *testing.T)`: the Go test's own `t` |
| `@Test fun x()` in `class FooTest` | `func TestFooTest_x(t *testing.T)`; a **fresh instance** per test (`subject := NewFooTest()`), so the state of one test is never seen by another; the class needs a constructor without parameters. An `object` is used as it is |
| `@BeforeTest` / `@AfterTest` | calls in the generated function: before the test, and after it in a `defer` (so they also run when the test fails). The functions of the class (own members, not inherited ones) or, for a top-level test, the top-level hooks of its file |
| `@Ignore` (function or class) | `t.Skip("ignored")` |
| an assertion that fails | `panic` of an `AssertionError` (an `Error`, not an `Exception`: `catch (e: Exception)` does not swallow it); `defer rt.TestRecover(t)` turns it into `t.Fatalf`, an uncaught exception into `t.Fatalf` with its Kotlin frames |

The name `Test<Name>` is made a Go identifier like any other (`` `counts up` `` is `Counts_up`); a clash is numbered (`TestX_2`) and reported as a warning. A `@Test` function takes no parameter or exactly one of type `go.testing.T`, and is not `suspend`: write `= runBlocking { ... }` (`runTest` is not provided, ADR-0029 has no virtual time). `go test -race` works on such tests.

**The Go test's `t` (P-284, [ADR-0031](adr/0031-kotlin-test-and-gokt-test.md) amendment).** A `@Test` function may declare one parameter `t: T` (`import go.testing.T`, the bound `*testing.T`); the generated `func TestX(t *testing.T)` passes its own `t` on, after `defer rt.TestRecover(t)` and the `@BeforeTest` hooks, so the calls of `go test` are there as Go has them: `t.tempDir()`, `t.cleanup { ... }` (a Kotlin lambda for the Go `func()`), `t.helper()`, `t.log(..)`, `t.logf(..)`, `t.skip(..)`, `t.setenv(k, v)`, `t.parallel()`, `t.run(name) { st -> ... }`. The parameter keeps its Kotlin name (`fun x(tt: T)` is `func X(tt *testing.T)`, called as `X(t)`); in a test class whose receiver would be `t` the receiver is the initials of the class (`TimerTest`: `func (tt *TimerTest) Ticks(t *testing.T)`). A helper that takes `t` and calls `t.helper()` first has its failing assertions reported at the caller's line, as in Go. Hooks get no `t` and the wrapper stays the same. Rejected with a diagnostic at the parameter: another type (also `T?`, and `go.testing.B` / `F`: benchmarks and fuzz tests are not supported), a second parameter, a default value, an extension receiver, context parameters. A failing assertion inside a plain `t.run { }` is a panic in the subtest's goroutine, which no `rt.TestRecover` sees: it ends the test binary; use `t.subtest` (below). `t.context()` is `Context?` (Q689): write `t.context()!!`.

**Subtests and table tests: `gokotlin.testing` (P-285, [ADR-0038](adr/0038-stdlib-ext-sources.md), spec 08 §6).** `import gokotlin.testing.*` (extension `stdlib/ext/testing/Testing.kt`, `inline`, no Go of its own) adds `t.subtest(name) { st -> ... }: Boolean`, which is `rt.Subtest(t, name, func(st *testing.T) { ... })`: `t.Run(name, func(st *testing.T) { defer rt.TestRecover(st); f(st) })`. An assertion or any exception in the block fails only that subtest (`--- FAIL: TestX/name`, with the `.kt` line, or the exception and its Kotlin frames) and the other subtests go on; the result is what `t.Run` returns. The block gets the subtest's own `T` (`st.parallel()`, `st.cleanup { }`, `st.tempDir()`, a nested `st.subtest(..)`). A table test is a plain `for` over a list of a class, one subtest per row (`go test -run TestTable/negative` selects one); there is no `cases(..)` DSL and no `test("name") { }` (Go finds tests by the name of a top-level `func TestX`, spec 08 §6 and §7.3).

```kotlin
import go.testing.T
import gokotlin.testing.*
import kotlin.test.*

class AddCase(val name: String, val a: Int, val b: Int, val want: Int)

@Test
fun table(t: T) {
    for (case in listOf(AddCase("small", 1, 2, 3), AddCase("negative", -5, 2, -3))) {
        t.subtest(case.name) { st ->
            st.parallel()
            assertEquals(case.want, add(case.a, case.b))
        }
    }
}
```

```go
func Table(t *testing.T) {
	for _, case_ := range []*AddCase{NewAddCase("small", 1, 2, 3), NewAddCase("negative", -5, 2, -3)} {
		rt.Subtest(t, case_.Name, func(st *testing.T) {
			st.Parallel()
			// assertEquals(...) as a panic of rt.NewAssertionError
		})
	}
}
```

Golden `test_subtest` (a failing and a panicking row next to a passing one), e2e `kotlin_tests` (table, nested subtests, `t.testServer`) and `kotlin_tests_failing` (the failing and the panicking subtest are reported by name and the next subtest still runs). Only the `*testing.T` that `Subtest` receives is a `go.testing.T`; `rt` does not import `testing`, so `rt.Subtest` is generic over it.

```kotlin
import go.testing.T
import kotlin.test.*

fun assertDirectory(t: T, path: String) {
    t.helper()                                   // a failure here is reported at the caller's line
    assertTrue(go.os.stat(path).isDir(), "$path is a directory")
}

@Test
fun usesTheGoTest(t: T) {
    val dir = t.tempDir()                        // removed by go test after the test
    assertDirectory(t, dir)
    t.cleanup { println("done") }
}
```

**Assertions** (all `inline`, so an assertion works in any function a test calls, and its failure is reported at the line of the assertion): `assertEquals(expected, actual[, message])` (also `assertEquals(Double, Double, absoluteTolerance[, message])`), `assertNotEquals`, `assertSame(expected, actual[, message])` and `assertNotSame(illegal, actual[, message])` (P-438, EV-016: `===`, so the identity of a class or interface instance; with a `String` or a number as the argument the call is the compile error that `===` of those types is, `identity comparison === of kotlin.String ... only references of classes and interfaces`, so compare the values with `==`), `assertTrue`, `assertFalse`, `assertNull`, `assertNotNull` (returns the value, smart-cast), `assertFails { }`, `assertFailsWith<T> { }` (returns the exception; a different one is the failure, with the exception as its cause), `assertContentEquals` (for `Iterable`, `Array`, and the primitive arrays, also with nullable operands: two nulls are equal, one is `Expected <null> Array, actual <[1]>.` / `Expected non-null Array <[1]>, actual <null>.`, `Iterable` for lists; two that differ fail with kotlin.test's texts, `Iterable elements differ at index 1. Expected element <2>, actual element <3>.`, `Array sizes differ. ...`, P-449), `assertContains(x, element[, message])` (P-466: `Iterable`, `Set`, `Sequence`, `Array` or `vararg`, the key of a `Map`, a `Char` or text in a `CharSequence`; no primitive arrays, ranges or `ignoreCase`), `assertIs<T>(value[, message]): T` (P-449; smart-casts `value`; the failure is `Expected value to be of type <T>, actual <value>.` with the simple name of `T`; kotlin.test names the class of the value, which gokotlin cannot), `fail(message)`. `assertNotNull`, `assertTrue` and `assertFalse` carry Kotlin's contracts (`returns() implies`, P-151, GK-013): after `assertNotNull(u)` the variable `u` is smart-cast to non-null, so `u.name` needs no `!!`. The text of a failure is `[message. ]expected:<..> but was:<..>`, except `assertContentEquals` (above), `assertSame` / `assertNotSame`, which use kotlin.test's `Expected <a>, actual <b> is not same.` / `Expected not same as <a>.` (with the same `message. ` prefix). There is no `KClass` form of `assertFailsWith`.

**Failure positions.** `go test` prints `check_test.kt:12: doubling. expected:<7> but was:<6>`: the position is the `//line` directive of the panic that the assertion is, which is the Kotlin line of the assertion.

Not provided: parameterized tests, the JUnit 5 lifecycle annotations, `runTest`, mocking, coverage, `go test -bench` (a `@Test` function with `b: B` or `f: F` is a diagnostic).

## Not supported

Each item is outside the current release, with its reason or the decision that keeps it out. The golden cases named in brackets (`tests/golden`) hold the diagnostic that the compiler gives: a construct that is not listed here and is rejected is a bug, reported with its `.kt:line:col`.

- Reflection beyond `::class.simpleName` and `is` checks (D19). `simpleName` of the run-time class of an open, abstract, sealed or interface-typed value, of an anonymous object, and `qualifiedName` are not supported (P-302).
- JVM APIs (`java.*`, `javax.*` and the JVM-only parts of the standard library).
- `kotlinx.*` libraries other than `kotlinx.coroutines`, which is the coroutine library of the dialect (S7, [ADR-0029](adr/0029-coroutines-on-goroutines.md)).
- Generic members that are not final members of a final class: a Go method and a Go interface method cannot have type parameters, and a bound must be an interface or an open class of the program or an interface of a Go package ([ADR-0003](adr/0003-generics.md), `tests/golden/generics_unsupported`).
- A type parameter as the key of a `Set` or `Map` (P-18, [ADR-0024](adr/0024-map-keys-data-classes.md), `tests/golden/generic_keyed_unsupported`): the key struct of a data class needs the concrete type.
- `@Throws` on a member of an interface, of an open class or of an abstract class (P-39, [ADR-0030](adr/0030-export-to-go.md) #5, `tests/golden/export_throws_unsupported`): the implementers could not follow the extra result.
- A class that gets a Go method of a supertype member with another Go signature, or two Go interfaces whose method of the same name differ (P-46, `tests/golden/go_iface_open_unsupported`).
- `select` clauses other than `onReceive`, `onReceiveOk`, `onSend` and `default` (S5-06), and a `select` with more than one `default` (`tests/golden/chan_unsupported`).
- `defer` with something other than a lambda literal, `defer` used as a value, and `ptr` of an expression that is not addressable (S5-05, `tests/golden/interop_unsupported`).
- Calls on a function reference that need the reflection of the function (`::f.name`), see D19 (`tests/golden/function_type_unsupported`).

Supported in the current release, and no longer listed as limits: coroutine builders, `Mutex`, channels and `select` (`tests/golden/launch_async`, `tests/golden/mutex`, `tests/golden/chan_basic`, `tests/golden/chan_select`, `tests/golden/coroutine_trace`); `Flow` (`tests/golden/flow`); exporting Kotlin code as Go packages with the export check, `@Throws`, `@GoOverloads`, `api.txt` and `gokt export` (`tests/golden/export_goname`, `tests/golden/export_types`, `tests/golden/export_suspend`); calling generic Go functions and types (`tests/golden/go_generics`, `tests/golden/go_generics_slices`, `tests/golden/go_generics_struct`).

Every known limit has a disposition in [open-questions.md](open-questions.md); post-POC work is listed in [tickets/README.md](../tickets/README.md).
