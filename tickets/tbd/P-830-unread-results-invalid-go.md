# P-830 · A result that nothing reads gives Go that does not compile

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.2 |
| Depends on | P-797 |
| Route | major |
| Spec | docs/research/2026-12-compare-with-jvm.md, docs/dialect.md |

## Goal
These programs run:

```kotlin
val x = listOf(1).fold(0) { a, b -> b }                 // x is not read; also reduce, m.values.first(), xs.firstOrNull().let { println("q") }
val k = 5; var a = 1; if (run { a = 2; true }) println(a) else println(k)
when (val r: Rs<Int> = mk()) { is Ok -> r.v.let { x -> 5 }; is Err -> r.m.let { y -> 6 } }
runCatching { 1 }.fold({ Op.A }, { Op.B }).let { 5 }    // refused: "this expression as a statement has no Go translation"
```
Today: `declared and not used`, an internal error for the user.

## Scope
- in: the causes `unused-result`, `dead-branch`, `unused-when-subject`, `discarded-let`; one rule for a variable that Go does not see used, not one per case
- in: `s1p0078` has the same message and none of the small programs shows it: `./gradlew compareJvm -Ponly=78 -PreduceFindings`

## Acceptance criteria
- [ ] The small programs as golden cases, same output as the JVM, normal and `--prod`
- [ ] The lines of the causes are gone from `tests/compare/known.txt` and `causes.txt`, and `./gradlew compareJvm` finds nothing new
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-797 (2026-12-29) with generated programs, not caused by 0.22.0-alpha as far as known.
- 22 of 990 programs: the most frequent invalid Go.

## Completion note
