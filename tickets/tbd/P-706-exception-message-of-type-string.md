# P-706 · An exception that overrides `message` as a `String`

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | major |
| Spec | docs/spec/05-exceptions.md, docs/dialect.md (Exceptions) |

## Goal
`override val message: String` (not `String?`) in a class below `Throwable` gives Go that compiles; at the least the diagnostic that other narrower overrides get.

## Evidence
Found by P-693 (probe `/var/tmp/sentinel/p693/message`). Common Kotlin, and an internal error today:
```kotlin
class Bad(val code: Int) : Exception() { override val message: String get() = "code $code" }
fun main() { try { throw Bad(3) } catch (e: Exception) { println(e.message) }; println(Bad(4).message.length) }   // Kotlin: code 3, 6
```
```
gokt: internal error: the compiler generated Go that does not type-check
cannot use b (variable of type *Bad) as rt.Throwable value in argument to rt.InitThrowable: *Bad does not implement rt.Throwable (wrong type for method Message)
```
With `String?` it works (golden `exceptions_more`). For classes of the program a narrower result is the diagnostic `unsupported` (docs/dialect.md: "Go has no covariant results"); this one slips past it.

## Scope
- in: `message` as `String`, as an accessor, a `val` and a constructor property (`class Bad(override val message: String) : Exception(message)`); `cause` as a non-null type; read with the static type of the class and of `Throwable`
- out: other overrides with a narrower type, when they already work

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied
