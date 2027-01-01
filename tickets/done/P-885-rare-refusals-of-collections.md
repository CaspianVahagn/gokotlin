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
- [x] Each program in a golden, compared with JVM Kotlin, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-876 and P-877 (2027-01-01), all in 0.22.6-alpha too.

## Completion note

- Date: 2027-01-01
- `Iterable` plus `null`: the loop over an iterator kept the element type of the inlined function (`Int?`), while `Next()` gives that of the source (`int`); the loops over a list ask the source already (P-481). `ForLoopsLowering.elementOfSource` gives the iterator and `next()` the type of the source, and the variable is converted from it, `x := rt.Ptr(_t1.Next())`. This covers every stdlib and own `inline` function whose `T` is wider than the elements. It was also **silently wrong**: a null of an `Iterable<Square?>` plus a `Shape` was no longer `== null`.
- `contains` of a `List<Nothing>`: `WiderElementLowering` made the test `x is Nothing`. A lookup in a collection of `Nothing` is now its "not found" value, after the receiver and the element have run; an `Iterable` and a `Sequence` are walked (`NothingElements`, new `rt.SeqNever` for a sequence that an inline function takes). The same for `List<Nothing?>` and a nullable element.
- `groupByTo` with a value: for `Iterable`, arrays, `Sequence` and `String`. The body uses `getOrPut`, so `HashOnceLowering` applies as it is (P-876).
- `Random`: the type `Random.Default` is `*rt.Random` (`TypeMapper.fqName`); `is Random.Default` is the comparison with the object, as a seeded `Random` has the same Go type; `Random::nextInt` is the member of `Random`. A cast to `Random.Default` and `is Random.Default?` are refused with a way out.
- Other companion objects: another cause (their members are package-level functions, S3-03). They stay refused, and the message now names the ways out; P-890 is the feature.
- Goldens: `iterable_plus_null`, `iterable_wider_elements`, `iterable_nothing_lookups`, `sequence_nothing_lookups`, `list_of_null_lookups`, `group_by_to_values`, `random_object_value`, `random_object_is`, `random_object_reference`, `random_object_library`, `random_object_cast_unsupported`, `companion_object_value_unsupported`. Go test `TestSeqNever`.
- One existing golden changed, `plus_minus_collections`: a sequence of `Nothing` under `-` is `rt.SeqNever[int](..)` and no longer a function literal; same output.
- Difference that stays: a `mutableSetOf<Nothing>()` does not ask the element for its `hashCode`.
- New tickets: P-890, P-891.
- Deviations: the docs site (Definition of Done 5) is left to the coordinator.
- Verification: `compare-jvm.sh`, normal and `--prod`: the JVM output is the `.out` of each new golden (the library golden: compiled and run on the JVM as two files). Goldens through the runner: 370 related cases, chosen by content (`Nothing`, `Random`, `Iterable`, `groupBy`, a lookup, an iterator loop in the Go, a companion or "no Go type" in a message), one change, read and accepted. After the last edits (the refusal of `is Random.Default?`, a tidier `NothingElements`) the 132 of them with `Nothing`, `Random` or a lambda that gives null, and the 12 new ones, again: pass; these 12 and `plus_minus_collections` also with `--prod`. `:compiler:backend:test`, `:compiler:driver:test`, `:compiler:frontend-bridge:test`, `:stdlib:checkStdlib`, `launcherCheck`: pass, `gokt/` is unchanged. `rt`: `gofmt`, `go vet`, `go test ./...` clean. Not run: the full `goldenTest` and `goldenProdTest`, `check`, `e2eTest`, `releaseDryRun`, the sample projects.
