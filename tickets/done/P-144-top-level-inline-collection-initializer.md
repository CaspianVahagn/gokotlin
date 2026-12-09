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
- [x] `val doubled = listOf(1, 2).map { it * 2 }` at the top level compiles and prints `[2, 4]`
- [x] initialization order of top-level properties unchanged (Kotlin: declaration order within a file)
- [x] a pure chain in a top-level initializer is one loop; one with an effect keeps Kotlin's order
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Reproduction (P-143, 2026-12-09, also at commit 8c24d7b): `val xs = listOf(1, 2, 3)` then `val doubled = xs.map { it * 2 }` at the top level gives `unsupported: call to kotlin.collections.List.iterator has no Go mapping`, `for loop without an iterator`, `name '<iterator>' is not a valid Go identifier`. The ForLoopsLowering probably runs on function bodies only.
- The collections guide lists this under Limits ("Today such an initializer does not compile at all (Q492)"); update that row when done.

## Completion note
2026-12-09. A top-level initializer was already wrapped by ExpressionToStatementLowering into `var X = func() T { ... }()` (S1-09), but `ForLoopsLowering` ran earlier with no enclosing function and left the `for` over an iterator. Fix: `ForLoopsLowering` and `CollectionChainFusion` get a `visitField` that, for a top-level field with an initializer, uses a stand-in function (`<init-name>`, parent the file) as the owner of the temporaries / the host of the fused loop. Host choice: the function literal per property (not a Go `init()`): Go's dependency-order initialisation (documented in dialect.md) stays as it is, nothing new runs outside the variable, and the output is the shape that initializers with statements already had. Fusion names are scoped to the one initializer (`FunctionNames(listOf(field))`), since each literal is a function of its own. Parameter defaults (Q488) untouched.
- Golden `top_level_collection_init`: `map`, `filter{}.map{}.sum()`, second property reading the first, an effect chain (order `1234` kept), `first { }`; stdout equals Kotlin's.
- Docs: `docs/dialect.md` (Fused chains), Q492 resolved, guide collections.mdx Limits row replaced, `reference/agents.md` extended; site republished.
- Verification: `goldenTest -Pcase=top_level_collection_init`, `check`, `e2eTest`, docs `pnpm run publish` (see report).
