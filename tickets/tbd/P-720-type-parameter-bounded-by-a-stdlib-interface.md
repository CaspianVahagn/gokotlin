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
- [ ] Golden with the output of JVM Kotlin, normal and `--prod`
- [ ] The Go of generics that compile today is unchanged
- [ ] Definition of Done (CLAUDE.md) satisfied
