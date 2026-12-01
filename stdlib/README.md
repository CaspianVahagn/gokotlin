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
| `Int/Long/Byte/Short/Float/Double` `plus minus times div rem unaryMinus inc dec` | Go operators `+ - * / % -x ++ --` |
| `Int/Long` `and or xor shl shr` | `& \| ^ << >>` |
| `Boolean` `not and or xor` | `!`, `&`, `\|`, `!=` (non-short-circuit: both operands evaluated) |
| `compareTo` on all primitives and `String` | Go comparison operators when used as `<`, `>`, `<=`, `>=`; otherwise `cmp.Compare` |
| `Number.toInt/toLong/toDouble` and overrides | Go conversions `int(x)`, `int64(x)`, `float64(x)` |
| `String.plus(Any?)` | Go string concatenation (non-string operand formatted with `fmt.Sprint`) |
| `Any.equals/hashCode/toString`, `Enum.name/ordinal/compareTo` | provided by the backend (`==`, runtime helpers); mapping finalised with S0-05 / S3 |

The mappings are intent; the backend tickets (S0-05, S2-06) own the exact emission.

## Builtins that must exist

The eager set from `docs/research/s0-01-builtins.md` (primitives, 9 array classes, collection/reflect/function interfaces,
`Enum`, `Annotation`, `Deprecated`, `Comparable`, `Throwable`) is declared here as empty or minimal shapes; `fir2ir` throws
`Class ... is not found` if one is missing. `Enum` keeps default constructor arguments (`name = "", ordinal = 0`).
Shapes follow `libraries/stdlib/wasm/builtins/kotlin` (Apache-2.0); no bodies are copied.
