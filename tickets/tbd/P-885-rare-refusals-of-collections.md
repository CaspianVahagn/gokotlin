# P-885 · An `Iterable` plus `null`, `contains` of an empty `List<Nothing>`, `groupByTo` with two lambdas, `Random` as a value

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.8 (proposed) |
| Depends on | P-877 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
Four rare programs that JVM Kotlin compiles do so here, or get one message with the reason and a way out.

## Scope
- in: **internal error:** `val xs: Iterable<Int> = listOf(1); println(xs + null)` (`cannot use x (variable of type int) as *int`), the same for `val nn: Iterable<Nothing?> = listOf(null); nn + "a"` and `listOf(1) + nn`. With `List<Nothing?>` it works
- in: `listOf(1).mapNotNull { null }.contains(1)` is refused with "`is Nothing` of a value of type `Int`"; the JVM prints `false`
- in: `groupByTo(destination, keySelector, valueTransform)` is missing ("Too many arguments")
- in: `val p = Random` is refused ("type `Random.Default` has no Go type"), `listOf(Random)` too; `val p: Random = Random` works

## Acceptance criteria
- [ ] Each program in a golden, compared with JVM Kotlin, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-876 and P-877 (2027-01-01), all in 0.22.6-alpha too.
