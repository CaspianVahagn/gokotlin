# P-663 · `a is Double` in an inline function whose `T` is a primitive

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | P-650 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
A type test of a type parameter that the inliner replaced with a primitive is decided at compile time, and the branch it rules out is gone.

## Evidence
Found by P-650, 2026-12-26.
- `inline fun <T> kind(a: T) = if (a is Double) a + 1.0 else 0.0; kind(3)` is `unsupported: implicit cast from kotlin.Int to kotlin.Double`; the JVM prints `0.0`.
- `inline fun <T> both(a: T, b: T) = a is Double && b is Double; both(1.0, 2.0)` is `true && true` in Go, which `go vet` reports (`redundant and`). The output is right.

Review of P-650: `inline fun <T> eq(a: T, b: T) = a == b` with `eq<Any>(1.0, 1)` is `unsupported: operator EQEQ on kotlin.Double, kotlin.Int` (also in 0.20.0-alpha; `false` on the JVM): two different primitives that meet in an inlined body.

## Acceptance criteria
- [x] A golden with the output of JVM Kotlin: `is`, `!is`, `when`, `&&` / `||` with a `T` that is an `Int`, a `Double`, a `String` and an `Any`
- [x] No literal condition is left in the Go; an operand with an effect is still evaluated
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
2026-12-27.

- `InlinedConstantConditions`, first run (after the inliner, before any smart cast is emitted): in an inlined body `is`, `!is`, `==` and `===` are decided by the type of the value that a parameter was given, where that type settles it. The ruled-out branch, `&&`, `||`, `!`, `if`, `when` and `while` around it go; what an operand does runs before, once for each test. A decided result reaches the condition of the caller through the second run.
- `do { } while (x is Int)` of a `String` is `for { ...; break }` (`ExpressionToStatementLowering.exitIfNot`).
- Also: two unrelated classes, a class against a collection, a list against a set or map; `==` of an enum or value class, and of a class without an `equals` of its own, against another type; `===` of two objects or classes (added in review); `x == null` of a non-null collection (`false`, also for a nil slice of Go).
- A literal stays in one shape: `f() > 1 || true`, `f() > 1 && false` where the left operand does something or can fail. It must run, and the expression is a value.
- Kept: a test written on a value of a known type outside an inlined body, with its warning; every test that the type does not settle (`Any`, an interface, an open class, a nullable value).

Deviation: P-448 said that a collection in `x == null` of an inlined parameter is compared as it is. It is decided now: without the type tests around it, `when (x) { is String -> ..; null -> .. }` of a non-null list would have become `xs == nil`.

Not answered, still a diagnostic: tests between types of the standard library (`ArrayDeque` as a `List`) and `==` with an `equals` of the program: P-668. Found: P-666 (silently wrong, older), P-667.

Goldens `inlined_type_tests`, `inlined_type_tests_nested`, `inlined_type_tests_classes`, `inlined_equality_of_other_types`, `inlined_identity_of_other_objects`; the output is that of JVM Kotlin 2.4.21.
