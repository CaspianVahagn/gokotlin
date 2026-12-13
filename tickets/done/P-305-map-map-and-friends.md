# P-305 · `Map.map { (k, v) -> }`, `mapNotNull`, `flatMap`, `any`/`all`/`none`/`count` on a `Map` (GK-113)

| Field | Value |
|---|---|
| Stage / WP | genki findings (gokotlin-findings.md, v0.8.0-alpha) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (collections, map order D14); `stdlib/src/kotlin/collections/MapTransforms.kt` |

## Goal
`args.map { (k, v) -> "$k=$v" }` with `args: Map<String, String>` compiles, as in Kotlin.

## Scope
- in: inline `Map<K, V>` extensions in `MapTransforms.kt` following Kotlin's `Maps.kt`: `map`, `mapNotNull`, `flatMap`, `any`, `all`, `none`, `count`, `filterValues`, `filterNot`, `maxByOrNull`/`minByOrNull` if cheap; the lambdas take `Map.Entry<K, V>` so destructuring works. Order of the result is unspecified like every map walk (D14, Q197).
- in: `docs/dialect.md` line ~357 says "`entries`, `Map.forEach` ... do not exist", but both exist (`args.entries.map { }` compiles, `MapTransforms.kt:65`): correct the sentence.
- out: ordered maps (decided, D14).

## Acceptance criteria
- [x] golden `map_entry_transforms`: each new function with destructuring, sorted output so the expected run is deterministic; Go is a single `for k, v := range m` loop
- [x] `docs/dialect.md` collections table and the D14 paragraph; docs site page of collections
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Reproduced on v0.8.0-alpha 2026-12-13: `Unresolved reference 'map' on receiver of type 'Map<String, String>'` plus three follow-on destructuring errors. Genki workaround site: `LocalSources.kt` (GK-113).

## Completion note
- Date: 2026-12-13
- Summary: `MapTransforms.kt` gets inline `Map<K, V>` extensions `map`, `mapNotNull`, `flatMap`, `filterNot`, `filterValues`, `any`, `all`, `none`, `count` (lambdas take `Map.Entry`, destructuring works; one `for key, value := range m` loop each, `any`/`all`/`none` break at the first decisive entry). Golden `map_entry_transforms`. `docs/dialect.md`: collections table row and the D14 paragraph (the sentence now says `entries` and `Map.forEach` exist; `toSortedMap()` still does not).
- Deviations: `maxByOrNull`/`minByOrNull` (optional "if cheap") and the no-argument `any()`/`none()`/`count()` not added. Docs site page of collections not edited (out of this run; see the scout report).
- Findings: none
- Verification: `./gradlew goldenTest -Pcase=map_entry_transforms` (with and without `-PupdateGolden`), `-Pcase=map_iteration_api`, `-Pcase=collections_map_set` -> pass.
