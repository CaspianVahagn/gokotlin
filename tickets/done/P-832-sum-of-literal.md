# P-832 · `xs.sumOf { 2 }` is refused as ambiguous

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.2 |
| Depends on | P-797 |
| Route | major |
| Spec | docs/research/2026-12-compare-with-jvm.md, docs/dialect.md |

## Goal
```kotlin
listOf(1).sumOf { 2 }                       // 2
xs.sumOf { if (it > 0) 1 else 0 }
listOf(1, 2).mapNotNull { null }            // []
```
compile. Today the overloads for `Int` and `Long` are an "Overload resolution ambiguity"; `mapNotNull { null }` is refused too.

## Scope
- in: why Kotlin picks `Int` (`@OverloadResolutionByLambdaReturnType`) and what our stdlib or session lacks
- in: the other functions with overloads by the result of the lambda (`maxOf { }`, `minOf { }`, `sumOf` of `Double`, `UInt`)

## Acceptance criteria
- [x] The small programs as golden cases, same output as the JVM, normal and `--prod`
- [x] The lines of the causes are gone from `tests/compare/known.txt` and `causes.txt`, and `./gradlew compareJvm` finds nothing new
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-797 (2026-12-29) with generated programs, not caused by 0.22.0-alpha as far as known.
- Cause `sumof-literal`: 35 of 990 programs, the most frequent finding of all. Common Kotlin: do it first.

## Completion note
- Date: 2026-12-29
- Cause of `sumOf { 2 }`: Kotlin 2.5.0 has no rule for the literal. `FirOverloadByLambdaReturnTypeResolver` analyses the lambda and keeps the overloads that take its result; a literal fits `Int` and `Long`. If several are left and one of them does **not** have `@OverloadResolutionByLambdaReturnType`, the ones that have it are dropped. In Kotlin's stdlib the `sumOf` for `Int` and for `UInt` have no such annotation, on purpose; ours had it on all five. Overloads that a program declares itself with the annotation on both are ambiguous on the JVM too (run). The annotation is gone from the `Int` and `UInt` overloads of all four receivers (`Iterable`, `Sequence`, `ArraySource`, `String`).
- The other functions with this annotation were compared with Kotlin's sources (`flatMap*`, `maxOf` / `minOf` with `OrNull` and `With`, `maxBy`, `sortedBy`, `replaceFirstChar`): Kotlin has it on all of the `maxOf` overloads too, and a literal is an `Int` there because `Comparable<R>` is no `Double`. Nothing to change.
- Checked with 470 expressions (43 lambdas for 6 receivers of `sumOf` and for `maxOf`, `minOf`, `maxOfOrNull`, `minOfOrNull`, and 40 single uses; the static type is printed by overloads `st(Int)`, `st(Long)`, ...): both compilers refuse the same 47, one more is refused here (`flatMap` with a `Sequence`, old, in the report), and the other 422 have the same type, and the same value but for the sum of two `0x7fffffff` (6 expressions: an `Int` has 64 bits, D1).
- Cause of `mapNotNull { null }`: a `List<Nothing>` had no Go type (P-648). It is a `[]struct{}` now, as `Nothing` as a type argument is `struct{}` (P-135). Where a list of another type is expected it becomes that list: at the places that convert lists (`IrToGo.listWidens`), and for arguments of calls before the inliners (`NothingElements`, `gokotlin.internal.emptyAs`). Reading an element ends the path (`panic(rt.Unreachable())` where Go needs it), `e.firstOrNull() ?: x` leaves no unused variable (`InlinedConstantConditions.withoutResults`), and a `Nothing?` variable or call where a `String?` or another nullable type is expected is converted (`IrToGo.nullAsAny`). The last two also repair `val s: String? = ns[0]` and `ns.firstOrNull() ?: "none"` of a `List<Nothing?>` (`listOf(null, null)`, P-496), which were internal errors before. A list that nothing reads and that no code fills (`val u = xs.mapNotNull { null }`) gets the `_ = u` that Go needs (`IrToGo.declaredOnly`): otherwise it is the `append` that uses it.
- `xs.map { error("x") }` compiles by the same change; the line of `list_of_unit_unsupported` that refused it is an `associateWith` now. Still refused, with a message: a map with `Nothing` values, a set, a `Sequence` and a function value of `Nothing` (also `sortedBy` of a `List<Nothing>`).
- Goldens: `sum_of_literal`, `sum_of_literal_unsupported` (what Kotlin refuses too), `list_of_nothing`; `.out` from the JVM.
- Verification (2026-12-29), final code: `goldenTest` 1257 passed, 0 failed; `goldenProdTest` of `list_of_nothing`, `sum_of_literal`, `select_all_cases_return`, `nested_let_map`; comparison with the JVM of small programs, normal and `--prod` (25 functions with a `List<Nothing>` that is not read or used otherwise).
- Before the last change (`IrToGo.declaredOnly`): `:compiler:backend:test :compiler:driver:test :stdlib:checkStdlib` successful; `compareJvm` with 1000 programs: 990 valid, 942 the same, 0 new. The 35 programs of `sumof-literal` compile; 4 of them show another known cause now (`empty-sublist` 2, `discarded-let` 1, `unused-result` 1).
- After the merge with 0.22.1-alpha: unit tests and `checkStdlib` successful, `goldenProdTest` 1246 passed, 0 failed (15 skipped); `compareJvm`, 1000 programs: 990 valid, 948 the same, 6 refused as documented, 5 refused without need, 31 different, 0 new. Six lines of `unused-result` left `known.txt`.
