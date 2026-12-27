# P-693 · The order of a `toString` that writes something, behind an interface

| Field | Value |
|---|---|
| Stage / WP | S1, 0.21.0-alpha |
| Depends on | P-692 |
| Route | scout |
| Spec | docs/dialect.md (Texts in order) |

## Goal
Decide whether a `toString` that writes something, or fails, keeps Kotlin's order also where the compiler does not see its class.

## Evidence
Left open by P-692. **Silently wrong**, for a `toString` with a side effect only.
```kotlin
class Loud(val log: MutableList<String>) { override fun toString(): String { log.add("t"); return "L${log.size}" } }
val a: Any = Loud(log)
println("$a ${if (log.size > 0) "one" else "none"}")   // Kotlin: L1 one      Go: L1 none
println("$failing ${error("late")}")                   // Kotlin throws what `failing.toString()` throws, Go `late`
```
With the static type `Loud` the first line is right. `TextChange.of` takes a `toString` of an interface, an open class, `Any` or a type parameter to write nothing, because otherwise every such template with an `if` in it would get a temporary. `equals`, `hashCode` and `compareTo` have the same assumption in `Writes`.

## Scope
- in: ask once per program whether any class has a `toString` that writes; if so, treat unknown types as writing; or a Won't fix entry in CHANGELOG.md
- out: classes of the caller in the templates of a library

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin, or the decision in the Won't fix list
- [ ] No golden changes in programs without such a `toString`
- [ ] Definition of Done (CLAUDE.md) satisfied
