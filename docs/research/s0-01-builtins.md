# S0-01: minimal `kotlin.*` declaration set (2026-12-01)

Result of iterating the spike (`spikes/s0-01`) until the frontend and `Fir2IrConverter` stop failing on `fun main() { println("hi") }`, compiled with `-Xstdlib-compilation -Xallow-kotlin-package` and **no libraries**. Kotlin 2.4.21.

The research doc's list (`Fir2IrBuiltinSymbolsContainer`) is a subset: the container that matters at startup is `IrBuiltInsOverFir` -> `IrBuiltInsOverSymbolFinder` (`compiler/ir/ir.tree`), which resolves its `classSymbol()` fields eagerly in the constructor (`Class kotlin/collections/Collection is not found`). Everything in "Eager" must exist or `convertToIrAndActualize` throws.

## Eager (greedy-minimised; `spikes/s0-01/stdlib-min/`, 16 files, passes hello)

| Package | Declarations | Notes |
|---|---|---|
| `kotlin` | `Any`, `Nothing`, `Unit`, `Boolean`, `Char`, `Byte`, `Short`, `Int`, `Long`, `Float`, `Double`, `Number`, `CharSequence`, `String`, `Throwable`, `Comparable<in T>`, `Enum<E>`, `Annotation`, `Function<out R>`, `Deprecated`, `DeprecationLevel` | primitives must be `Comparable<Self>`; `Number` needs one abstract member to be extended |
| `kotlin` | `Array<T>`, `BooleanArray`, `CharArray`, `ByteArray`, `ShortArray`, `IntArray`, `LongArray`, `FloatArray`, `DoubleArray` | **all 8** primitive arrays, incl. Boolean/Char; unsigned types and unsigned arrays are optional (`classSymbolOrNull`) |
| `kotlin.collections` | `Iterator`, `MutableIterator`, `ListIterator`, `MutableListIterator`, `Iterable`, `MutableIterable`, `Collection`, `MutableCollection`, `List`, `MutableList`, `Set`, `MutableSet`, `Map`, `Map.Entry`, `MutableMap`, `MutableMap.MutableEntry` | plus `BooleanIterator`, `CharIterator`, `ByteIterator`, `ShortIterator`, `IntIterator`, `LongIterator`, `FloatIterator`, `DoubleIterator` (all 8, abstract classes in the stub) |
| `kotlin.reflect` | `KCallable`, `KClass`, `KType`, `KFunction`, `KProperty`, `KMutableProperty`, `KProperty0/1/2`, `KMutableProperty0/1/2` | empty interfaces suffice |
| `kotlin.annotation` | `AnnotationTarget` (needs `FILE`, `CLASS`, `ANNOTATION_CLASS`), `Target` | only because the stub uses `@file:Suppress`, see below |
| `kotlin` | `Suppress` | needed by the bodyless-declaration mechanism, see below |
| `kotlin.io` | `println(Any?)` | what hello calls; any function would do |

The `Enum` declaration needs a constructor with **default values** (`Enum<E>(name: String = "", ordinal: Int = 0)`); without it every `enum class` fails with `NO_VALUE_FOR_PARAMETER name/ordinal`. Reason: `FirTypeResolveTransformer.transformConstructor` only stubs the defaults for `Enum` in a `moduleData.isCommon` module, which a single-session Wasm-style module is not (real stdlib relies on the `expect` Enum for this).

## Lazy (resolved on first use; stubbed in `spikes/s0-01/stdlib/`, not needed for hello)

From `IrBuiltInsOverSymbolFinder` `by` delegates and `Fir2IrBuiltinSymbolsContainer`:

- `Boolean.not`, `Int.plus`, `Int.times`, `Int.xor`, `Int.and` (with `Int` parameter)
- top-level `arrayOf`, `arrayOfNulls`
- `Function0..N`, `KFunctionN`, `SuspendFunctionN`, `KSuspendFunctionN` (`functionN(arity)` lazily, per arity used)
- `@ExtensionFunctionType`, `@kotlin.internal.NoInfer` (null-safe: `generateAnnotation` returns null when absent)
- `Any.equals`/`Any.hashCode`: not needed for hello (the greedy run removed them), but keep all three `Any` members in the real stdlib because user classes override them
- unsigned `UByte/UShort/UInt/ULong` and their arrays

The synthetic builtins (`EQEQ`, `less`, `ieee754equals`, `checkNotNull`, `noWhenBranchMatchedException`, ...) are created by `Fir2IrSyntheticIrBuiltinsSymbolsContainer` in package `kotlin.internal.ir` and need **no** source declaration.

## Mechanisms the stub depends on

| Need | Mechanism | Risk |
|---|---|---|
| Bodyless member / top-level function in the stub (primitive operators, `println`) | `@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")`, as the real `libraries/stdlib/jvm/builtins` do; `AnalysisFlags.dontWarnOnErrorSuppression = true` silences the `ERROR_SUPPRESSION` warning | the compiler states error suppression is "UNSPECIFIED and WILL NOT BE PRESERVED"; alternative is explicit bodies or `@GoIntrinsic` + dummy body (S0-03 decides) |
| `external fun` in stdlib | not usable: both Wasm-JS (`WRONG_JS_INTEROP_TYPE`) and Wasm-WASI (`WASI_EXTERNAL_FUNCTION_WITHOUT_IMPORT`) platform checkers reject it | skip `runPlatformCheckers`, see ADR |
| `@file:Suppress` itself | `Suppress` needs `@Target(FILE, ...)`, hence `kotlin.annotation.Target` + `AnnotationTarget` | none |

## Not needed for hello (checked)

No `kotlin.collections` function bodies, no `Pair`, no ranges/progressions, no `kotlin.coroutines.*`, no `Result`, no `kotlin.text`, no `kotlin.js`/`kotlin.wasm` internal packages, no `@JsName`/`@WasmImport`, no `kotlin.internal.*` at all.
