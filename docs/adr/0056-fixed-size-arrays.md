# 0056 · Fixed-size arrays: a private `val` lookup table of constant size is a Go array (`[256]bool`)

## Status

Accepted (owner, 2026-12-18). Open points decided: Q-a automatic, Q-b limit 4096 elements, Q-c `internal` included (with a check that the test module sees the same Go type), Q-d not breaking (CHANGELOG "Changed").

## Date

2026-12-17

## Context

Every Kotlin array is a Go slice: `BooleanArray(256)` is `make([]bool, 256)`, `IntArray(n)` is `make([]int, n)`, `arrayOfNulls<ByteArray>(256)` is
`make([][]int8, 256)` (D-rules for arrays in `docs/dialect.md`, ADR-0053 for the `ByteArray` view). Go programs keep byte-indexed lookup tables as arrays
(`var spaceTable = [256]bool{...}`). Each read of a slice table loads the slice header and checks the index against a length Go does not know. Each read of
an array table indexed by `int(c)&255` needs neither: Go knows the length is 256 and proves the masked index is in range.

Measurements on goktmark, the goldmark port:

- P-368 (`docs/research/2026-12-goktmark-cpu-profile.md`, cause 7): `parseBlock` line `if (i == 0 || triggerable[c.u])` 320 ms flat against upstream's
  150 ms. A scratch copy with `triggerable` as `[256]bool` alone gave best-of-12 -2 to -5 % (`_data.md`) and -2.5 % (README).
- P-381 phase 1 (`docs/research/2026-12-goktmark-bounds-checks.md`): 96 of the 134 extra `check_bce` sites (525 against 391) are reads of 256-entry slice
  tables. 26 of them are direct reads, 70 come through inlined helpers (`util.IsSpace`, `IsPunct`, `EscapeHTMLByte`, `utf8lenByte`, ...) in the per-byte paths
  `parseBlock`, `writeShort` and `ScanEmail`.

The tables in goktmark (all are `val`, constant size 256, filled once, indexed with `x.u` = `toInt() and 0xff`):

| declaration | kind | Go today |
|---|---|---|
| `private val spaceTable / punctTable / urlEscapeTable: BooleanArray = BooleanArray(256).also { ... }` | top level, `util` | `var spaceTable = func() []bool { ... }()` |
| `private val utf8LenTable: IntArray = IntArray(256).also { ... }` | top level | `[]int` |
| `private val htmlEscapeTable: Array<ByteArray?> = arrayOfNulls<ByteArray>(256).also { ... }` | top level | `[][]int8` |
| `private val urlTable: IntArray`, `emailTable: BooleanArray`, `invalidHTMLAttributeNameByte: BooleanArray` | top level, `parser` | slices |
| `internal val charFlags: IntArray = IntArray(256).also { ... }` | top level, read from two files of `parser` | `[]int` |
| `private val triggerable = BooleanArray(256)`, `rejectable` | class property of `parser` | struct field `[]bool`, `make` in the constructor |
| `inlineParsers` (`Array<MutableList<InlineParser>?>(256)`) | class property | `[]*[]InlineParser` |

Constraints: arrays have identity in Kotlin (`===`, aliasing through `val a = table`) and a Go array is a value (assignment copies it). Go rejects a
constant index outside an array's length at compile time where Kotlin throws at run time. Kotlin compiler internals stay in `frontend-bridge` (ADR-0001),
no reflection in generated Go, the IDE model is plain Kotlin (no syntax gokotlin's IDE support does not know).

## Decision

### 1. Which declarations become Go arrays (proposed: automatic, no annotation)

A declaration is a **fixed-size array** when all of these hold:

1. it is a `val` property: top level, in an `object` / `companion object`, or a member property of a class (not of a value class (ADR-0055 copies those),
   an interface, an `expect` declaration, `open` or `override`), with a backing field and no custom getter;
2. its visibility is `private` or `internal` (a public declaration is library API, see 4);
3. its initializer is `XArray(N)`, `arrayOfNulls<T>(N)` or `Array(N) { ... }`, optionally followed by `.also { ... }` / `.apply { ... }`, where `X` is one of
   `Boolean`, `Byte`, `Short`, `Int`, `Long`, `Char`, `Float`, `Double` (also the unsigned arrays), and `N` is a compile-time constant (`256`, a `const val`);
4. `N` is at most a limit (proposed 4096 elements), so that a class with such a property does not grow by more than tens of KiB per instance by accident.

Nothing else about the uses is required (see 2). The decision is a pure function of the declaration, so every file of the module that reads the property
can tell its Go type without a whole-module analysis.

### 2. How it is used

| Kotlin | Go | note |
|---|---|---|
| `t[i]`, `t[i] = v`, `t[i] += v` | `t[i]` | the reason for the ADR; with `i = c.u` (`int(c)&255`) and `N = 256` no bounds check |
| `t.size`, `t.indices`, `t.lastIndex` | `len(t)` (a Go constant) | |
| `for (e in t)` | `for _, e := range t[:]` (or `&t`) | `range t` would copy the array first |
| every other use: an argument, a receiver of a non-inlined extension (`t.copyOf()`, `t.fill(x)`, `t.contentEquals(u)`), `val a = t`, `t === u`, `"$t"` | `t[:]` | a slice over the array: shares its memory, so aliasing and mutation stay Kotlin's; the same Go as today from that point on |
| the initializer `XArray(N)` | the Go zero value | no `make` |
| `.also { it[c] = true }` / `.apply { this[c] = true }` | the body runs on the declared array: `func() (t [256]bool) { it := t[:]; ...; return }()` for a top-level value, a block on `p.t` in a constructor | `it` is a slice over the new array; if `it` escapes the lambda the declaration does not qualify (the returned array would be a copy) |
| `Array(N) { init(it) }` | a loop that fills the zero value | |

A constant index outside `0 until N` (`t[300]` on a 256-entry table) is reported as a gokotlin error (`.kt:line:col`): Go would not compile it, and Kotlin
would throw at run time. A non-constant index out of range panics as for a slice today and becomes the same `IndexOutOfBoundsException`.

`t[:]` needs an addressable `t`: a package variable, or a field reached through the receiver pointer (`p.t[:]`, classes are `*T`). Both hold for every
declaration of section 1, which is why value classes are excluded.

### 3. What it does not do

- Local arrays (`val chars = IntArray(256)` inside a function, `util.go:737`): Go keeps a non-escaping `make` with a constant size on the stack already; no
  measurement shows a cost. Out until one does.
- `Array<T>` of a type parameter `T`, generic sizes, multi-dimensional arrays as `[N][M]T`.
- No change to `ByteArray` as the `[]byte` view (ADR-0053): a fixed-size `ByteArray` is `[N]int8`, and its `t[:]` is the `[]int8` the rest of the code sees.

### 4. Library API and Go consumers

A public declaration stays a slice: a Kotlin consumer of a library sees `BooleanArray` through metadata and has no initializer to inspect, and a Go consumer
of `gokt export` keeps a `[]bool`. An `internal` declaration is only read inside its module (and its test module, see open point Q-c).

### 5. goktmark

All tables of the list above qualify as written (`charFlags` through `internal`), except `inlineParsers`, whose elements are `MutableList?`
(`Array<MutableList<InlineParser>?>(256)`): it qualifies too (`[256]*[]InlineParser` in the parser struct, 2 KiB per parser instance). Expected after
P-380: the 96 table sites of the P-381 note gone in `check_bce`, `parseBlock` from 7 sites to 3, bench A B B A on an idle machine.

## Consequences

- Faster table reads, no allocation for the tables, smaller per-instance initialisation (a zero value instead of `make`).
- Generated Go differs by the declaration's type only; every use outside `[i]`, `.size` and loops is the same slice Go as before (`t[:]`), so the
  existing helpers, `rt` and bindings need no new forms.
- A new compile error: a constant index outside a fixed-size array.
- A class with a qualifying property is larger by `N` elements per instance (bounded by the limit of 1.4).
- `docs/dialect.md` (Arrays) and the docs site (`guide/` arrays page, `reference/agents.mdx`) describe the rule and the error.
- Implemented by P-380 (`compiler/backend/.../codegen/FixedArrays.kt`, decided once per module on the lowered IR, so the tests of a module see the same Go type:
  golden `fixed_size_array_test_module`). Details the sections above leave open:
  - the decision reads the lowered initialiser: the factory call itself (the zero value), or the top-level initialiser function / constructor statements whose
    temporary is made by the factory and only indexed, measured, iterated and returned (stored) at the end; anything else, including an `.also` lambda that
    stores, passes or captures its array, keeps the slice (section 2's "if `it` escapes"). The temporary is a local `[N]T` copied once into the declaration;
    the golden's `.escape` checks that it stays on the stack;
  - a compiler temporary that holds a read of the table and is only indexed (`t[i] += v`, a receiver read before a value with a loop) is `_t1 := &t`, so
    `_t1[i]` keeps the array's bounds; any other temporary is the slice `t[:]`;
  - a companion object that initialises on first use (its properties are read through accessor functions) and a property with accessor methods (an
    `internal` property of an open class) keep the slice: an accessor would return a copy of the array;
  - `t.size` is the Go constant `len(t)`: an expression of constants and `t.size` that overflows Go's `int` or divides by zero is a Go compile error (Kotlin
    would compute or throw at run time). The constant-index check evaluates literals, `const val`s, `'c'.code`, `t.size` and `Int` arithmetic of those;
  - a lazy `object` whose only stores were dropped zero values still sets its instance variable (the constructor's struct-literal shortcut is not taken).

## Alternatives rejected

- **An annotation (`@GoArray`, `@FixedSize(256)`)**: explicit, but users would have to know Go's bounds-check rules to profit, and the automatic rule has no
  semantic difference to opt into (every non-index use is a slice over the same memory). Kept as the fallback if the owner prefers explicit opt-in.
- **Whole-module use analysis (only arrays whose every use is `[i]` / `.size`)**: not needed given `t[:]`, and it would make the Go type of a declaration
  depend on code in other files.
- **Port-only workarounds** (P-368 suggestion 3: mask the index, read the slice into a local per loop): the mask is already there and does not help a slice;
  a local helps only inside one loop and not through the inlined helpers.
- **Public declarations as arrays**: changes library API and Go export types for a speed gain that only hot tables need; tables are private in practice.

## Open points (owner, decided 2026-12-18)

- **Q-a** Automatic (section 1) or an annotation? **Decided: automatic.**
- **Q-b** The size limit: 4096 elements, another number, or none? **Decided: 4096.**
- **Q-c** `internal`: include (needed for goktmark's `charFlags`) and check that the test module of the same module sees the same Go type, or `private` only? **Decided: include `internal`, with the test-module check.**
- **Q-d** Breaking? Only the Go type of private / internal declarations changes, so no API change; the CHANGELOG entry would be under "Changed" for the
  generated Go, not breaking. **Decided: not breaking.**

## Appendix: evidence

- `docs/research/2026-12-goktmark-cpu-profile.md` (cause 7, scratch experiment), `docs/research/2026-12-goktmark-bounds-checks.md` (counts, reproduce
  commands).
- Generated Go today: goktmark `gen/goktmark/util/Util.go` (`htmlEscapeTable`, `spaceTable`, `IsSpace`), `gen/goktmark/parser/Parser.go` (`triggerable`
  field and `make([]bool, 256)` in the constructor, read `p.triggerable[int(c)&255]` in `parseBlock`).
