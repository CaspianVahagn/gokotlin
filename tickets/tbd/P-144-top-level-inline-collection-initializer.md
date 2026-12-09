# P-144 · Top-level property initializers with inline collection calls

| Field | Value |
|---|---|
| Stage / WP | S2.4 (plan), found by P-143 |
| Depends on | P-143 |
| Route | scout |
| Spec | docs/dialect.md "Transforms (S2-04)" / "Fused chains", docs/spec/03-core-language.md#inline-first-stdlib-s2 |

## Goal
A top-level property whose initializer calls an inline collection function (`val doubled = xs.map { it * 2 }`) compiles to Go that runs the loop once at package initialisation, and a chain there is fused like one in a function (Q492).

## Scope
- in: top-level `val` / `var` initializers with inlined calls that need statements (loops, temporaries): the statements of the inlined body in a Go `init()` or a package-level helper (`var doubled = initDoubled()`), in declaration order; fusion of a chain there (the pass needs a function body to declare the loop's locals in)
- out: parameter default values (Q488 (2), separate failure `return from an enclosing function inside a lambda`)

## Deliverables
- the lowering that today leaves `List.iterator` / `for` without an iterator in a top-level initializer (find it from the diagnostic)
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/CollectionChainFusion.kt` – a host for top-level initializers
- golden `top_level_collection_init` (new): `map`, `filter { }.map { }.sum()`, two properties where the second reads the first, stdout equal to Kotlin

## Acceptance criteria
- [ ] `val doubled = listOf(1, 2).map { it * 2 }` at the top level compiles and prints `[2, 4]`
- [ ] initialization order of top-level properties unchanged (Kotlin: declaration order within a file)
- [ ] a pure chain in a top-level initializer is one loop; one with an effect keeps Kotlin's order
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Reproduction (P-143, 2026-12-09, also at commit 8c24d7b): `val xs = listOf(1, 2, 3)` then `val doubled = xs.map { it * 2 }` at the top level gives `unsupported: call to kotlin.collections.List.iterator has no Go mapping`, `for loop without an iterator`, `name '<iterator>' is not a valid Go identifier`. The ForLoopsLowering probably runs on function bodies only.
- The collections guide lists this under Limits ("Today such an initializer does not compile at all (Q492)"); update that row when done.
