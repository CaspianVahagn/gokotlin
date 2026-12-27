# P-697 · A class that is `AutoCloseable` and has `close()` from its own interface is Go that does not compile

| Field | Value |
|---|---|
| Stage / WP | S3 (type system), 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
Such a class has the `Close()` that `AutoCloseable` asks for, or is a diagnostic.

## Evidence
Found by P-696, 2026-12-27 (no `Unit` type argument is needed, so it is a matter of the member names).

```kotlin
interface G { fun close() }
class R : AutoCloseable, G { override fun close() { println("closed") } }
fun main() { val a: AutoCloseable = R(); a.close() }
```

The member is named `Close_None` (in `G` too), the call through `AutoCloseable` is `a.Close()`: "type *R has no field or method Close".

## Scope
- in: the Go name of a member that overrides a stdlib interface member and a member of an interface of the program

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied
