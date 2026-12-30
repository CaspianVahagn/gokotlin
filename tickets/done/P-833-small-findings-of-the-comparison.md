# P-833 · Small findings of the comparison with JVM Kotlin

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.2 |
| Depends on | P-797 |
| Route | major |
| Spec | docs/research/2026-12-compare-with-jvm.md, docs/dialect.md |

## Goal
These programs run as on the JVM:

```kotlin
val s: String? = "b"; s.orEmpty().padStart(3, 'x')               // invalid Go: *string given as string; also "b".orEmpty().drop(5)
if (true.takeIf { e -> e } ?: run { x = 2; false }) println(x)    // non-boolean condition
mapOf(1 to 2).entries.fold(mapOf(3 to 4).mapValues { (a, b) -> a + b }) { acc, (k, v) -> acc.mapValues { (c, d) -> d + v } } // name <destruct>
listOf<Int>().subList(3, 1)                                       // JVM IndexOutOfBoundsException, ours IllegalArgumentException
```

## Scope
- in: `orEmpty` first, then the causes `elvis-condition`, `destruct-name`
- in: `empty-sublist` copies a detail of the JVM's `EmptyList`: fix it if it is one line, else propose won't fix
- in: a refused `run { ..; (-4) as Any? } is String` inside a lambda (seed 2, not made small)

## Acceptance criteria
- [x] The small programs as golden cases, same output as the JVM, normal and `--prod`
- [ ] The lines of the causes are gone from `tests/compare/known.txt` and `causes.txt`, and `./gradlew compareJvm` finds nothing new (done but for `empty-sublist`, which waits for the decision of the owner)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-797 (2026-12-29) with generated programs, not caused by 0.22.0-alpha as far as known.
- One generated program made the Go compiler itself panic (nil dereference in `ssagen`); it was lost and could not be repeated.

## Completion note
- Date: 2026-12-30
- `orEmpty` and `elvis-condition` are one cause: where the inliner knows that the `x` of `x ?: y` is not null, `InlinedConstantConditions` puts `x` in the place of the `when`, and with the `when` went the only word that it is no null: Go had the pointer of a `String?`. Now it is the value that the temporary got, if that is a constant or a `val` of a type without null (`"b".orEmpty()` is `"b"`), else a smart cast (`notNull`).
- `destruct-name` was more than a name. `LiveMapEntries` makes a read of an entry of `m.entries` a read of the map where the lambda can write the map. It took the entries of a loop in an **argument** of the inlined function (`fold`'s `initial`) for entries of `m`: `m.entries.fold(other.entries.sumOf { (k, v) -> k * v }) { acc, (k, v) -> m[k] = 7; acc + v }` read the values of `m` for the keys of `other`, silently wrong. The arguments run before the walk and are not looked at any more.
- `empty-sublist` is not one line, proposed as won't fix (the owner decides): the JVM tests `from < 0` and `to > size` (`IndexOutOfBoundsException`) before `from > to` (`IllegalArgumentException`), for every list, not only for an empty one: `listOf(1).subList(5, 3)`. `rt.CheckSubList(from, to)` does not get the size; with it each `subList` with variable bounds needs its receiver in a local. Its lines stay in `known.txt` and `causes.txt`.
- The refused `run { s = s; (-4) as Any? } is String` needs neither the `run` nor the lambda: it stood in front of a `requireNotNull(null)`, so nobody reads its value, and a type test as a statement (`x is String`) had no Go. It leaves its operand now (`IrToGo.isOperandOnly`).
- Goldens: `or_empty_not_null`, `elvis_as_condition`, `entries_nested_destructuring`, `type_test_statement`; `.out` from the JVM. Changed: `array_views_and_nullable_receivers`, `nullable_range`, `default_arg_type_parameters_nullable`: the copy of a value that is known to be not null is gone (`len(xs)` for `_t1 := xs` and `len(_t1)`, `5` for `_t19 := 5`), the later temporaries have other numbers.
- Verification: with P-831, see there. Six programs of `unused-result` (P-830) are the same as on the JVM now too: `s1p0168`, `s1p0258`, `s1p0354`, `s1p0444`, `s1p0600`, `s1p0776`; their lines are left to P-830.
- Open: the text for the docs site is in the report, `../gokotlinDocs` was not touched.
