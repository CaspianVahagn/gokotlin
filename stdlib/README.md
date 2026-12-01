# gokotlin stdlib

The only stdlib the frontend sees (ADR-0001). It is **Kotlin source**, analysed together with the user sources on every
compilation as one FIR module; there is no klib and no compiled artifact.

## Layout

```
stdlib/src/kotlin/**      package kotlin.* declarations (builtins, kotlin.io, kotlin.collections, kotlin.reflect, ...)
stdlib/src/gokotlin/**    gokotlin-specific markers (gokotlin.internal.GoBuiltin)
```

Packaging: `:compiler:frontend-bridge` copies `stdlib/src` into its resources (`gokotlin-stdlib/` plus `index.txt`, task
`syncStdlibResources`) and `StdlibSources` loads them from the classpath, so a dev run and the distributed jar behave the same.
Edit the sources here, never the copies under `build/`.

Verification: `./gradlew :stdlib:checkStdlib` analyses the stdlib alone through the bridge (zero errors required);
it also runs as part of `./gradlew build`.

## Rule

Every declaration is **inline**, an **intrinsic** (`@GoBuiltin`, or a bodyless primitive member the backend maps to a Go
operator), or **emitted Go** (ordinary Kotlin body compiled like user code). Bodyless declarations are the only ones that
need a Go mapping; they are listed below. Keep the list in sync when adding one.

## Bodyless declarations (Q24 decision)

Bodyless members and functions are accepted via `@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", ...)`
at the top of the file, as the JVM builtins do, with `AnalysisFlags.dontWarnOnErrorSuppression` set by the bridge.
Chosen over dummy bodies (a fake body could be inlined or emitted by mistake and hides "this must be an intrinsic")
and over an annotation-only scheme (the compiler still demands a body). Risk: error suppression is documented as
unspecified; `:stdlib:checkStdlib` is the tripwire when a Kotlin upgrade changes it (fallback: dummy bodies + `@GoBuiltin`).

| Declaration | Go mapping |
|---|---|
| `kotlin.io.println(Any?)`, `println()` | `fmt.Println` (`@GoBuiltin`) |
| `kotlin.io.print(Any?)` | `fmt.Print` (`@GoBuiltin`) |
| `Byte/Short/Int/Long/Float/Double` `plus minus times div rem` (all numeric operand types, Kotlin result promotion) | Go operators `+ - * / %` with explicit operand conversions; `Float/Double.rem` is `math.Mod` |
| `unaryPlus unaryMinus inc dec` | `x`, `-x`, `x + 1`, `x - 1` (statement `i++` / `i--` when the result is unused) |
| `Int/Long` `and or xor inv shl shr ushr` | `& \| ^ ^x << >>`; `ushr` is `int(uint(x) >> n)` / `int64(uint64(x) >> n)` |
| `Boolean` `not and or xor` | `!`, `&&`, `\|\|` (right operand must have no effect), `!=` |
| `Char` `plus(Int) minus(Char) minus(Int) inc dec code` | rune arithmetic (`c + 1`), `int(a - b)`, `int(c)` |
| `compareTo` on all primitives and `String` | Go comparison operators when used as `<`, `>`, `<=`, `>=` (also `Char`, mixed widths); otherwise unsupported until `cmp.Compare` |
| `Number.toByte/toShort/toInt/toLong/toFloat/toDouble`, `Int.toChar` | Go conversions `int8(x)`, `int16(x)`, `int(x)`, `int64(x)`, `float32(x)`, `float64(x)`, `rune(x)`; constants are folded with Kotlin semantics |
| `String.plus(Any?)` | Go string concatenation, the operand converted by its Kotlin type like a string template part (`strconv`, `rt.FormatDouble`, `string(c)`; S1-05) |
| `Array<T>` / `IntArray` / ... `size`, `get`, `set`; `arrayOf`, `intArrayOf`, ... | Go slice `[]T`: `len(a)`, `a[i]`, `a[i] = v`, slice literal `[]T{...}` (S1-06, only what `vararg` needs; the rest is S2-03) |
| `Int/Long/Char.rangeTo`, `rangeUntil`, `kotlin.ranges.until/downTo/step/reversed`, `IntRange/LongRange/CharRange/*Progression` (type shells, `contains`, `iterator`), `IntIterator/LongIterator/CharIterator.hasNext/next` | no Go counterpart: the lowerings (`RangeContainsLowering`, `ForLoopsLowering`) turn `x in a..b` into comparisons and `for` over a range into a counting loop; any other use is reported as unsupported |
| `Any.equals/hashCode/toString`, `Enum.name/ordinal/compareTo` | provided by the backend (`==`, runtime helpers); mapping finalised with S0-05 / S3 |

The mappings are intent; the backend tickets (S0-05, S2-06) own the exact emission.

## Inline functions (S2-01 / S2-02)

`kotlin/Standard.kt`: `repeat`, `let`, `run` (both), `with`, `apply`, `also`, `takeIf`, `takeUnless` are ordinary Kotlin `inline` functions
(no `contract {}`, no frontend support for contracts needed). They have no Go mapping: the backend inlines every call, so nothing is
listed in the table above and no Go function exists for them.

## Builtins that must exist

The eager set from `docs/research/s0-01-builtins.md` (primitives, 9 array classes, collection/reflect/function interfaces,
`Enum`, `Annotation`, `Deprecated`, `Comparable`, `Throwable`) is declared here as empty or minimal shapes; `fir2ir` throws
`Class ... is not found` if one is missing. `Enum` keeps default constructor arguments (`name = "", ordinal = 0`).
Shapes follow `libraries/stdlib/wasm/builtins/kotlin` (Apache-2.0); no bodies are copied.
