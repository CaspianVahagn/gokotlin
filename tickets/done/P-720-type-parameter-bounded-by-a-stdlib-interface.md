# P-720 · Go that does not compile: a type parameter bounded by a stdlib interface loses its bound

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | P-697, P-698 |
| Route | scout |
| Spec | docs/dialect.md, ADR-0003 |

## Goal
`fun <T : AutoCloseable> f(t: T)` can call the members of its bound, and `t.use { }` works.

## Evidence
Found by the review of P-697/P-698, 2026-12-27 (probe `/var/tmp/sentinel/p697/bound`):

```kotlin
fun <T : AutoCloseable> a(t: T): T { t.close(); return t }
fun <T : Iterator<Int>> i(t: T) = t.next()
fun <T : Comparator<Int>> k(t: T) = t.compare(1, 2)
class Box<T : AutoCloseable>(val t: T) { fun end() = t.close() }
fun <T : AutoCloseable> g(t: T) { t.use { println("in") } }
```

The Go is `func A[T any](t T)`: "t.Close undefined (type T has no field or method Close)", reported as an internal error. `T : Comparable<T>` works. `for (x in t)` with `T : Iterable<Int>` is a diagnostic today ("for loop over a value of the type parameter T").

## Scope
- in: every stdlib interface that a program can implement as a bound of a function, a class, an extension; `use`; several bounds (`where T : AutoCloseable, T : Named`); a nullable bound; a call with a class, an anonymous object and a stdlib value as the argument; a library that exports such a function
- in, if it is little work: the `for` loop over `T : Iterable<X>` and `T : Iterator<X>`
- out: `CharSequence` as a bound (its members are missing in the stdlib)

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin, normal and `--prod`
- [x] The Go of generics that compile today is unchanged
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `codegen/StdlibBounds.kt` says which stdlib bounds are Go constraints (`Generics.constraint`); `AutoCloseable`, `Closeable`, `Iterator`, `Comparator`, `Iterable`, `Throwable` and the stdlib exceptions, each only where the declaration needs it (a member of the bound, a `T` handed on as the bound), with `lower/BoundArguments.kt` reporting a list given to it. An implicit cast from such a `T` to its bound is the value; `for` over `T : Iterable / Iterator` calls its methods; a `Nothing?` type argument is the bound.
- Deviations from ticket/spec: a list as a `T : Iterable` that is used as one is a diagnostic. A final exception class as a bound stays the diagnostic of ADR-0003.
- Findings / open questions added to docs/open-questions.md: none
- Verification: probes against JVM Kotlin, normal and `--prod`, one with a library project; goldens `bound_stdlib_interface`, `bound_stdlib_interface_classes`, `bound_stdlib_interface_passed`, `bound_throwable` (the coordinator added `Throwable` and exception bounds during the work), `bound_iterable_rejected`.
