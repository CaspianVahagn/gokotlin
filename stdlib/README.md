# gokt stdlib

The only stdlib the frontend sees (ADR-0001). It is **Kotlin® source**, analysed together with the user sources on every
compilation as one FIR module; there is no klib and no compiled artifact.

## Layout

```
stdlib/src/kotlin/**      package kotlin.* declarations (builtins, kotlin.io, kotlin.collections, kotlin.reflect, ...)
stdlib/src/gokotlin/**    gokt-specific markers (gokotlin.internal.GoIntrinsic)
stdlib/ext/<name>/**      compiler-shipped extension sources (P-98, ADR-0038): package gokotlin.<name>, all `inline`, analysed with the project's Go binding stubs only when imported (`http`, `concurrent`; P-99 also allows `external` stub declarations and bodiless `SelectScope` case extensions)
```

Extensions are **not** part of the stdlib-mode analysis: `:compiler:frontend-bridge` copies `stdlib/ext` to the resources `gokotlin-ext/` (task `syncExtResources`, `ExtSources` loads them), each file names its Go packages in a `// gokt-ext-go: net/http time` header line, and the native `gokt`'s binder (`GoBinder.stubsFor`, launcher/src/main/kotlin/Binding.kt) adds the file and binds those packages when a source imports `gokotlin.<name>`. `./gradlew :stdlib:checkStdlibExt` analyses every extension with the stubs of its Go packages and enforces the all-inline rule.

Packaging: `:compiler:frontend-bridge` copies `stdlib/src` into its resources (`gokotlin-stdlib/` plus `index.txt`, task
`syncStdlibResources`) and `StdlibSources` loads them from the classpath, so a dev run and the distributed jar behave the same.
Edit the sources here, never the copies under `build/`.

Verification: `./gradlew :stdlib:checkStdlib` analyses the stdlib alone through the bridge (zero errors required);
it also runs as part of `./gradlew build`.

## Rule

Every declaration is **inline**, an **intrinsic** (`@GoIntrinsic`, or a bodyless primitive member the backend maps to a Go
operator), or **emitted Go** (ordinary Kotlin® body compiled like user code). Bodyless declarations are the only ones that
need a Go mapping; they are listed below. Keep the list in sync when adding one.

## Bodyless declarations (Q24 decision)

Bodyless members and functions are accepted via `@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", ...)`
at the top of the file, as the JVM builtins do, with `AnalysisFlags.dontWarnOnErrorSuppression` set by the bridge.
Chosen over dummy bodies (a fake body could be inlined or emitted by mistake and hides "this must be an intrinsic")
and over an annotation-only scheme (the compiler still demands a body). Risk: error suppression is documented as
unspecified; `:stdlib:checkStdlib` is the tripwire when a Kotlin® upgrade changes it (fallback: dummy bodies + `@GoIntrinsic`).

| Declaration | Go mapping |
|---|---|
| `kotlin.io.println(Any?)`, `println()` | `fmt.Println` (`@GoIntrinsic`) |
| `kotlin.io.print(Any?)` | `fmt.Print` (`@GoIntrinsic`) |
| `Byte/Short/Int/Long/Float/Double` `plus minus times div rem` (all numeric operand types, Kotlin® result promotion) | Go operators `+ - * / %` with explicit operand conversions; `Float/Double.rem` is `math.Mod` |
| `unaryPlus unaryMinus inc dec` | `x`, `-x`, `x + 1`, `x - 1` (statement `i++` / `i--` when the result is unused) |
| `Int/Long` `and or xor inv shl shr ushr` | `& \| ^ ^x << >>`; `ushr` is `int(uint(x) >> n)` / `int64(uint64(x) >> n)` |
| `UByte/UShort/UInt/ULong` (`kotlin/Unsigned.kt`) `plus minus times div rem inc dec and or xor inv shl shr compareTo`, the `toX()` conversions (also on the signed types and `Float` / `Double`), `UIntRange` / `ULongRange` shells, `UInt.MAX_VALUE` (`@GoIntrinsic`) | the same Go operators on `uint8` / `uint16` / `uint` / `uint64` (P-07); `Double.toUInt()` / `toULong()` is `rt.DoubleToULong`; `shr` is logical, there is no `ushr` |
| `Sequence<T>` and its operators (`kotlin/sequences/Sequences.kt`; `gokotlin.internal.seq`) | `iter.Seq[T]`; `map`, `filter`, `take`, ... are the generic functions of `rt/seq.go`, `distinct`, `mapNotNull`, `generateSequence`, `sorted` and the terminal operations are inline Kotlin®; `seq { yield -> ... }` is the identity on a func literal; `sequence { }` / `iterator { }` are `@Deprecated(ERROR)` (P-06, ADR-0023) |
| `Boolean` `not and or xor` | `!`, `&&`, `\|\|` (right operand must have no effect), `!=` |
| `Char` `plus(Int) minus(Char) minus(Int) inc dec code` | rune arithmetic (`c + 1`), `int(a - b)`, `int(c)` |
| `compareTo` on all primitives and `String` | Go comparison operators when used as `<`, `>`, `<=`, `>=` (also `Char`, mixed widths); otherwise unsupported until `cmp.Compare` |
| `Number.toByte/toShort/toInt/toLong/toFloat/toDouble`, `Int.toChar` | Go conversions `int8(x)`, `int16(x)`, `int(x)`, `int64(x)`, `float32(x)`, `float64(x)`, `rune(x)`; constants are folded with Kotlin® semantics |
| `String.plus(Any?)` | Go string concatenation, the operand converted by its Kotlin® type like a string template part (`strconv`, `rt.FormatDouble`, `string(c)`; S1-05) |
| `Array<T>` / `IntArray` / ... `size`, `get`, `set`; `arrayOf`, `intArrayOf`, ... | Go slice `[]T`: `len(a)`, `a[i]`, `a[i] = v`, slice literal `[]T{...}` (S1-06) |
| `IntArray(n)` and the other primitive array constructors, `Array<T>.iterator()`, `.indices`, `.withIndex()` | `make([]int, n)` (`@GoIntrinsic` on the constructor); the others have no Go form: only the `for` loop lowering consumes them (S2-03) |
| `List`, `MutableList`, `Set`, `MutableSet`, `Map`, `MutableMap` members, `listOf` ... `mutableMapOf`, `getValue` (`kotlin/collections/*.kt`) | `@GoIntrinsic` templates, see [docs/dialect.md#collections-s2-03](../docs/dialect.md) and ADR-0004; `buildList`, `buildMap`, `MutableList.remove`, `MutableMap.getOrPut` are inline Kotlin® over those |
| `String.encodeToByteArray()`, `ByteArray.decodeToString()`, `ByteArray.asList()`, `List<Byte>.toByteArray()` (S5-07, `kotlin/Array.kt`) | `rt.EncodeToByteArray`, `rt.DecodeToString` (UTF-8 copies), `x` (the same `[]int8`), `slices.Clone(x)`; the bridge between a `String` and the `List<Byte>` that stands for a Go `[]byte` |
| `String.uppercase()`, `String.lowercase()` | `strings.ToUpper`, `strings.ToLower` (S2-06 proves the mechanism with them) |
| `String.length`, `String.get`, `String.isEmpty()`, `String` `trim` ... `padEnd`, `runeCount`, `toInt` ... `toDouble`, `StringBuilder` (`kotlin/text/*.kt`) | `len`, `int8(s[i])`, `strings.*` / `unicode.*` / `utf8.*` calls, `rt/strutil` for the checked conversions; `StringBuilder` is a `*strings.Builder` (S2-07, [docs/dialect.md#string-api-s2-07](../docs/dialect.md)) |
| `Pair`, `Triple`, `A.to(B)`, `Map.Entry` | `*rt.Pair[A, B]`, `*rt.Triple[A, B, C]` (`rt/tuples.go`, constructor, properties and `componentN` are `@GoIntrinsic`; ADR-0007); `Map.Entry` is the struct value `rt.Entry[K, V]`; an element `a to b` of `mapOf(...)` / `mutableMapOf(...)` is still read as the entry `a: b` (S2-03) |
| `Iterable.iterator()`, `Map.iterator()`, `CharSequence.iterator()`, `withIndex()`, `indices`, `Map.keys`, `Map.values` | no Go form: `ForLoopsLowering` turns the `for` loop into a Go `range` / counting loop; any other use is reported as unsupported |
| `Byte/Short/Int/Long.rangeTo`, `rangeUntil` of every integer type (a range of two types is rewritten to one, `MixedRangeLowering`, P-714), `Char.rangeTo`, `rangeUntil`, `kotlin.ranges.until/downTo/step/reversed`, `IntRange/LongRange/CharRange/*Progression` (type shells, `contains`, `iterator`), `IntIterator/LongIterator/CharIterator.hasNext/next` | no Go counterpart: the lowerings (`RangeContainsLowering`, `ForLoopsLowering`) turn `x in a..b` into comparisons and `for` over a range into a counting loop; any other use is reported as unsupported |
| `Any.equals/hashCode/toString`, `Enum.name/ordinal/compareTo` | provided by the backend (`==`, runtime helpers); mapping finalised with S0-05 / S3 |

The mappings are intent; the backend tickets (S0-05, S2-06) own the exact emission.

## `@GoIntrinsic`

`@GoIntrinsic(target, into = "", statement = false, refTarget = "", unorderedTarget = "", unitTarget = "", equalsTarget = "")` (package `gokotlin.internal`, stdlib-internal) maps a function, a property getter (`@get:`) or a constructor onto Go. A call of a body-less function that has no mapping is an error at the call (`call of f: a function without a body needs a @GoIntrinsic mapping`).

`target` is a Go expression, parsed when the call is generated:

| Written | Meaning |
|---|---|
| `strings.ToUpper` | a bare (qualified) function name is a call with all arguments, the receiver first: `strings.ToUpper(s)` |
| `$0`, `$1`, ... | argument *n* in call order; the dispatch or extension receiver is `$0`. A `vararg` parameter gives all its elements, comma separated (`$R{$0}` is `[]int{1, 2}`); `$*` is every argument |
| `$0: {}` | every element of the vararg as a key with the empty value: `$R{$0: {}}` is `map[int]struct{}{1: {}, 2: {}}` (sets) |
| `$R` | the Go type of the result (`[]int`, `map[string]int`) |
| `$T0`, `$T1` | the Go type of the call's first / second type argument |
| `` `math/rand`.Intn($0) `` | a package whose path has a `/` is written in backticks; a plain `strings.` / `slices.` names the package by its path |
| `len($0)`, `$0[$1:]`, `$1 + $0`, `make($R, $0)`, `&[]$T0{$0}` | operators, indexing, slicing, conversions, composite literals and types: any Go expression over the placeholders |

- **Imports** are registered when the template is expanded: one import per package and file (an alias only when the name collides), none for a file that does not use the function. Locals named like such a package (`slices`, `strings`, `maps`, ...) are renamed (`strings_`, Q58; the list is `GoNameRules.IMPORT_QUALIFIERS`, extend it with every package a template names).
- `into = "$0"` turns the call into the statement `$0 = <target>` (`@GoIntrinsic("append($0, $1)", into = "$0")` is `xs = append(xs, v)`); `into = "$0[$1]"` assigns an element. `statement = true` marks a target that is a Go call statement (`delete($0, $1)`). Both are only valid as a statement: the Kotlin® result (`Boolean`, the old value) cannot be used (Q63).
- `refTarget` is a second template for a call whose result is a nullable class reference or interface (S3-09): that Go type has `nil` itself, while `Int?` / `String?` / an enum `?` is a pointer to a box and uses `target`. `Map.get` is `` `rt`.Lookup($0, $1) `` for the box and `$0[$1]` for a class value.
- **Every argument is evaluated exactly once, in the Kotlin® order.** An argument that the template writes twice and that is not a plain read, is moved into a `_t<n>` first; one the template does not write is evaluated for its effect (or dropped if pure); an argument the template reorders moves the others too (`IntrinsicLowering`).
- A `MutableList` argument or receiver is the *slice* in a template (`$0` is `xs` or `*l`, ADR-0004), unless the parameter is a type parameter (`mutableListOf(a, b)` stores the lists themselves). A `String`/`Int` result must be what the Kotlin® type maps to (`len` is `Int`; for `Long` write `int64(len($0))`); a parameter of type `Any?` receives what Kotlin® prints (`Char`, `Double` as strings).
- A function returning a `MutableList` that creates one writes it `&[]$T0{...}`: that form is what the list analysis treats as a fresh list. A call written after `&` (`&append([]$T0{}, $0...)`, the copy of `toMutableList()`, P-197) is the box `rt.Ptr(append(...))`, as Go takes no address of a call; it is a fresh list too, and a list that stays a bare slice (or a Go slice field it is stored into) gets the call itself. `&$0` keeps Go's `&`.
- The copy of a list (`toList()`, `toMutableList()`, `ArrayList(xs)`, P-197) is `append([]$T0{}, $0...)`, not `slices.Clone($0)`: `slices.Clone` keeps a nil slice nil, and a nil Go slice under a non-null `List` type is an empty list whose copy must be a non-nil, empty list (ADR-0019). A list argument or receiver whose element type is narrower than the `$T0` of the call (`squares.toList<Shape>()`) is widened first (`rt.WidenList`).
- Go has no generic methods, so templates call package functions (`slices.Contains($0, $1)`), not methods of the receiver.
- `unorderedTarget` is the template for a call whose first type argument is a type parameter or a class of the program (S3-23): no Go `cmp.Ordered` type. `sorted()` is `slices.Sorted(slices.Values($0))` for `Int` / `String` and `rt.Sorted($0)` (the order of `rt.Compare`) for a `T : Comparable<T>` or a class that implements `Comparable`.
- `unitTarget` is the template for a call whose first type argument is `Unit` (P-27): a function type with a `Unit` result has no Go result, so a generic Go function `F[T any](f func() T)` cannot take its block. `runBlocking { println() }` is `rt.RunBlockingUnit(...)`, `runBlocking { 42 }` is `rt.RunBlocking(...)`.
- `equalsTarget` is the template for a call on a list or array (`$0`) whose element type does not compare with Go's `==` as the Kotlin® `equals` does (P-176): anything but a non-null `Int` / `Long` / `Short` / `Byte` / `Char` / `Boolean` / `String` / unsigned type, an enum, a final class without `equals` or a Go struct class (a pointer). `contains` is `slices.Contains($0, $1)` for `List<Int>` and `` `rt`.ListContains($0, $1) `` (the equality of `==`) for a data class, an interface, `Any`, a type parameter, a nullable element or `Double`.
- **Type parameters of inline functions:** declare them plain (no `reified`). The IR inliner would replace a non-reified type parameter by `Any?` (Q60); `InlinePhase` marks the type parameters of every `inline` function reified in the IR before inlining, so the locals of the body keep the Go type of the caller's type argument, a type parameter of a generic user function included (S3-23). One exception: a function that calls `zeroValue<T>()` (P-289, ADR-0050) declares its `T` `reified`, since the frontend requires a reified type argument there.

## Constants (S0-09)

`@IntrinsicConstEvaluation` must not appear anywhere in `stdlib/` (the compiler would fold calls with 32-bit `Int` semantics, D1): `:stdlib:checkStdlib` fails on it. Primitive companions (`Int.MAX_VALUE`, `Long.MIN_VALUE`, `SIZE_BITS`, ...) are plain `const val`s; an `Int` bound above 2^31-1 is written as a `Long` literal with `.toInt()`, which the bridge's 64-bit evaluator keeps lossless (`IntConstRewriter`).

## Inline functions (S2-01 / S2-02)

`kotlin/Standard.kt`: `repeat`, `let`, `run` (both), `with`, `apply`, `also`, `takeIf`, `takeUnless` are ordinary Kotlin® `inline` functions
(no `contract {}`, no frontend support for contracts needed). They have no Go mapping: the backend inlines every call, so nothing is
listed in the table above and no Go function exists for them.

## Builtins that must exist

The eager set from `docs/research/s0-01-builtins.md` (primitives, 9 array classes, collection/reflect/function interfaces,
`Enum`, `Annotation`, `Deprecated`, `Comparable`, `Throwable`) is declared here as empty or minimal shapes; `fir2ir` throws
`Class ... is not found` if one is missing. `Enum` keeps default constructor arguments (`name = "", ordinal = 0`).
Shapes follow `libraries/stdlib/wasm/builtins/kotlin` (Apache-2.0); no bodies are copied.
