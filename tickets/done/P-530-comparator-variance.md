# P-530 · `Comparator<in T>`, `compareBy(comparator) { }`, `maxOf(a, b, comparator)`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | P-502 |
| Route | scout |
| Spec | docs/dialect.md; ADR-0021 |

## Goal
A comparator of a wider type sorts a narrower list, and the remaining usual forms exist.

## Evidence (after P-502)
- `fun <T : Comparable<T>> mx(xs: List<T>, c: Comparator<in T>): T = xs.maxWith(c)`: `Return type mismatch: expected 'T', actual 'CapturedType(in T)'`; Kotlin's functions take a `Comparator<in T>` (`dogs.sortedWith(byAnimalName)`)
- `compareBy<P, String>(String.CASE_INSENSITIVE_ORDER) { it.n }`, `maxOf("a", "b", naturalOrder())`: no such overload
- **Go that does not compile:** a smart cast from `T?` given to `Comparator<T>.compare` in an inline function: `inline fun <T : Any> inf(c: Comparator<T>): Comparator<T?> = Comparator { a, b -> if (a == null) -1 else if (b == null) 1 else c.compare(a, b) }` with `T = String`: `cannot use a (variable of type *string) as string value in argument to _t1.Compare`

## Scope
- in: `Comparator<in T>` in every function that takes a comparator (`sortedWith`, `sortWith`, `maxWith`, ..., `then`, `thenBy`), with the Go adapter for a `Comparator<Animal>` used on `[]*Dog` (evaluated once)
- in: `compareBy(comparator, selector)`, `compareByDescending(comparator, selector)`, `thenBy(comparator, selector)`, `thenByDescending(comparator, selector)`, `maxOf` / `minOf` with a comparator
- in: the smart cast, for any member of a generic interface that takes a `T`; the typed locals of `nullsFirst` / `nullsLast` can go then

## Acceptance criteria
- [x] Goldens with the output of JVM Kotlin
- [x] `docs/dialect.md` brought up to date
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-25
- Summary: every stdlib function that takes a comparator declares `Comparator<in T>` (`Comparator<in R>` of `maxOfWith`); where the Go type differs (`rt.Comparator[Animal]` for `[]*Dog`, also a class that implements `Comparator<Animal>`) the backend makes an adapter `rt.ComparatorFunc[*Dog](...)` (`comparatorAdapter` in `IrToGo.kt`), a non-variable comparator is evaluated once. Added `compareBy` / `compareByDescending` / `thenBy` / `thenByDescending` with a comparator and `maxOf` / `minOf` with a comparator (two and three values). `compare` on a library `Comparator` converts its arguments to the receiver's `T`, so a smart cast of a `T?` is read out of its box; the typed locals of `nullsFirst` / `nullsLast` are gone. No change of representation.
- Deviations from ticket/spec: none. User generic interfaces already converted their arguments (the golden has one).
- Findings: none
- Verification: golden `comparator_variance` (output of JVM Kotlin 2.4.21), `comparator_orders` / `comparator_probes` regenerated (shorter `nullsFirst` / `nullsLast` bodies); full gate at the end of the batch.
