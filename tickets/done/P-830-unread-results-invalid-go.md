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
- [x] The small programs as golden cases, same output as the JVM, normal and `--prod`
- [x] The lines of the causes are gone from `tests/compare/known.txt` and `causes.txt`, and `./gradlew compareJvm` finds nothing new
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-797 (2026-12-29) with generated programs, not caused by 0.22.0-alpha as far as known.
- 22 of 990 programs: the most frequent invalid Go.

## Completion note

- Date: 2026-12-29
- Cause: whether a local gets `_ = x` was decided on the IR (is there a read?), at 12 places. Go looks at the Go: an inlined `fold` writes its result local and never reads it, a branch that a constant decides takes the only read with it, a type switch binds a name that no case mentions.
- Summary: `codegen/UnusedLocals.kt` is the one rule, on the finished Go AST and with Go's own definition: `x = v` and the redeclaring `:=` are no use, everything else is. The 12 places are gone. A local of the source keeps its declaration and gets `_ = x`. A temporary `_t<n>` goes, and what it was given stays as a statement when it runs something. A loop variable is `_` or left out, an unread name of a type switch is left out. It runs before `GoTidy`.
- Found on the way and fixed, because the rule above would have made it silently wrong: the parameter of an inlined lambda (`_t1 := element`) that a local function reads could be hidden by a `_t1` of that function. Go refused the outer one as unused, which was the only sign. `ExpressionToStatementLowering.numberTemporaries` now gives it a number that the literal does not have.
- `discarded-let`: a discarded enum entry, field, class reference or `vararg` is a statement or nothing (`IrToGo.statement0`).
- `s1p0078`: a map literal with one key twice. The value under the first one is made before (`_t6 := NewUs2(xs)`) and is in no map; it is the statement `NewUs2(xs)` now.
- Golden: `unused_result`, `unused_when_subject`, `unused_hidden_name`, `discarded_let`, `captured_temporary`, output from JVM Kotlin 2.5.0; unit tests `UnusedLocalsTest`.
- Compared with the JVM: 25 of the 26 programs of the four causes are the same now, normal and `--prod`. The other one, `s1p0789`, did not compile before and now shows an older difference, the cause `in-order` in `causes.txt` (not this ticket).
- Deviations: none.
- Verification, on the merge with P-826, P-827, P-820, P-829, P-832 and 0.22.1-alpha (P-830 and P-815 together): full `goldenTest` 1272 passed, 0 failed; full `goldenProdTest` 1257 passed, 0 failed, 15 skipped (export and library cases); `:compiler:backend:test` 60, `:compiler:driver:test` 359 (2 skipped), `:compiler:frontend-bridge:test` 98, 0 failed; `:stdlib:checkStdlib` passed; in `rt` `gofmt`, `go vet` and `go test ./...`. `compareJvm` with 1000 programs: 969 of 990 the same (911 in 0.22.1-alpha), nothing new but `s1p0789`, which is in `known.txt` as `in-order`. `launcherSync` changed nothing in `gokt/` (before the merge). Not run: `e2eTest`, `launcherCheck`, the sample projects.
