# P-890 · A companion object as a value of its own type

| Field | Value |
|---|---|
| Stage / WP | S9, 0.23.0 (proposed) |
| Depends on | P-885 |
| Route | major |
| Spec | docs/dialect.md, "Objects and companions" |

## Goal
`val a = A`, `listOf(A)` and `A == A` of a class with a companion object do what JVM Kotlin does, as `val s: Shape = A` does today.

## Scope
- in: a companion of the program, with or without an interface, as a value of the type `A.Companion`: a `val`, an argument, an element, a receiver, `==`, `is`. Its members are package-level functions in Go (S3-03), so the value is an empty struct whose methods call them, as `pCompanionType` (P-21) for an interface. It starts the class where the JVM does (P-675, P-875)
- in: `val d = Dispatchers`, an object of the library that has no Go value ("type `Dispatchers` has no Go type")
- in: `val i = Int`, `val r = Regex`: decide, or keep the message
- out: `Random`, done in P-885

Runnable today, refused with a way out (golden `companion_object_value_unsupported`):

```kotlin
class A { companion object { fun f() = 1 } }
fun main() { val a = A; println(a.f()) } // JVM: 1
```

## Acceptance criteria
- [ ] Each form in a golden, compared with JVM Kotlin, normal and `--prod`, or refused with a way out
- [ ] A program without such a use keeps its Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-885 (2027-01-01). Rare: the message names two ways out, so this is a feature and no bug.
- P-887 (2027-01-02): a companion that an anonymous object captures as the parameter of an inlined scope function (`A.run { object : Job { override fun x() = g(1) } }`, `A.let { a -> object : Job { .. a.g(1) } }`) is refused for the same reason.
