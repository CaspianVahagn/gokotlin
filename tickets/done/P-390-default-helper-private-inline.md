# P-390 · Cross-package default that calls a private `inline fun` fails (Q907)

| Field | Value |
|---|---|
| Stage / WP | pre-beta bug fix (found in P-198b) |
| Depends on | — |
| Route | major (P-230 default helpers, inlining) |
| Spec | Q907 in `docs/open-questions.md`; P-230 (`tickets/done/P-230-*.md`, goldens `default_arg_private_cross_package*`), `compiler/backend/.../lower/DefaultArgHelpers.kt` |

## Goal
`fun tagged(s: String, tag: String = wrap(s))` with `private inline fun wrap(s: String) = "<" + s + close()`, called as `tagged("a")` from another package, compiles and prints what Kotlin prints.

## Scope
- in: the P-230 helper of a default whose expression calls a private (or other non-public) `inline` function of the library file; today the helper inlines it wrongly and the compile fails with `unsupported: return from an enclosing function inside a lambda`. Also a chain (`inline` calling another private `inline`), a lambda argument to the inline function, and a default in a member.
- out: library mode / headers (P-198d; the header already keeps such private inline functions).

## Acceptance criteria
- [x] golden `default_arg_private_inline_cross_package` (two packages, `.packages`, `.kt`, `.go`, `.out`), `go vet` clean, output equal to Kotlin semantics
- [x] `header_cuts` may then call `tagged("a")` without the explicit argument (update its `App.kt` and expected files)
- [x] Q907 moved to `docs/close_questions.md`, CHANGELOG `### Fixed`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note (2026-12-19)

**Cause.** Not the helper itself but the pass order. `InlinePhase` also inlines the calls inside a parameter's default (`wrap(s)` becomes a returnable block in the
default of `tagged`), and `DefaultArgsLowering` ran after `ReturnableBlocks`, which lowers only function bodies. So every copy of such a default kept the inliner's
`IrReturnableBlock`: in the P-230 helper (`unsupported: return from an enclosing function inside a lambda`) and also at a same-package call site, for any inline
function (`fun f(xs: List<Int>, n: Int = xs.count { it > 0 })`, `f(xs)`: `unsupported: Return`). This second case was not in the ticket. It has the same cause and the same fix.

**Fix.** `Phases.kt`: `GoOverloadsLowering` and `DefaultArgsLowering` now run before `ReturnableBlocks` (right after `DestructuringLowering`; the spec's lowering
order already has default arguments after the inliner, and the order is recorded in `Phases.kt`). `ReturnableBlocks` then lowers a copied default in the function it landed in. Its
renames see the caller's names, so an inlined local cannot capture a call-site variable (`val total = 0; countAbove(xs, total)` gives `total_1 := 0`). A P-230 helper, placed in
the library file, is lowered like any top-level function and holds the inlined body (`func TaggedDefaultTag(s string) string { return "<" + s + close() }`). The same
holds for helpers made in library mode (P-198d, `DefaultArgHelpers.ensure`) and for `@GoOverloads` variants whose defaults call inline functions. No change to
`DefaultArgHelpers` / `DefaultArgsLowering` logic beyond KDoc. The `hidden` scan sees the inlined body, so a private inline function that names only public
declarations is copied as before (no helper, `lib.Paren("p", "(p)")`).

**Tests.** New golden `default_arg_private_inline_cross_package` (two packages). It covers the ticket's example, a chain of private inline functions, a lambda argument, a
return that is not last (labeled loop in the helper), evaluation order after passed arguments, a member, a constructor, a generic, a reified type parameter, a private
inline function without private names (copied), a same-package call and a public inline function of lib that calls `tagged` (inlined into app). New golden
`default_arg_inline` (one package, stdlib and program inline functions in defaults: call-site names `total`, `it`, `x` that the inlined locals must not capture, an
early return, `run { }` in a member, a default of a default, a top-level property initializer, an enum entry with and without the argument, a class property
initializer and `init` block, a local function, a lambda, a `when` subject). `header_cuts` now calls `tagged("a")`; this adds `TaggedDefaultTag` to `Cuts.go` and
`"default.tag=TaggedDefaultTag"` to `Cuts.kt.header`, and the output is unchanged. `library_mode_demand` demands `lib.Tagged.tag` (helper made in library mode).
Also checked in a scratch export case: `@GoOverloads` variants with inline defaults (`Parse1` / `Parse2`).

**Deviations.** The ticket's scope said "the helper inlines it wrongly"; the fix is the pass order, and it also fixes same-package defaults that call
inline functions. No ADR (the spec's lowering order allows the reorder; it is recorded in `Phases.kt`). The docs site sentence (`../gokotlinDocs/src/content/docs/guide/functions-and-lambdas.mdx`)
is left to the sentinel (this work copy must not touch other trees); `docs/dialect.md` is updated.

**Findings.** none new.

**Verification.**
- `./gradlew goldenTest -Pcase=<c>` for the new cases, the brief's list (`default_arg_private_cross_package`, `default_arg_private_cross_package_unsupported`,
  `header_cuts`, `header_library`, `library_mode_demand`, `library_mode_empty`, `library_mode_demand_unknown`, `defaults_regression`, `inline`) and every golden case
  whose sources declare a default parameter or call `joinToString` / `substring` / `split` / `padStart` / `repeat` / `@GoOverloads` (112 cases): all PASS, no
  expected `.go` changed apart from `header_cuts` and `library_mode_demand`.
- `./gradlew :compiler:backend:test :compiler:driver:test`: pass (backend 29 tests, driver 266 tests, 2 skipped, 0 failures).

