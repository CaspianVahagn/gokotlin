# 0007 · `Pair`, `Triple` and `Map.Entry` are hand-written in `rt`, used as pointers (Pair, Triple) and as a value (Entry)

## Status

Accepted (same mechanism as ADR-0006)

## Date

2026-12-01

## Context

S2-08 needs `Pair`, `Triple`, `a to b` and destructuring. The pipeline emits no stdlib class into Go (ADR-0006), so a `data class Pair` in the stdlib cannot be
compiled like a user data class (S3-02); its synthesised `copy` / `componentN` / `equals` would have no Go form. Two questions: where do the types live, and are
they values or pointers.

## Decision

- **Where**: `rt/tuples.go` holds `Pair[A, B any]`, `Triple[A, B, C any]` (fields `First`, `Second`, `Third`) and `Entry[K, V any]` (`Key`, `Value`). The stdlib
  declares `Pair` / `Triple` as plain classes (`stdlib/src/kotlin/Tuples.kt`) whose constructor, properties, `componentN` and `toString` are `@GoIntrinsic`
  templates (`&rt.Pair[$T0, $T1]{First: $0, Second: $1}`, `$0.First`, ...). `copy` and `toList` are inline extensions. `TypeMapper` maps `kotlin.Pair<A, B>` to
  `*rt.Pair[A, B]` (`tupleType`) and `kotlin.collections.Map.Entry<K, V>` to `rt.Entry[K, V]` (`entryType`). The intrinsic template parser learned a literal of a
  generic type of another package (`` &`pkg`.Name[$T0]{...} ``).
- **Pair and Triple are pointers** (like a final class, D11): a nullable `Pair?` is the nil pointer with no box machinery (S3-09), a pair is passed and stored
  without copying, and `rt.Equals` / `rt.ToString` treat it like any class instance. `String()` prints `(1, 2)` (components through `rt.ToString`), `Equals(any)`
  compares the components with `rt.Equals` (D20, a data class), `HashCode()` is Kotlin's `31 * h(first) + h(second)`. `==` of two tuples is `rt.Equals` (`rt.EqualsRef`
  when one is nullable); a template or `println` of one is `rt.ToString`.
- **Entry is a value**: only the lambdas of the inline `Map.filter` / `mapValues` / `mapKeys` receive one, and the loop makes it per pair
  (`rt.Entry[K, V]{Key: key, Value: value}`), so nothing is allocated on the heap. A `for ((k, v) in map)` has no entry at all (`for k, v := range m`).
- **Destructuring** needs no new lowering: `val (a, b) = p` is the `componentN` intrinsics (`p.First`), exactly the field reads of a user data class. A `for ((a, b) in
  list)` keeps the list element as a `_t<n>` loop variable and reads the components in the body (`ForLoopsLowering`).

## Consequences

- Nothing about the stdlib compilation changes. A new tuple type needs the three-way sync (`rt`, stdlib, `TypeMapper`), like an exception class.
- **Variance is lost**: Go generics are invariant, so a `Pair<Int, Dog>` is not assignable to `Pair<Any, Animal>` although Kotlin's `Pair<out A, out B>` allows it (Q125).
  The same holds for the `MutableList` of ADR-0004 inside a pair: the stdlib builds `Pair<List<T>, List<T>>` with explicit type arguments.
- A `Pair` as a map key or set element is reported (Q11 keys are primitives only), because a pointer key would compare by identity.
- `is Pair<*, *>` and `hashCode()` of a value typed `Any` are not supported (S3-20 / Q125).

## Alternatives rejected

- **A value struct `rt.Pair[A, B]`**: Go `==` would then be the key equality, but a nullable `Pair?` needs the box of S3-09 (`*rt.Pair`, `rt.EqPtr`) and every generic helper has to
  handle two forms; copies of a struct of two interface-sized fields on every call. The map-key gain is small (Q11 keys stay limited to primitives).
- **A real `data class Pair` in the stdlib emitted per program**: needs class emission for stdlib declarations (ADR-0006 rejected it).
- **Generating `Entry` as a pointer**: an allocation per iteration for a value that never escapes the inlined lambda.
