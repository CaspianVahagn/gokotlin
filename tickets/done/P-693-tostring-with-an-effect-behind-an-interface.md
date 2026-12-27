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
- [x] Golden with the output of JVM Kotlin (`template_text_order_unseen`, `template_text_order_library`)
- [x] No golden changes in programs without such a `toString`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: the first option. New `backend/lower/MemberEffects.kt`: once per program, before `ExpressionToStatementLowering` moves the first statement, it asks what the `toString`, `equals`, `hashCode` and `compareTo` of every class do (write or print, may throw, depend on a `var` of the function around an object or lambda), and which types may hide such a class; repeated until nothing is added, so the order of the files does not matter. `TextChange.of` and `Writes` ask it. `Writes` counts bits now and answers three more questions with the same walk (output, failure or jump, assignment of a local). Behind an open member or a function value that a `toString` calls it follows every body of the program that may run.
- Also wrong before and fixed here, all with a known class too: a `toString` that throws or prints before a later part that throws, jumps or prints (`"$failing ${error("late")}"`); an `equals`, `hashCode`, `compareTo` or `toString` in a later part that writes what an earlier part shows (`"$log ${if (a == b) 1 else 2}"`); an object or lambda that shows a `var` which a later part assigns; the text of a Go value (`bytes.Buffer`).
- Library headers: `@file:gokotlin.internal.GoHeaderEffects("text.writes=lib.Shape", ...)`, only for a source with such a member (ADR-0045, "Amended in P-693"). Selections of `@file:GoBuild` files share the answers (`VariantDemand.memberEffects`).
- Limits (docs/dialect.md, "A `toString` that does something"): the templates of a library do not know the classes of the program; a header class whose hand-written `toString` prints a value of the program; exceptions out of stdlib and Go functions in a `toString`; Go functions by a rule on their declaration.
- Deviations from ticket/spec (+ ADR link): none; ADR-0045 amended.
- Findings / open questions added to docs/open-questions.md: Q1440; tickets P-705, P-706.
- Verification: 742 golden/debug cases (every one with a template, a `+` chain, a `toString`, `equals`, `hashCode` or `compareTo`, a data class or a header): 740 pass without a change of an existing file; `function_compared_with_null_places` and `lateinit_discarded_read_places` fail, and fail in the same way without this ticket (8b750682). The new goldens also pass with `--prod`. `:compiler:backend:test`, `:compiler:driver:test` (new: `TextOrderTest`, a case in `BuildVariantsTest`), `:compiler:frontend-bridge:test`, `:stdlib:checkStdlib` pass; `launcherSync` changes nothing. Not run here: the full `goldenTest`, a benchmark. The docs site is updated with the batch.
