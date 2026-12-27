# P-705 · An enum entry with a `toString` of its own

| Field | Value |
|---|---|
| Stage / WP | S1, 0.21.0-alpha |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md (enums) |

## Goal
`enum class E { A { override fun toString() = "a!" }, B }` compiles, and `"$e"`, `println(e)` and a list of entries print what JVM Kotlin prints.

## Evidence
Found by P-693 (probe `/var/tmp/sentinel/p693/enumentry`). The compiler refuses the program, and without a position:
```
src/main/kotlin/Main.kt: error: unsupported: member toString has no Go name
```
```kotlin
enum class E { A { override fun toString(): String = "a!" }, B }
fun main() { println(E.A); println(E.B); println("${E.A} ${E.entries}") }   // Kotlin: a!  B  a! [a!, B]
```
An `open fun` that an entry overrides works (golden `header_library`, `Color.warm`); a `toString` of the enum class itself works too.

## Scope
- in: `toString` of an entry; `equals` and `hashCode` cannot be overridden there
- out: more members of entries

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin, normal and `--prod`: an entry alone, in a template, in a list, as `Any`, as a map key; `name` stays the name
- [x] `MemberEffects` (P-693) sees the `toString` of an entry that writes (`"$e ${if (n > 0) 1 else 2}"`)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `ClassCodegen`: a `toString` that an entry overrides is the enum's `String()` (a switch, the name for the other entries); `name` reads the name table (written inline for an enum of another Go package, whose table is not exported; this also fixes `name` of a library enum with its own `toString`, which did not compile). `super.toString()` in an entry is the name. A `super` call of a member of the enum in an entry body is a diagnostic with a position (was an internal error). `MemberEffects` sees the entry's `toString` without a change. Goldens `enum_entry_tostring`, `enum_entry_tostring_library`, `enum_entry_tostring_errors`.
- Deviations from ticket/spec: none.
- Findings: P-709.
- Verification: the three goldens, the related goldens of enums and exception classes, `:compiler:backend:test`, `:compiler:driver:test`; comparison with JVM Kotlin normal and `--prod`.
