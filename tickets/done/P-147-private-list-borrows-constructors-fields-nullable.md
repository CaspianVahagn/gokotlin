# P-147 · Fused results stay bare slices when passed to constructors, stored in fields or held as `List?` (GK-006)

| Field | Value |
|---|---|
| Stage / WP | readable output, genki findings review 2026-12-10 |
| Depends on | — |
| Route | scout |
| Spec | [ADR-0004](../../docs/adr/0004-mutablelist-representation.md) §2, [ADR-0044](../../docs/adr/0044-collection-chain-fusion.md), `docs/research/2026-12-genki-findings-review.md#gk-006` |

## Goal
A fused `map`/`filter` result consumed as a read-only list is a bare `[]T` (`make([]T, 0, n)`), not `&[]T{}` with `*result` everywhere, in every consumer position, not only `return` and function arguments.

## Scope
- in: the borrow analysis in `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/MutableLists.kt`:
  - arguments of `IrConstructorCall` / `IrDelegatingConstructorCall` / `IrEnumConstructorCall` whose parameter is a slice view (today only `visitCall` is handled)
  - `IrSetField` values whose field type is a slice view (class property initialisers, `l.LongTitles = *result`)
  - nullable read-only targets (`val x: List<T>? = ...`): use `TypeMapper.isSliceViewOrNullable` for variable, set-value and return targets
- out: `MutableList` properties, which stay `*[]T` by design (ADR-0004).

## Deliverables
- `MutableLists.kt` changes + unit test if the module has one for the analysis
- updated goldens (`-PupdateGolden`): `collection_fusion` (`NewLibrary`), `nullable_collections`, `nullable_collections_more`, `collection_aliases` if affected
- new golden `fused_result_borrows`: `StageNode("x", xs.map { f(it) }, true)` (constructor argument), a class property initialiser, a `List?` local

## Acceptance criteria
- [ ] the three positions above produce `result := make([]T, 0, n)` / `result := []T{}` and no `*result`
- [ ] a genuinely shared list (alias, `fill(xs)`, stored as `MutableList`) is still boxed: golden `collections_alias` unchanged
- [ ] `./gradlew goldenTest` green; `gofmt -l` empty, `go vet` clean
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Reproduces in the repo already: `tests/golden/collection_fusion/collection_fusion.go` `NewLibrary` (`l.LongTitles = *result`) and `tests/golden/nullable_collections/nullable_collections.go` (`filtered := *result`).
- Check that `slices.Grow` on a now-bare fresh list folds into `make([]T, 0, n)` as on the good path (`Titles`).
- A missed borrow costs readability, not correctness (ADR-0004 consequences); an over-eager borrow breaks aliasing, so keep the `collections_alias` golden as the guard.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
- Date: 2026-12-10
- Summary: `MutableLists.kt` now treats as borrows (1) the arguments of `IrConstructorCall` / `IrDelegatingConstructorCall` / `IrEnumConstructorCall` (the call logic of `visitCall` moved into a shared `borrowArguments`), (2) `IrSetField` values whose field type is a read-only list (`visitSetField`), (3) nullable read-only targets (`List<T>?` variables, set-values, returns via `TypeMapper.isSliceViewOrNullable`). `slices.Grow` already folds into `make([]T, 0, n)` once the list is bare, so no emitter change. New golden `fused_result_borrows` (constructor argument, property initialiser, `List?` local; negatives: `MutableList` constructor parameter and `var` property stay boxed, `addAll` into a field copies). Updated goldens: `collection_fusion` (`NewLibrary`), `map_data_class_keys`, `nullable_collections`, `nullable_collections_more`; `collections_alias` / `collection_aliases` unchanged. The launcher's committed Go (`gokt/CommandTable.go`, `gokt/GradleTasks.go`) regenerated with `./gradlew launcherSync` (same improvement). ADR-0004 §2 wording extended.
- Deviations from ticket/spec (+ ADR link): none.
- Findings / open questions added to docs/open-questions.md: none.
- Verification: `./gradlew goldenTest` 373 passed; `./gradlew build e2eTest` (see report); runner checks gofmt/vet on generated Go.
